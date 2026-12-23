package dev.luca.deflink.team;

import dev.luca.deflink.config.Config;
import dev.luca.deflink.hud.Project;
import dev.luca.deflink.hud.TeamHud;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexRendering;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShapes;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Looks for an item in every chest you or your team opened, and lights the right ones up in the world. */
public final class ChestFinder {
	private ChestFinder() {}

	/** What's being looked for (item id), and until when the chests glow. */
	public static String item = "";
	private static long until;
	private static final List<TeamStore.Stash> LIT = new ArrayList<>();

	public static boolean here(TeamStore.Stash s) {
		MinecraftClient mc = MinecraftClient.getInstance();
		return mc.world != null && s.dim.equals(mc.world.getRegistryKey().getValue().toString()) && (s.server.isEmpty() || TeamHud.sameServer(s.server, StateSender.currentServer(mc)));
	}

	/** Chests here with this item, closest first. */
	public static List<TeamStore.Stash> with(String id) {
		MinecraftClient mc = MinecraftClient.getInstance();
		List<TeamStore.Stash> l = new ArrayList<>();
		for (TeamStore.Stash s : TeamStore.get().stash.values()) if (s.items.getOrDefault(id, 0) > 0 && here(s)) l.add(s);
		if (mc.player != null) l.sort(java.util.Comparator.comparingDouble(s -> mc.player.squaredDistanceTo(s.x, s.y, s.z)));
		return l;
	}

	public static void light(String id, List<TeamStore.Stash> chests) {
		item = id;
		LIT.clear();
		LIT.addAll(chests.size() > 24 ? chests.subList(0, 24) : chests);
		until = System.currentTimeMillis() + 90_000;
	}

	/** Every tick: the lights go out after a while, the glow in the chest a little later. */
	public static void tick() { if (!item.isEmpty() && System.currentTimeMillis() > until + 30_000) off(); }

	public static boolean on() { return !LIT.isEmpty() && System.currentTimeMillis() < until; }
	public static void off() { LIT.clear(); item = ""; }

	public static ItemStack stack(String id) {
		Identifier i = Identifier.tryParse(id);
		return i == null || !Registries.ITEM.containsId(i) ? ItemStack.EMPTY : new ItemStack(Registries.ITEM.get(i));
	}

	/** Items matching what was typed, with how many there are here: {id, count, chests}. */
	public static List<Object[]> search(String q, boolean everywhere) {
		q = q.trim().toLowerCase(Locale.ROOT);
		java.util.Map<String, int[]> m = new java.util.HashMap<>();
		for (TeamStore.Stash s : TeamStore.get().stash.values()) {
			if (!everywhere && !here(s)) continue;
			for (var e : s.items.entrySet()) { int[] n = m.computeIfAbsent(e.getKey(), k -> new int[2]); n[0] += e.getValue(); n[1]++; }
		}
		List<Object[]> l = new ArrayList<>();
		for (var e : m.entrySet()) {
			ItemStack st = stack(e.getKey());
			if (st.isEmpty()) continue;
			Item it = st.getItem();
			if (!q.isEmpty() && !st.getName().getString().toLowerCase(Locale.ROOT).contains(q) && !Registries.ITEM.getId(it).getPath().replace('_', ' ').contains(q)) continue;
			l.add(new Object[]{e.getKey(), e.getValue()[0], e.getValue()[1]});
		}
		l.sort((a, b) -> (Integer) b[1] - (Integer) a[1]);
		return l;
	}

	/** Reached a lit chest and opened it: that one is found. */
	static void opened(BlockPos p) { LIT.removeIf(s -> Math.abs(s.x - p.getX()) + Math.abs(s.y - p.getY()) + Math.abs(s.z - p.getZ()) <= 1); }

	public static void renderWorld(WorldRenderContext c) {
		if (!on() || Config.get().panicHidden || c.matrices() == null || c.consumers() == null) return;
		Vec3d cam = MinecraftClient.getInstance().gameRenderer.getCamera().getCameraPos();
		float p = 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() / 250.0);
		var vc = c.consumers().getBuffer(RenderLayers.lines());
		for (TeamStore.Stash s : LIT) if (here(s)) VertexRendering.drawOutline(c.matrices(), vc, VoxelShapes.fullCube(), s.x - cam.x, s.y - cam.y, s.z - cam.z, 0xFF000000 | 0xFFD24A, 3 + 2 * p);
	}

	/** The item floats over each chest, also through walls (these are chests your team has opened). */
	public static void renderHud(DrawContext ctx) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!on() || mc.player == null || mc.options.hudHidden || Config.get().panicHidden) return;
		int w = ctx.getScaledWindowWidth(), h = ctx.getScaledWindowHeight(), n = 0;
		ItemStack st = stack(item);
		for (TeamStore.Stash s : LIT) {
			if (!here(s)) continue;
			Vec3d at = new Vec3d(s.x + 0.5, s.y + 1.3, s.z + 0.5);
			double[] q = n == 0 ? Project.toScreenOrEdge(at, w, h, 24) : Project.toScreen(at, w, h);
			n++;
			if (q == null) continue;
			int x = (int) q[0], y = (int) q[1];
			ctx.fill(x - 10, y - 10, x + 10, y + 10, 0xB0101014);
			ctx.fill(x - 10, y + 9, x + 10, y + 10, 0xFFFFD24A);
			ctx.drawItem(st, x - 8, y - 9);
			String t = s.items.getOrDefault(item, 0) + "×  " + Math.round(mc.player.getEntityPos().distanceTo(at)) + "m";
			ctx.drawText(mc.textRenderer, t, x - mc.textRenderer.getWidth(t) / 2, y + 12, 0xFFFFFFFF, true);
		}
	}
}
