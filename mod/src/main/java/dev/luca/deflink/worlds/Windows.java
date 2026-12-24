package dev.luca.deflink.worlds;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.AddressMode;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.hud.TeamHud;
import dev.luca.deflink.net.StandIn;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.net.Wire;
import dev.luca.deflink.team.Docs;
import dev.luca.deflink.team.StateSender;
import dev.luca.deflink.team.TeamStore;
import dev.luca.deflink.team.Warnings;
import dev.luca.deflink.ui.Theme;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.texture.AbstractTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.command.argument.BlockArgumentParser;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LightType;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.chunk.WorldChunk;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Windows on a wall. Two of them belong together, like the two sides of one hole: through mine I see what's in front of
 * yours, live and in 3D, on whatever server that is, and you see what's in front of mine. When nobody is there, it shows
 * the place as it was last.
 *
 * Each window is a team doc "window" {srv, dim, x, y, z, f, w, h, for, to, snap}. snap = a file with the place (a Slice).
 * Messages ("win", op): look  viewer -> who's near it   {id}
 *                       d     back: what's different from the snapshot {id, b, n, c, all, sky, fog, day}
 *                       e     back, a few times a second: people and animals
 */
public final class Windows {
	private Windows() {}

	private static final int DEEP = 60, SIDE = 24, DOWN = 12, HIGH = 36, NEAR = 64, FAR = 60, PICTURES = 3;
	private static final int[][] SIZES = {{1, 1}, {1, 2}, {2, 2}, {3, 2}, {3, 3}, {4, 3}, {5, 3}};

	/** One window. */
	public record Win(String id, String by, String name, String who, String to, String srv, String dim, BlockPos wall, Direction n, int w, int h, String snap) {
		/** To the right for somebody standing in front of it. */
		Direction right() { return n.getOpposite().rotateYClockwise(); }
		/** Middle of the lower edge. */
		public Vec3d base() {
			Direction r = right();
			double k = w % 2 == 0 ? 0.5 : 0;
			return new Vec3d(wall.getX() + 0.5 + n.getOffsetX() * 0.5 + r.getOffsetX() * k, wall.getY(), wall.getZ() + 0.5 + n.getOffsetZ() * 0.5 + r.getOffsetZ() * k);
		}
		Slice box() {
			int a = wall.getX() + n.getOffsetX(), b = wall.getZ() + n.getOffsetZ();
			boolean x = n.getAxis() == Direction.Axis.X;
			int x0 = x ? n.getOffsetX() > 0 ? a : a - DEEP + 1 : a - SIDE, z0 = x ? b - SIDE : n.getOffsetZ() > 0 ? b : b - DEEP + 1;
			return new Slice(x0, wall.getY() - DOWN, z0, x ? DEEP : SIDE * 2 + 1, HIGH, x ? SIDE * 2 + 1 : DEEP);
		}
	}

	// ------------------------------------------------------------------ which there are

	private static int listAt = -1;
	private static Map<String, Win> list = Map.of();

	private static Win read(Docs.Doc d) {
		JsonObject o = d.d();
		Direction n = Direction.byIndex(Wire.num(o, "f", 0));
		int w = Wire.num(o, "w", 0), h = Wire.num(o, "h", 0);
		if (n.getAxis() == Direction.Axis.Y || w < 1 || h < 1 || w > 8 || h > 8) return null;
		return new Win(d.id(), d.by(), d.name(), Wire.str(o, "for", ""), Wire.str(o, "to", ""), Wire.str(o, "srv", ""), Wire.str(o, "dim", ""), new BlockPos(Wire.num(o, "x", 0), Wire.num(o, "y", 0), Wire.num(o, "z", 0)), n, w, h, Wire.str(o, "snap", ""));
	}

	public static Map<String, Win> all() {
		if (listAt != Docs.version) {
			listAt = Docs.version;
			Map<String, Win> m = new java.util.LinkedHashMap<>();
			for (Docs.Doc d : Docs.of("window")) { Win w = read(d); if (w != null) m.put(d.id(), w); }
			list = m;
		}
		return list;
	}

	/** The other side of it, or null while it waits for one. */
	public static Win other(Win a) {
		if (!a.to.isEmpty()) return all().get(a.to);
		for (Win b : all().values()) if (b.to.equals(a.id)) return b;
		return null;
	}

	/** Waiting for me to place the other side. */
	public static List<Win> waitingForMe() {
		List<Win> l = new ArrayList<>();
		String me = TeamStore.get().myUuid();
		for (Win w : all().values()) if (w.to.isEmpty() && w.who.equals(me) && other(w) == null) l.add(w);
		return l;
	}

	public static boolean here(Win w, MinecraftClient mc) {
		return mc.world != null && w.dim.equals(mc.world.getRegistryKey().getValue().toString()) && TeamHud.sameServer(w.srv, StateSender.currentServer(mc));
	}

	/** Who shows me that side right now ("" = nobody, then it's the last picture). */
	public static boolean live(Win w) { Eye e = EYES.get(w.id); return e != null && (e.near || !e.src.isEmpty() && System.currentTimeMillis() - e.heard < 7000); }

	public static void arrived(Docs.Doc d) {
		TeamStore ts = TeamStore.get();
		Win w = read(d);
		if (w == null || w.by.equals(ts.myUuid())) return;
		if (w.who.equals(ts.myUuid()) && w.to.isEmpty()) ts.toast(w.name + " opened a window to you", "Place yours: Deflink > Windows", "minecraft:ender_eye", Theme.ACC, null);
		else if (!w.to.isEmpty()) { Win o = all().get(w.to); if (o != null && o.by.equals(ts.myUuid())) ts.toast("Your window to " + w.name + " is open", "Go and have a look", "minecraft:ender_eye", Theme.ACC, null); }
	}

	public static void reset() {
		for (Eye e : EYES.values()) e.close();
		EYES.clear();
		LIVE.clear();
		Spirit.reset();
		listAt = -1;
	}

	// ------------------------------------------------------------------ placing one

	private static boolean placing;
	private static String placeFor = "", placeTo = "";
	private static int size = 3;

	public static boolean placing() { return placing; }

	/** Start choosing a spot. who = for whom, to = the window it answers ("" = a new one). */
	public static void start(String who, String to) {
		if (!TeamStore.get().hostKnows30()) return;
		placing = true;
		placeFor = who;
		placeTo = to;
	}

	public static void keys(MinecraftClient mc) {
		boolean stop = false;
		while (mc.options.useKey.wasPressed()) stop = true;
		if (stop || mc.player == null) { placing = false; TeamStore.get().notice("No window placed"); }
	}

	public static boolean scroll(double v) {
		if (!placing || MinecraftClient.getInstance().currentScreen != null) return false;
		size = Math.max(0, Math.min(SIZES.length - 1, size + (int) Math.signum(v)));
		return true;
	}

	/** Where it would go, or null. */
	private static Win spot(MinecraftClient mc) {
		if (mc.player == null || mc.world == null) return null;
		HitResult h = mc.player.raycast(7, 1, false);
		if (!(h instanceof BlockHitResult b) || h.getType() != HitResult.Type.BLOCK || b.getSide().getAxis() == Direction.Axis.Y) return null;
		return new Win("", "", "", placeFor, placeTo, StateSender.currentServer(mc), mc.world.getRegistryKey().getValue().toString(), b.getBlockPos().toImmutable(), b.getSide(), SIZES[size][0], SIZES[size][1], "");
	}

	/** Nothing in front of it, and nothing behind that isn't a wall. */
	private static boolean fits(MinecraftClient mc, Win w) {
		for (Win o : all().values()) {
			if (o.n != w.n || !here(o, mc) || o.wall.getComponentAlongAxis(o.n.getAxis()) != w.wall.getComponentAlongAxis(o.n.getAxis())) continue;
			Vec3d a = o.base(), b = w.base();
			if (Math.abs(a.x - b.x) + Math.abs(a.z - b.z) < (o.w + w.w) / 2.0 && a.y < b.y + w.h && b.y < a.y + o.h) return false; // one on top of the other
		}
		Direction r = w.right();
		int from = -(w.w - 1) / 2;
		for (int i = 0; i < w.w; i++) for (int j = 0; j < w.h; j++) {
			BlockPos p = w.wall.offset(r, from + i).up(j);
			if (!mc.world.getBlockState(p).isSolidBlock(mc.world, p) || mc.world.getBlockState(p.offset(w.n)).isOpaqueFullCube()) return false;
		}
		return true;
	}

	public static void place() {
		MinecraftClient mc = MinecraftClient.getInstance();
		Win w = spot(mc);
		if (w == null) { TeamStore.get().notice("Look at a wall"); return; }
		if (!fits(mc, w)) { TeamStore.get().notice("It needs a flat wall of " + w.w + " × " + w.h + " blocks"); return; }
		placing = false;
		put(w);
		Warnings.playId("minecraft:block.glass.place");
		TeamStore.get().notice(placeTo.isEmpty() ? placeFor.equals(TeamStore.get().myUuid()) ? "Now place the other side" : "Waiting for " + TeamStore.get().nameOf(placeFor) + " to place the other side" : "The window is open");
		// a window to another place of mine: straight on with the second one
	}

	/** Also for the tests. */
	public static String put(Win w) {
		String id = w.id.isEmpty() ? Docs.newId() : w.id;
		Docs.put("window", id, doc(w, w.snap));
		return id;
	}

	private static JsonObject doc(Win w, String snap) {
		JsonObject d = new JsonObject();
		d.addProperty("srv", w.srv); d.addProperty("dim", w.dim);
		d.addProperty("x", w.wall.getX()); d.addProperty("y", w.wall.getY()); d.addProperty("z", w.wall.getZ());
		d.addProperty("f", w.n.getIndex()); d.addProperty("w", w.w); d.addProperty("h", w.h);
		d.addProperty("for", w.who); d.addProperty("to", w.to);
		if (!snap.isEmpty()) d.addProperty("snap", snap);
		return d;
	}

	public static void remove(Win w) {
		Win o = other(w);
		Docs.remove("window", w.id);
		Docs.Doc d = o == null ? null : Docs.get("window", o.id);
		if (d != null && Docs.mayRemove("window", d)) Docs.remove("window", o.id);
	}

	// ------------------------------------------------------------------ showing what's in front of a window near me

	/** Reads the blocks of a box bit by bit, round after round, so it's never felt. */
	static final class Scan {
		interface Changed { void at(int cell, int id); }
		final Slice s;
		private final Map<BlockState, Integer> ids = new IdentityHashMap<>();
		private int cursor;
		int passes;
		Scan(Slice s) { this.s = s; }

		void go(MinecraftClient mc, int cells, Changed to) {
			BlockPos.Mutable p = new BlockPos.Mutable();
			WorldChunk chunk = null;
			int cxx = Integer.MIN_VALUE, czz = 0;
			boolean lights = passes % 4 == 0;
			for (int k = 0; k < cells; k++) {
				int i = cursor, x = s.x + i % s.w, y = s.y + i / s.w / s.d, z = s.z + i / s.w % s.d;
				if (++cursor >= s.cells.length) { cursor = 0; passes++; }
				if (chunk == null || x >> 4 != cxx || z >> 4 != czz) { cxx = x >> 4; czz = z >> 4; chunk = mc.world.getChunkManager().getWorldChunk(cxx, czz); }
				if (chunk != null && !chunk.isEmpty()) {
					p.set(x, y, z);
					BlockState b = chunk.getBlockState(p);
					int id = b.isAir() ? 0 : ids.computeIfAbsent(b, q -> s.id(BlockArgumentParser.stringifyBlockState(q)));
					if (s.cells[i] != id) to.at(i, id);
					if (lights) s.light[i] = (byte) (mc.world.getLightLevel(LightType.SKY, p) << 4 | mc.world.getLightLevel(LightType.BLOCK, p));
				}
				if (cursor == 0) break;
			}
		}
	}

	private static final class Live {
		Win win;
		Slice s;
		SliceView view;
		Scan scan;
		/** The saved picture the others have, and where the place differs from it by now. */
		String base = "";
		Slice was;
		boolean loading;
		final Set<Integer> diff = new HashSet<>(), fresh = new HashSet<>();
		final Map<String, Long> watchers = new HashMap<>();
		final Set<String> newcomers = new HashSet<>();
		long saved, wanted, sentAt, gearAt, gearSent, skyAt;

		void look(MinecraftClient mc, int cells) {
			scan.go(mc, cells, (i, id) -> {
				if (view != null) view.set(i, id); else s.cells[i] = (short) id;
				if (was != null) { if (same(i)) diff.remove(i); else diff.add(i); fresh.add(i); }
			});
		}

		private boolean same(int i) { return was.names.get(was.cells[i]).equals(s.names.get(s.cells[i])); }

		void base(String id, Slice b) {
			loading = false;
			base = id;
			was = b;
			diff.clear();
			if (b != null && b.cells.length == s.cells.length && b.x == s.x && b.y == s.y && b.z == s.z) for (int i = 0; i < s.cells.length; i++) { if (!same(i)) diff.add(i); }
			else was = null;
			newcomers.addAll(watchers.keySet());
		}
	}

	private static final Map<String, Live> LIVE = new HashMap<>();

	static void sky(MinecraftClient mc, Slice s) {
		var env = mc.gameRenderer.getCamera().getEnvironmentAttributeInterpolator();
		s.sky = env.get(EnvironmentAttributes.SKY_COLOR_VISUAL, 1f) & 0xFFFFFF;
		s.fog = env.get(EnvironmentAttributes.FOG_COLOR_VISUAL, 1f) & 0xFFFFFF;
		s.day = Slice.unit(env.get(EnvironmentAttributes.SKY_LIGHT_FACTOR_VISUAL, 1f));
		s.dim = Slice.unit(mc.world.getDimension().ambientLight());
	}

	static void colours(MinecraftClient mc, Slice s, BlockPos p) {
		s.grass = net.minecraft.client.color.world.BiomeColors.getGrassColor(mc.world, p) & 0xFFFFFF;
		s.leaf = net.minecraft.client.color.world.BiomeColors.getFoliageColor(mc.world, p) & 0xFFFFFF;
		s.water = net.minecraft.client.color.world.BiomeColors.getWaterColor(mc.world, p) & 0xFFFFFF;
	}

	private static boolean near(MinecraftClient mc, Win w) {
		return mc.player != null && here(w, mc) && mc.player.squaredDistanceTo(w.base()) < NEAR * NEAR && mc.world.getChunkManager().getWorldChunk(w.wall.getX() >> 4, w.wall.getZ() >> 4) != null;
	}

	private static Live open(Win w) {
		Live l = LIVE.get(w.id);
		if (l == null) { l = new Live(); l.win = w; l.s = w.box(); l.scan = new Scan(l.s); LIVE.put(w.id, l); }
		l.win = w;
		return l;
	}

	/** Keep this place for when nobody is here. */
	private static void save(Live l) {
		l.saved = System.currentTimeMillis();
		if (!TeamClient.get().isOnline() || !l.win.by.equals(TeamStore.get().myUuid())) return;
		Slice c = l.s.copy();
		String id = Docs.newId();
		Win w = l.win;
		l.base(id, c);
		StandIn.background(() -> {
			byte[] d = c.pack();
			MinecraftClient.getInstance().execute(() -> {
				Docs.putFile(id, d);
				if (all().containsKey(w.id)) Docs.put("window", w.id, doc(all().get(w.id), id));
			});
		});
	}

	public static void tick(MinecraftClient mc) {
		if (mc.world == null || mc.player == null) placing = false;
		long now = System.currentTimeMillis();
		String me = TeamStore.get().myUuid();
		if (mc.world != null && mc.player != null) for (Win w : all().values()) if (w.by.equals(me) && near(mc, w)) open(w);
		for (Iterator<Live> it = LIVE.values().iterator(); it.hasNext(); ) {
			Live l = it.next();
			Win w = all().get(l.win.id);
			if (w == null) { it.remove(); continue; }
			l.win = w;
			boolean mine = w.by.equals(me);
			l.watchers.values().removeIf(t -> now - t > 7000);
			if (!near(mc, w) || !mine && l.watchers.isEmpty() && now - l.wanted > 10_000) {
				if (mine && l.scan.passes > 0 && (l.diff.size() > 20 || !l.diff.isEmpty() && now - l.saved > 60_000)) save(l); // remember how I left it
				it.remove();
				continue;
			}
			boolean seen = !l.watchers.isEmpty() || now - l.wanted < 3000;
			l.look(mc, l.scan.passes == 0 ? 12_000 : seen ? 6000 : 1200);
			if (l.scan.passes == 0) continue;
			if (l.skyAt == 0) colours(mc, l.s, w.wall.offset(w.n));
			if (now - l.skyAt > 1000) { l.skyAt = now; Slice s = l.s; float day = s.day; sky(mc, s); if (l.view != null) { float d = s.day; s.day = day; l.view.sky(s.sky, s.fog, d); } }
			// the saved picture
			if (w.snap.isEmpty()) { if (mine && now - l.saved > 15_000) save(l); }
			else if (!w.snap.equals(l.base) && !l.loading && now - l.saved > 8000) {
				l.loading = true;
				Docs.file(w.snap, d -> StandIn.background(() -> { Slice b = d == null ? null : Slice.unpack(d); mc.execute(() -> { l.base(w.snap, b); if (b == null) l.saved = now - 10_000; }); }));
			}
			if (mine && l.was == null && !w.snap.isEmpty() && !l.loading && l.base.equals(w.snap) && now - l.saved > 15_000) save(l); // the file is lost or broken
			if (mine && (l.diff.size() > 1500 && now - l.saved > 20_000 || l.diff.size() > 60 && now - l.saved > 600_000)) save(l);
			if (l.view != null && now - l.wanted < 3000 && mc.player.age % 2 == 0) {
				boolean gear = now - l.gearAt > 1000;
				if (gear) l.gearAt = now;
				l.view.ghosts.read(Ghosts.write(mc, l.s, gear), l.s);
			}
			if (!l.watchers.isEmpty() && l.was != null) feed(mc, l, now);
			else l.fresh.clear();
		}
		for (Iterator<Eye> it = EYES.values().iterator(); it.hasNext(); ) {
			Eye e = it.next();
			if (now - e.used > 30_000 || !all().containsKey(e.id)) { e.close(); it.remove(); continue; }
			if (now - e.used < 1500) e.tick(mc, now);
		}
	}

	/** For the tests: sees what would be sent. */
	public static java.util.function.Consumer<JsonObject> echo;
	private static void out(JsonObject m) { if (echo != null) echo.accept(m); TeamClient.get().send(m); }
	/** For the tests: the block at a place, as I see it through a window. */
	public static String seen(String id, BlockPos p) {
		Win b = other(all().get(id));
		Eye e = b == null ? null : EYES.get(b.id);
		int i = e == null || e.view == null ? -1 : e.view.s.index(p.getX(), p.getY(), p.getZ());
		return i < 0 ? "" : e.view.s.names.get(e.view.s.cells[i]);
	}

	private static JsonObject msg(String op, String id) {
		JsonObject m = Wire.msg("win");
		m.addProperty("op", op);
		m.addProperty("id", id);
		return m;
	}

	/** Tell whoever looks what changed, and who is around. */
	private static void feed(MinecraftClient mc, Live l, long now) {
		if (now - l.sentAt < 200) return;
		l.sentAt = now;
		boolean all = !l.newcomers.isEmpty(); // somebody new: everything at once
		for (String u : List.copyOf(l.newcomers)) { JsonObject m = diff(l, l.diff, true); m.addProperty("to", u); out(m); }
		if (!l.fresh.isEmpty()) {
			JsonObject m = diff(l, l.fresh, false);
			for (String u : l.watchers.keySet()) if (!l.newcomers.contains(u)) to(m, u);
			l.fresh.clear();
		}
		l.newcomers.clear();
		boolean gear = all || now - l.gearSent > 2000;
		if (gear) l.gearSent = now;
		JsonObject e = Ghosts.write(mc, l.s, gear);
		e.addProperty("t", "win"); e.addProperty("op", "e"); e.addProperty("id", l.win.id);
		for (String u : l.watchers.keySet()) to(e, u);
	}

	private static void to(JsonObject m, String u) { JsonObject c = m.deepCopy(); c.addProperty("to", u); out(c); }

	/** Writes some cells into a message ... */
	static void cells(JsonObject m, Slice s, Set<Integer> cells) {
		JsonArray c = new JsonArray(), n = new JsonArray();
		Map<Integer, Integer> num = new HashMap<>();
		int k = 0;
		for (int i : cells) {
			if (++k > 4000) break;
			int id = s.cells[i];
			Integer q = num.get(id);
			if (q == null) { q = num.size(); num.put(id, q); n.add(s.names.get(id)); }
			c.add(i); c.add(q);
		}
		m.add("n", n);
		m.add("c", c);
	}

	/** ... and out of it. */
	static void apply(JsonObject m, SliceView view) {
		JsonArray n = m.getAsJsonArray("n"), c = m.getAsJsonArray("c");
		int[] ids = new int[Math.min(n.size(), 4000)];
		for (int i = 0; i < ids.length; i++) { String t = n.get(i).getAsString(); ids[i] = t.length() > 300 ? 0 : view.s.id(t); }
		for (int i = 0; i + 1 < c.size() && i < 8000; i += 2) { int q = c.get(i + 1).getAsInt(); if (q >= 0 && q < ids.length) view.set(c.get(i).getAsInt(), ids[q]); }
	}

	private static JsonObject diff(Live l, Set<Integer> cells, boolean all) {
		JsonObject m = msg("d", l.win.id);
		m.addProperty("b", l.base);
		if (all) m.addProperty("all", true);
		cells(m, l.s, cells);
		m.addProperty("sky", l.s.sky); m.addProperty("fog", l.s.fog); m.addProperty("day", Math.round(l.s.day * 100) / 100f);
		return m;
	}

	// ------------------------------------------------------------------ looking through

	/** What I see of a window's other side. */
	private static final class Eye {
		final String id;
		SliceView view, next;
		short[] saved;
		/** The picture shown, and the one on its way. */
		String shown = "", asked = "";
		/** Who tells me what happens there. */
		String src = "";
		long heard, looked, used;
		/** It's near me in my own world: I see it myself. */
		boolean near;

		Eye(String id) { this.id = id; }

		void close() { if (view != null && !near) view.close(); if (next != null) next.close(); view = next = null; }

		void tick(MinecraftClient mc, long now) {
			Win w = all().get(id);
			if (near(mc, w)) {
				Live l = open(w);
				l.wanted = now;
				if (l.scan.passes > 0) {
					if (!near) { close(); near = true; shown = asked = ""; }
					if (l.view == null) l.view = new SliceView(l.s);
					view = l.view;
					view.ghosts.tick();
				}
				return;
			}
			if (near) { view = null; near = false; }
			if (!w.snap.isEmpty() && !w.snap.equals(asked)) {
				asked = w.snap;
				String want = asked;
				Docs.file(want, d -> StandIn.background(() -> {
					Slice s = d == null ? null : Slice.unpack(d);
					mc.execute(() -> {
						if (!want.equals(asked) || near) return;
						if (s == null) { asked = ""; return; } // (perhaps still on its way to the host: once more)
						if (next != null) next.close();
						next = new SliceView(s);
						if (view == null) { view = next; next = null; shown = want; saved = view.s.cells.clone(); src = ""; }
					});
				}));
			}
			// a newer picture replaces the old one when it's ready to be shown
			if (next != null) {
				next.prepare();
				if (next.ready()) { view.close(); view = next; next = null; shown = asked; saved = view.s.cells.clone(); looked = 0; src = ""; }
			}
			if (view != null) view.ghosts.tick();
			if (now - heard > 7000) src = "";
			if (now - looked > 2000 && TeamClient.get().isOnline() && !shown.isEmpty()) {
				looked = now;
				JsonObject m = msg("look", id);
				if (src.isEmpty()) m.addProperty("new", true); else m.addProperty("to", src);
				out(m);
			}
		}

		void hear(JsonObject m, String from) {
			if (view == null || near) return;
			long now = System.currentTimeMillis();
			if (!src.isEmpty() && !src.equals(from) && now - heard < 7000) return; // one is enough
			if (Wire.str(m, "op", "").equals("e")) { if (src.equals(from)) { heard = now; view.ghosts.read(m, view.s); } return; }
			if (!Wire.str(m, "b", "").equals(shown)) return;
			src = from;
			heard = now;
			view.sky(Wire.num(m, "sky", view.s.sky) & 0xFFFFFF, Wire.num(m, "fog", view.s.fog) & 0xFFFFFF, (float) Wire.dbl(m, "day", view.s.day));
			JsonArray c = m.getAsJsonArray("c");
			if (Wire.bool(m, "all")) {
				Set<Integer> now2 = new HashSet<>();
				for (int i = 0; i + 1 < c.size(); i += 2) now2.add(c.get(i).getAsInt());
				for (int i = 0; i < saved.length; i++) if (view.s.cells[i] != saved[i] && !now2.contains(i)) view.set(i, saved[i]);
			}
			apply(m, view);
		}
	}

	private static final Map<String, Eye> EYES = new HashMap<>();

	public static void receive(JsonObject m) {
		String from = Wire.str(m, "from", ""), id = Wire.str(m, "id", ""), op = Wire.str(m, "op", "");
		if (op.startsWith("s")) { Spirit.receive(m, from, op); return; }
		if (from.isEmpty() || from.equals(TeamStore.get().myUuid())) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		Win w = all().get(id);
		if (w == null) return;
		switch (op) {
			case "look" -> {
				if (!near(mc, w)) return;
				Win o = other(w);
				if (o == null) return; // nothing looks through it yet
				Live l = open(w);
				if (l.watchers.put(from, System.currentTimeMillis()) == null || Wire.bool(m, "new")) l.newcomers.add(from);
			}
			case "d", "e" -> { Eye e = EYES.get(id); if (e != null) e.hear(m, from); }
			default -> {}
		}
	}

	// ------------------------------------------------------------------ painting

	/** A picture that is painted anew every frame. */
	static final class Canvas extends AbstractTexture {
		final Identifier id;
		GpuTexture depth;
		GpuTextureView depthView;
		int w, h;
		String of = "";
		long used;

		Canvas(String name) {
			id = Identifier.of(DeflinkClient.MOD_ID, name);
			MinecraftClient.getInstance().getTextureManager().registerTexture(id, this);
			sampler = RenderSystem.getSamplerCache().get(AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.LINEAR, false);
		}

		void size(int nw, int nh) {
			if (glTexture != null && nw == w && nh == h) return;
			free();
			w = nw; h = nh;
			var dev = RenderSystem.getDevice();
			glTexture = dev.createTexture(() -> "deflink window", GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_COPY_SRC, TextureFormat.RGBA8, w, h, 1, 1);
			glTextureView = dev.createTextureView(glTexture);
			depth = dev.createTexture(() -> "deflink window depth", GpuTexture.USAGE_RENDER_ATTACHMENT, TextureFormat.DEPTH32, w, h, 1, 1);
			depthView = dev.createTextureView(depth);
		}

		void clear(int rgb) { RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(glTexture, 0xFF000000 | rgb, depth, 1.0); }

		void free() {
			if (glTextureView != null) glTextureView.close();
			if (glTexture != null) glTexture.close();
			if (depthView != null) depthView.close();
			if (depth != null) depth.close();
			glTextureView = depthView = null;
			glTexture = depth = null;
		}
	}

	private static Canvas[] pictures;
	/** Window -> its picture this frame. */
	private static final Map<String, Canvas> PAINTED = new HashMap<>();

	/** The camera stands: paint the other side of the windows I can see, exactly as it looks from here. */
	public static void paint(float tick) {
		PAINTED.clear();
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null || mc.player == null || all().isEmpty() || Config.get().panicHidden) return;
		Camera cam = mc.gameRenderer.getCamera();
		Vec3d eye = cam.getCameraPos();
		Vec3d dir = Vec3d.fromPolar(cam.getPitch(), cam.getYaw());
		List<Object[]> l = new ArrayList<>();
		for (Win a : all().values()) {
			if (!here(a, mc)) continue;
			Vec3d mid = a.base().add(0, a.h / 2.0, 0), v = eye.subtract(mid);
			double front = v.x * a.n.getOffsetX() + v.z * a.n.getOffsetZ(), dist = v.length();
			if (front < 0.03 || dist > 48) continue;
			if (-v.dotProduct(dir) < -Math.max(a.w, a.h)) continue; // behind me
			l.add(new Object[]{a, dist, front});
		}
		if (l.isEmpty()) return;
		l.sort(java.util.Comparator.comparingDouble(o -> (double) o[1]));
		long now = System.currentTimeMillis();
		if (pictures == null) { pictures = new Canvas[PICTURES]; for (int i = 0; i < PICTURES; i++) pictures[i] = new Canvas("window/" + i); }
		for (int i = 0; i < Math.min(PICTURES, l.size()); i++) {
			Win a = (Win) l.get(i)[0], b = other(a);
			if (b == null) continue;
			Eye e = EYES.computeIfAbsent(b.id, Eye::new);
			e.used = now;
			if (e.view == null) continue;
			Canvas c = null;
			for (Canvas q : pictures) if (q.of.equals(a.id)) c = q;
			if (c == null) { c = pictures[0]; for (Canvas q : pictures) if (q.used < c.used) c = q; c.of = a.id; }
			c.used = now;
			see(mc, e.view, a, b, c, eye, (double) l.get(i)[1], (double) l.get(i)[2], tick);
			PAINTED.put(a.id, c);
		}
	}

	private static void see(MinecraftClient mc, SliceView view, Win a, Win b, Canvas c, Vec3d eye, double dist, double front, float tick) {
		// as many dots as it covers on the screen
		double px = a.h / Math.max(0.4, dist) * mc.getWindow().getFramebufferHeight() / 1.4;
		int th = 128;
		for (int s : new int[]{256, 384, 512, 768, 1024, 1440}) if (px > th) th = s;
		if (Config.get().lite) th = Math.min(th, 384);
		c.size(Math.min(2560, th * a.w / a.h), th);
		c.clear(view.s.fog);
		Vec3d pa = a.base(), pb = b.base();
		Direction ra = a.right(), rb = b.right();
		double side = (eye.x - pa.x) * ra.getOffsetX() + (eye.z - pa.z) * ra.getOffsetZ(), up = eye.y - pa.y;
		// my place, carried over to the other side: as far behind that window as I'm in front of this one
		double ex = pb.x - rb.getOffsetX() * side - b.n.getOffsetX() * front, ez = pb.z - rb.getOffsetZ() * side - b.n.getOffsetZ() * front, ey = pb.y + up;
		float n = (float) Math.max(0.02, front), far = FAR + n;
		Matrix4f proj = new Matrix4f().frustum((float) (-a.w / 2.0 - side), (float) (a.w / 2.0 - side), (float) -up, (float) (a.h - up), n, far + 30);
		float yaw = b.n.getPositiveHorizontalDegrees();
		view.draw(c.getGlTextureView(), c.depthView, proj, new Matrix4f().rotateY((float) Math.toRadians(yaw + 180)), ex, ey, ez, yaw, 0, far, tick);
	}

	private static final Identifier FRAME = Identifier.ofVanilla("textures/block/dark_oak_planks.png");

	/** The windows on the walls: frame, and the picture in it. */
	public static void renderWorld(WorldRenderContext ctx) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null || mc.player == null || Config.get().panicHidden || ctx.matrices() == null || ctx.consumers() == null) return;
		Vec3d cam = mc.gameRenderer.getCamera().getCameraPos();
		for (Win a : all().values()) if (here(a, mc) && a.base().squaredDistanceTo(cam) < 96 * 96) one(ctx, mc, a, cam, 0xFFFFFFFF);
		if (placing) { Win s = spot(mc); if (s != null) one(ctx, mc, s, cam, fits(mc, s) ? 0xFF7CFF9A : 0xFFFF6A6A); }
	}

	private static void one(WorldRenderContext ctx, MinecraftClient mc, Win a, Vec3d cam, int tint) {
		MatrixStack m = ctx.matrices();
		VertexConsumerProvider out = ctx.consumers();
		Vec3d p = a.base();
		m.push();
		m.translate(p.x - cam.x, p.y - cam.y, p.z - cam.z);
		m.multiply(new org.joml.Quaternionf().rotationY((float) Math.toRadians(-a.n.getPositiveHorizontalDegrees())));
		// now x goes to the viewer's right, z comes towards the viewer
		var e = m.peek();
		float w = a.w / 2f, h = a.h, z = 0.015f;
		BlockPos lp = a.wall.offset(a.n);
		int light = WorldRenderer.getLightmapCoordinates(mc.world, lp);
		Canvas c = PAINTED.get(a.id);
		if (c != null) {
			VertexConsumer v = out.getBuffer(RenderLayers.text(c.id));
			int full = 0xF000F0;
			v.vertex(e, -w, h, z).color(-1).texture(0, 1).light(full);
			v.vertex(e, -w, 0, z).color(-1).texture(0, 0).light(full);
			v.vertex(e, w, 0, z).color(-1).texture(1, 0).light(full);
			v.vertex(e, w, h, z).color(-1).texture(1, 1).light(full);
		} else {
			VertexConsumer v = out.getBuffer(RenderLayers.debugQuads());
			int t = tint == -1 ? 0xFF232A36 : tint & 0x60FFFFFF, b = tint == -1 ? 0xFF11151D : tint & 0x40FFFFFF;
			v.vertex(e, -w, h, z).color(t); v.vertex(e, -w, 0, z).color(b); v.vertex(e, w, 0, z).color(b); v.vertex(e, w, h, z).color(t);
			if (tint == -1) {
				Win o = other(a);
				String s = o == null ? "Waiting for " + (a.who.equals(TeamStore.get().myUuid()) ? "the other side" : TeamStore.get().nameOf(a.who)) : o.snap.isEmpty() ? "Nobody has been there yet" : "Opening...";
				TextRenderer tr = mc.textRenderer;
				float k = Math.min(0.02f, (a.w - 0.3f) / tr.getWidth(s));
				m.push();
				m.translate(0, h / 2, z + 0.01);
				m.scale(k, -k, k);
				tr.draw(s, -tr.getWidth(s) / 2f, -4, 0xFFB8C0D0, false, m.peek().getPositionMatrix(), out, TextRenderer.TextLayerType.POLYGON_OFFSET, 0, 0xF000F0);
				m.pop();
			}
		}
		VertexConsumer f = out.getBuffer(RenderLayers.entityCutoutNoCull(FRAME));
		float t = 0.07f, d = 0.09f;
		bar(f, e, -w - t, -t, w + t, 0, d, tint, light);
		bar(f, e, -w - t, h, w + t, h + t, d, tint, light);
		bar(f, e, -w - t, 0, -w, h, d, tint, light);
		bar(f, e, w, 0, w + t, h, d, tint, light);
		m.pop();
	}

	/** A strip of wood on the wall. */
	private static void bar(VertexConsumer v, MatrixStack.Entry e, float x0, float y0, float x1, float y1, float d, int c, int light) {
		int dark = shade(c, 0.75f), low = shade(c, 0.55f);
		quad(v, e, new float[]{x0, y1, d, x0, y0, d, x1, y0, d, x1, y1, d}, x1 - x0, y1 - y0, c, light, 0, 0, 1);
		quad(v, e, new float[]{x0, y1, 0, x0, y1, d, x1, y1, d, x1, y1, 0}, x1 - x0, d, c, light, 0, 1, 0);
		quad(v, e, new float[]{x0, y0, d, x0, y0, 0, x1, y0, 0, x1, y0, d}, x1 - x0, d, low, light, 0, -1, 0);
		quad(v, e, new float[]{x0, y1, 0, x0, y0, 0, x0, y0, d, x0, y1, d}, d, y1 - y0, dark, light, -1, 0, 0);
		quad(v, e, new float[]{x1, y1, d, x1, y0, d, x1, y0, 0, x1, y1, 0}, d, y1 - y0, dark, light, 1, 0, 0);
	}

	private static int shade(int c, float k) { return c & 0xFF000000 | (int) ((c >> 16 & 255) * k) << 16 | (int) ((c >> 8 & 255) * k) << 8 | (int) ((c & 255) * k); }

	private static void quad(VertexConsumer v, MatrixStack.Entry e, float[] p, float tw, float th, int c, int light, float nx, float ny, float nz) {
		float[] u = {0, 0, tw, tw}, q = {0, th, th, 0};
		for (int i = 0; i < 4; i++) v.vertex(e, p[i * 3], p[i * 3 + 1], p[i * 3 + 2]).color(c).texture(u[i], q[i]).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, nx, ny, nz);
	}

	public static void renderHud(DrawContext ctx) {
		if (!placing) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.currentScreen != null || mc.options.hudHidden) return;
		TextRenderer tr = mc.textRenderer;
		String a = "Window " + SIZES[size][0] + " × " + SIZES[size][1], b = "Left click: place   ·   Scroll: size   ·   Right click: stop";
		int w = Math.max(tr.getWidth(a), tr.getWidth(b)) + 16, x = (ctx.getScaledWindowWidth() - w) / 2, y = ctx.getScaledWindowHeight() - 92;
		Theme.round(ctx, x, y, x + w, y + 28, 4, 0xB0101218, 0xB0101218);
		ctx.drawCenteredTextWithShadow(tr, a, x + w / 2, y + 5, Theme.ACC);
		ctx.drawCenteredTextWithShadow(tr, b, x + w / 2, y + 16, 0xFFC8CCD6);
	}

	/** For the tests: the other side is painted and complete. */
	public static boolean showing(String id) {
		Win a = all().get(id), b = a == null ? null : other(a);
		Eye e = b == null ? null : EYES.get(b.id);
		return PAINTED.containsKey(id) && e != null && e.view != null && e.view.ready();
	}
	/** For the tests: people and animals seen through it. */
	public static int ghosts(String id) { Win b = other(all().get(id)); Eye e = b == null ? null : EYES.get(b.id); return e == null || e.view == null ? 0 : e.view.ghosts.size(); }
}
