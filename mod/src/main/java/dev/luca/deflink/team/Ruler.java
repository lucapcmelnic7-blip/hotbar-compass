package dev.luca.deflink.team;

import com.google.gson.JsonObject;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.hud.Project;
import dev.luca.deflink.hud.TeamHud;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.net.Wire;
import dev.luca.deflink.ui.Theme;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexRendering;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * A measuring tape the whole team sees: two corners give a box, a line or a circle, with its size written on it.
 * Tap = set a corner, sneak + tap = change the shape, hold = put it away.
 */
public final class Ruler {
	private Ruler() {}

	public static final String[] SHAPES = {"Box", "Line", "Circle"};

	private record Tape(BlockPos a, BlockPos b, int shape, String dim, String srv, String name, long at) {}

	/** Everyone's tape: uuid -> tape. Mine is among them. */
	private static final Map<String, Tape> TAPES = new HashMap<>();
	private static BlockPos first;
	private static int shape;
	private static long downAt, sentAt;
	private static int online;

	public static void reset() { TAPES.keySet().removeIf(u -> !u.equals(TeamStore.get().myUuid())); }

	private static BlockPos aim(MinecraftClient mc) {
		HitResult h = mc.player.raycast(128, 1, false);
		return h instanceof BlockHitResult b && h.getType() == HitResult.Type.BLOCK ? b.getBlockPos() : null;
	}

	public static void tick(MinecraftClient mc) {
		while (DeflinkClient.rulerKey.wasPressed()) {} // tap or hold, watched below
		if (mc.world == null) { first = null; TAPES.clear(); return; }
		boolean down = mc.player != null && mc.currentScreen == null && DeflinkClient.held(DeflinkClient.rulerKey);
		long now = System.currentTimeMillis();
		if (down && downAt == 0) downAt = now;
		else if (down && downAt > 0 && now - downAt > 450) { downAt = -1; clear(); }
		else if (!down && downAt != 0) {
			boolean tap = downAt > 0 && mc.currentScreen == null && mc.player != null;
			downAt = 0;
			if (tap) tap(mc);
		}
		// whoever comes online later sees it too
		int on = 0;
		for (TeamStore.Member m : TeamStore.get().members.values()) if (m.online) on++;
		if (on > online && now - sentAt > 3000) send();
		online = on;
	}

	private static void tap(MinecraftClient mc) {
		String me = TeamStore.get().myUuid();
		if (mc.player.isSneaking()) {
			shape = (shape + 1) % SHAPES.length;
			Tape t = TAPES.get(me);
			if (t != null) { TAPES.put(me, new Tape(t.a, t.b, shape, t.dim, t.srv, t.name, t.at)); send(); }
			TeamStore.get().notice("Ruler: " + SHAPES[shape]);
			return;
		}
		BlockPos p = aim(mc);
		if (p == null) { TeamStore.get().notice("Look at a block to measure from"); return; }
		if (first == null) { first = p.toImmutable(); TAPES.remove(me); Warnings.playId("minecraft:block.note_block.hat"); return; }
		TAPES.put(me, new Tape(first, p.toImmutable(), shape, mc.world.getRegistryKey().getValue().toString(), StateSender.currentServer(mc), TeamStore.get().myName(), System.currentTimeMillis()));
		first = null;
		Warnings.playId("minecraft:block.note_block.pling");
		send();
	}

	public static void clear() {
		String me = TeamStore.get().myUuid();
		boolean had = first != null || TAPES.remove(me) != null;
		first = null;
		if (!had) return;
		TeamStore.get().notice("Ruler put away");
		if (!TeamClient.get().isOnline()) return;
		JsonObject d = new JsonObject();
		d.addProperty("off", true);
		TeamStore.get().sendEvent("ruler", d);
	}

	private static void send() {
		Tape t = TAPES.get(TeamStore.get().myUuid());
		if (t == null || !TeamClient.get().isOnline()) return;
		sentAt = System.currentTimeMillis();
		JsonObject d = new JsonObject();
		d.addProperty("x", t.a.getX()); d.addProperty("y", t.a.getY()); d.addProperty("z", t.a.getZ());
		d.addProperty("x2", t.b.getX()); d.addProperty("y2", t.b.getY()); d.addProperty("z2", t.b.getZ());
		d.addProperty("shape", t.shape); d.addProperty("dim", t.dim); d.addProperty("srv", t.srv);
		TeamStore.get().sendEvent("ruler", d);
	}

	static void received(JsonObject m, String from, String name, boolean mine) {
		if (mine) return;
		if (Wire.bool(m, "off")) { TAPES.remove(from); return; }
		TAPES.put(from, new Tape(new BlockPos(Wire.num(m, "x", 0), Wire.num(m, "y", 0), Wire.num(m, "z", 0)), new BlockPos(Wire.num(m, "x2", 0), Wire.num(m, "y2", 0), Wire.num(m, "z2", 0)),
				Math.max(0, Math.min(SHAPES.length - 1, Wire.num(m, "shape", 0))), Wire.str(m, "dim", ""), Wire.str(m, "srv", ""), name, System.currentTimeMillis()));
	}

	/** Screenshot test. */
	public static void preview(String uuid, String name, BlockPos a, BlockPos b, int shape) {
		MinecraftClient mc = MinecraftClient.getInstance();
		TAPES.put(uuid, new Tape(a, b, shape, mc.world.getRegistryKey().getValue().toString(), StateSender.currentServer(mc), name, System.currentTimeMillis()));
	}

	// ------------------------------------------------------------------ drawing

	private static int color(String uuid) {
		int[] c = {0xFF55FFFF, 0xFFFF55FF, 0xFFFFAA00, 0xFFFFFF55, 0xFF55FF55, 0xFF7F7FFF, 0xFFFF7F55};
		return uuid.equals(TeamStore.get().myUuid()) ? Theme.ACC | 0xFF000000 : c[Math.floorMod(uuid.hashCode(), c.length)];
	}

	private static boolean here(Tape t, MinecraftClient mc) {
		return t.dim.equals(mc.world.getRegistryKey().getValue().toString()) && TeamHud.sameServer(t.srv, StateSender.currentServer(mc));
	}

	/** What's being measured right now counts as a tape too. */
	private static Map<String, Tape> shown(MinecraftClient mc) {
		if (first == null) return TAPES;
		Map<String, Tape> m = new HashMap<>(TAPES);
		BlockPos p = aim(mc);
		m.put(TeamStore.get().myUuid(), new Tape(first, p == null ? first : p, shape, mc.world.getRegistryKey().getValue().toString(), StateSender.currentServer(mc), "", 0));
		return m;
	}

	public static void renderWorld(WorldRenderContext c) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null || mc.player == null || Config.get().panicHidden || first == null && TAPES.isEmpty() || c.matrices() == null || c.consumers() == null) return;
		Vec3d cam = mc.gameRenderer.getCamera().getCameraPos();
		VertexConsumer vc = c.consumers().getBuffer(RenderLayers.lines());
		for (Map.Entry<String, Tape> e : shown(mc).entrySet()) {
			Tape t = e.getValue();
			if (!here(t, mc)) continue;
			int col = color(e.getKey());
			if (t.shape == 2) {
				// the blocks a round wall would use
				for (long b : circle(t)) box(c, vc, cam, new BlockPos((int) (b >> 32), t.a.getY(), (int) b), new BlockPos((int) (b >> 32), t.a.getY(), (int) b), col, 2f);
				box(c, vc, cam, t.a, t.a, 0xFFFFFFFF, 2f);
				continue;
			}
			if (t.shape == 0) box(c, vc, cam, t.a, t.b, col, 3f);
			else line(c, vc, Vec3d.ofCenter(t.a).subtract(cam), Vec3d.ofCenter(t.b).subtract(cam), col);
			box(c, vc, cam, t.a, t.a, 0xFFFFFFFF, 2f);
			box(c, vc, cam, t.b, t.b, 0xFFFFFFFF, 2f);
			// the middle, for building the same on both sides
			if (t.shape == 0 && dist(t.a, t.b) > 2) {
				double mx = (t.a.getX() + t.b.getX() + 1) / 2.0, mz = (t.a.getZ() + t.b.getZ() + 1) / 2.0, y = Math.min(t.a.getY(), t.b.getY()) + 0.02;
				double x0 = Math.min(t.a.getX(), t.b.getX()), x1 = Math.max(t.a.getX(), t.b.getX()) + 1, z0 = Math.min(t.a.getZ(), t.b.getZ()), z1 = Math.max(t.a.getZ(), t.b.getZ()) + 1;
				line(c, vc, new Vec3d(x0, y, mz).subtract(cam), new Vec3d(x1, y, mz).subtract(cam), 0x90FFFFFF);
				line(c, vc, new Vec3d(mx, y, z0).subtract(cam), new Vec3d(mx, y, z1).subtract(cam), 0x90FFFFFF);
			}
		}
	}

	private static double dist(BlockPos a, BlockPos b) { return Math.sqrt(a.getSquaredDistance(b)); }

	private static void box(WorldRenderContext c, VertexConsumer vc, Vec3d cam, BlockPos a, BlockPos b, int col, float lw) {
		double g = 0.004;
		int x0 = Math.min(a.getX(), b.getX()), y0 = Math.min(a.getY(), b.getY()), z0 = Math.min(a.getZ(), b.getZ());
		VoxelShape s = VoxelShapes.cuboid(-g, -g, -g, Math.abs(a.getX() - b.getX()) + 1 + g, Math.abs(a.getY() - b.getY()) + 1 + g, Math.abs(a.getZ() - b.getZ()) + 1 + g);
		VertexRendering.drawOutline(c.matrices(), vc, s, x0 - cam.x, y0 - cam.y, z0 - cam.z, col, lw);
	}

	private static void line(WorldRenderContext c, VertexConsumer vc, Vec3d a, Vec3d b, int col) {
		var e = c.matrices().peek();
		Vec3d n = b.subtract(a).normalize();
		vc.vertex(e, (float) a.x, (float) a.y, (float) a.z).color(col).normal(e, (float) n.x, (float) n.y, (float) n.z).lineWidth(3f);
		vc.vertex(e, (float) b.x, (float) b.y, (float) b.z).color(col).normal(e, (float) n.x, (float) n.y, (float) n.z).lineWidth(3f);
	}

	private static Tape circleOf;
	private static Set<Long> circleBlocks = Set.of();

	private static double radius(Tape t) { return Math.min(64, Math.round(Math.hypot(t.a.getX() - t.b.getX(), t.a.getZ() - t.b.getZ()))); }

	private static Set<Long> circle(Tape t) {
		if (circleOf != null && circleOf.a.equals(t.a) && circleOf.b.equals(t.b)) return circleBlocks;
		circleOf = t;
		Set<Long> s = new HashSet<>();
		double r = radius(t);
		for (int d = 0; d <= r; d++) {
			int o = (int) Math.round(Math.sqrt(r * r - d * d));
			for (int[] q : new int[][]{{d, o}, {o, d}}) for (int sx = -1; sx < 2; sx += 2) for (int sz = -1; sz < 2; sz += 2)
				s.add((long) (t.a.getX() + q[0] * sx) << 32 | (t.a.getZ() + q[1] * sz) & 0xFFFFFFFFL);
		}
		return circleBlocks = s;
	}

	/** Size, written where it is. */
	private static String[] words(Tape t) {
		int x = Math.abs(t.a.getX() - t.b.getX()) + 1, y = Math.abs(t.a.getY() - t.b.getY()) + 1, z = Math.abs(t.a.getZ() - t.b.getZ()) + 1;
		if (t.shape == 2) { int r = (int) radius(t); return new String[]{(2 * r + 1) + " wide", "radius " + r + "  ·  " + circle(t).size() + " blocks around"}; }
		if (t.shape == 1) return new String[]{String.format(java.util.Locale.ROOT, "%.1f blocks", dist(t.a, t.b)), "x " + (x - 1) + "  y " + (y - 1) + "  z " + (z - 1)};
		long n = (long) x * y * z;
		return new String[]{x + " × " + y + " × " + z, (n >= 64 ? n + " blocks  ·  " + n / 64 + (n < 128 ? " stack" : " stacks") + (n % 64 > 0 ? " + " + n % 64 : "") : n + " blocks") + (x % 2 == 1 && z % 2 == 1 ? "  ·  has a middle block" : "")};
	}

	public static void renderHud(DrawContext ctx) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null || mc.player == null || mc.options.hudHidden || Config.get().panicHidden || first == null && TAPES.isEmpty()) return;
		int w = ctx.getScaledWindowWidth(), h = ctx.getScaledWindowHeight();
		TextRenderer tr = mc.textRenderer;
		for (Map.Entry<String, Tape> e : shown(mc).entrySet()) {
			Tape t = e.getValue();
			if (!here(t, mc)) continue;
			boolean mine = e.getKey().equals(TeamStore.get().myUuid());
			Vec3d mid = t.shape == 2 ? Vec3d.ofCenter(t.a) : Vec3d.ofCenter(t.a).add(Vec3d.ofCenter(t.b)).multiply(0.5);
			double[] s = Project.toScreen(mid, w, h);
			if (mine && first != null) s = new double[]{w / 2.0, h / 2.0 + 22, 1}; // still measuring: under the crosshair
			if (s == null || s[2] > 256) continue;
			String[] q = words(t);
			String sub = mine ? q[1] : t.name + "  ·  " + q[1];
			int bw = Math.max(tr.getWidth(q[0]), Math.round(tr.getWidth(sub) * 0.7f)) + 10, x = (int) s[0] - bw / 2, y = (int) s[1] - 11;
			ctx.fill(x, y, x + bw, y + 22, 0xB0101014);
			ctx.fill(x, y, x + 2, y + 22, color(e.getKey()));
			ctx.drawText(tr, q[0], x + 6, y + 3, 0xFFFFFFFF, true);
			var m = ctx.getMatrices();
			m.pushMatrix();
			m.translate(x + 6, y + 13);
			m.scale(0.7f, 0.7f);
			ctx.drawText(tr, sub, 0, 0, 0xFFC4C6CE, false);
			m.popMatrix();
		}
	}
}
