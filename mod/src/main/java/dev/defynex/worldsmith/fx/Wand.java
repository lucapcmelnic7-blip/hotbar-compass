package dev.defynex.worldsmith.fx;

import com.google.gson.JsonObject;
import dev.defynex.worldsmith.DimSettings;
import dev.defynex.worldsmith.Dims;
import dev.defynex.worldsmith.Players;
import dev.defynex.worldsmith.net.Net;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The Worldsmith wand: select zones, open the effect editor, and see effects as particle outlines. */
public final class Wand {
	private Wand() {}

	/** Selection per builder: dimension id + two corners. */
	private record Sel(String dim, BlockPos a, BlockPos b) {}

	private static final Map<UUID, Sel> sel = new HashMap<>();

	public static boolean holding(ServerPlayerEntity p) {
		return p.getMainHandStack().isOf(Content.WAND) || p.getOffHandStack().isOf(Content.WAND);
	}

	private static String dimOf(ServerPlayerEntity p) {
		DimSettings d = Dims.of(p.getEntityWorld());
		return d == null ? null : d.id;
	}

	public static void corner(ServerPlayerEntity p, BlockPos pos, boolean first) {
		String dim = dimOf(p);
		if (dim == null) { p.sendMessage(Text.literal("The wand works inside Worldsmith dimensions.").formatted(Formatting.RED), true); return; }
		Sel s = sel.get(p.getUuid());
		if (s == null || !s.dim.equals(dim)) s = new Sel(dim, pos, pos);
		s = first ? new Sel(dim, pos, s.b) : new Sel(dim, s.a, pos);
		sel.put(p.getUuid(), s);
		int dx = Math.abs(s.a.getX() - s.b.getX()) + 1, dy = Math.abs(s.a.getY() - s.b.getY()) + 1, dz = Math.abs(s.a.getZ() - s.b.getZ()) + 1;
		p.sendMessage(Text.literal((first ? "Corner 1 " : "Corner 2 ") + pos.toShortString() + "   zone " + dx + "×" + dy + "×" + dz)
				.formatted(Formatting.GOLD), true);
	}

	/** Opens the editor: focus = a block ("block"), the selection ("zone"), or everything ("all"). */
	public static void open(ServerPlayerEntity p, String mode, BlockPos block) {
		String dim = dimOf(p);
		if (dim == null) { p.sendMessage(Text.literal("The wand works inside Worldsmith dimensions.").formatted(Formatting.RED), true); return; }
		JsonObject f = new JsonObject();
		Sel s = sel.get(p.getUuid());
		if (s != null && s.dim.equals(dim)) {
			f.addProperty("sx", s.a.getX()); f.addProperty("sy", s.a.getY()); f.addProperty("sz", s.a.getZ());
			f.addProperty("sx2", s.b.getX()); f.addProperty("sy2", s.b.getY()); f.addProperty("sz2", s.b.getZ());
		}
		f.addProperty("mode", mode);
		if (block != null) { f.addProperty("x", block.getX()); f.addProperty("y", block.getY()); f.addProperty("z", block.getZ()); }
		Net.send(p, new Net.NodeEditor(dim, DimSettings.GSON.toJson(Nodes.list(dim)), f.toString(), true));
	}

	public static void refresh(MinecraftServer s, String dim) {
		for (ServerPlayerEntity p : s.getPlayerManager().getPlayerList())
			if (Players.isBuilder(p) && dim.equals(dimOf(p)))
				Net.send(p, new Net.NodeEditor(dim, DimSettings.GSON.toJson(Nodes.list(dim)), "{}", false));
	}

	public static void save(ServerPlayerEntity p, String dim, String json) {
		if (!Players.isBuilder(p) || Dims.get(dim) == null) return;
		Node n = DimSettings.GSON.fromJson(json, Node.class);
		if (n == null) return;
		Nodes.put(dim, n);
		refresh(p.getEntityWorld().getServer(), dim);
	}

	public static void command(ServerPlayerEntity p, String dim, int id, String cmd) {
		if (!Players.isBuilder(p) || Dims.get(dim) == null) return;
		Node n = Nodes.find(dim, id);
		switch (cmd) {
			case "delete" -> Nodes.remove(dim, id);
			case "capture" -> {
				if (n == null) return;
				int c = Nodes.capture(dim, n);
				p.sendMessage(Text.literal(c < 0 ? "Zone too big (max 65,536 blocks)" : "Remembered " + c + " blocks").formatted(c < 0 ? Formatting.RED : Formatting.GREEN), true);
			}
			case "fire" -> {
				if (n == null) return;
				if (n.kind.cat == Kind.Cat.TRIGGER) Nodes.signal(dim, n.channel, p, 0);
				else Nodes.signal(dim, n.channel, p, 0);
			}
			case "reset" -> Nodes.resetState(dim, id);
			case "toggle" -> { if (n != null) { n.enabled = !n.enabled; Nodes.put(dim, n); } }
			default -> {}
		}
		refresh(p.getEntityWorld().getServer(), dim);
	}

	// ------------------------------------------------------------------ outlines

	private static final int TRIGGER = 0x55FF77, LOGIC = 0x55CCFF, ACTION = 0xFF9944, SELECTION = 0xFFFFFF;

	public static void tick(MinecraftServer s) {
		if (s.getTicks() % 10 != 0) return;
		for (ServerPlayerEntity p : s.getPlayerManager().getPlayerList()) {
			if (!holding(p) || !Players.isBuilder(p)) continue;
			String dim = dimOf(p);
			if (dim == null) continue;
			ServerWorld w = p.getEntityWorld();
			int drawn = 0;
			for (Node n : Nodes.list(dim)) {
				if (drawn > 48) break;
				double cx = (n.minX() + n.maxX()) / 2.0, cy = (n.minY() + n.maxY()) / 2.0, cz = (n.minZ() + n.maxZ()) / 2.0;
				if (p.squaredDistanceTo(cx, cy, cz) > 64 * 64) continue;
				int col = n.kind.cat == Kind.Cat.TRIGGER ? TRIGGER : n.kind.cat == Kind.Cat.LOGIC ? LOGIC : ACTION;
				if (!n.enabled) col = 0x777777;
				box(w, p, n.minX(), n.minY(), n.minZ(), n.maxX() + 1, n.maxY() + 1, n.maxZ() + 1, col, n.kind.zone ? 0.8f : 0.6f);
				drawn++;
			}
			Sel sl = sel.get(p.getUuid());
			if (sl != null && sl.dim.equals(dim)) {
				box(w, p, Math.min(sl.a.getX(), sl.b.getX()), Math.min(sl.a.getY(), sl.b.getY()), Math.min(sl.a.getZ(), sl.b.getZ()),
						Math.max(sl.a.getX(), sl.b.getX()) + 1, Math.max(sl.a.getY(), sl.b.getY()) + 1, Math.max(sl.a.getZ(), sl.b.getZ()) + 1, SELECTION, 0.9f);
			}
			// what am I looking at?
			HitResult hit = p.raycast(32, 0f, false);
			if (hit instanceof BlockHitResult bh && hit.getType() == HitResult.Type.BLOCK) {
				BlockPos bp = bh.getBlockPos();
				StringBuilder sb = new StringBuilder();
				for (Node n : Nodes.list(dim)) {
					if (n.kind.zone ? !n.contains(bp.getX() + 0.5, bp.getY() + 0.5, bp.getZ() + 0.5) : !(n.x == bp.getX() && n.y == bp.getY() && n.z == bp.getZ())) continue;
					if (sb.length() > 0) sb.append("   ");
					sb.append(n.kind.cat == Kind.Cat.TRIGGER ? "◆ " : n.kind.cat == Kind.Cat.LOGIC ? "◇ " : "▶ ").append(n.kind.title);
					if (!n.channel.isEmpty()) sb.append(n.kind.cat == Kind.Cat.TRIGGER ? " → " : " ← ").append(n.channel);
				}
				if (sb.length() > 0) p.sendMessage(Text.literal(sb.toString()).formatted(Formatting.AQUA), true);
			}
		}
	}

	private static void box(ServerWorld w, ServerPlayerEntity p, double x1, double y1, double z1, double x2, double y2, double z2, int color, float size) {
		DustParticleEffect dust = new DustParticleEffect(color, size);
		double[][] edges = {
				{x1, y1, z1, x2, y1, z1}, {x1, y1, z2, x2, y1, z2}, {x1, y2, z1, x2, y2, z1}, {x1, y2, z2, x2, y2, z2},
				{x1, y1, z1, x1, y2, z1}, {x2, y1, z1, x2, y2, z1}, {x1, y1, z2, x1, y2, z2}, {x2, y1, z2, x2, y2, z2},
				{x1, y1, z1, x1, y1, z2}, {x2, y1, z1, x2, y1, z2}, {x1, y2, z1, x1, y2, z2}, {x2, y2, z1, x2, y2, z2}};
		for (double[] e : edges) {
			double len = Math.sqrt((e[3] - e[0]) * (e[3] - e[0]) + (e[4] - e[1]) * (e[4] - e[1]) + (e[5] - e[2]) * (e[5] - e[2]));
			int n = (int) Math.min(24, Math.max(2, len * 2));
			for (int i = 0; i <= n; i++) {
				double t = i / (double) n;
				w.spawnParticles(p, dust, true, false, e[0] + (e[3] - e[0]) * t, e[1] + (e[4] - e[1]) * t, e[2] + (e[5] - e[2]) * t, 1, 0, 0, 0, 0);
			}
		}
	}

	public static void forget(UUID u) { sel.remove(u); }

	/** The player's selection in the dimension they are in, or null. */
	public static net.minecraft.util.math.BlockBox box(ServerPlayerEntity p) {
		String dim = dimOf(p);
		Sel s = sel.get(p.getUuid());
		if (dim == null || s == null || !s.dim.equals(dim)) return null;
		return net.minecraft.util.math.BlockBox.create(s.a, s.b);
	}

	/** Sets the selection directly (tests and commands). */
	public static void select(ServerPlayerEntity p, BlockPos a, BlockPos b) {
		String dim = dimOf(p);
		if (dim != null) sel.put(p.getUuid(), new Sel(dim, a, b));
	}

	/** Moves the selection along with a moved build. */
	public static void shift(ServerPlayerEntity p, int dx, int dy, int dz) {
		Sel s = sel.get(p.getUuid());
		if (s != null) sel.put(p.getUuid(), new Sel(s.dim, s.a.add(dx, dy, dz), s.b.add(dx, dy, dz)));
	}
}
