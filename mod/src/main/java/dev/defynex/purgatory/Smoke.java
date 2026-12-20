package dev.defynex.purgatory;

import dev.defynex.purgatory.gen.Exits;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/** CI check: boots a real server, generates each sector at its arrival and nearest exit, checks what is there, then stops. */
final class Smoke {
	private Smoke() {}

	private static String name(BlockState s) {
		return s.getBlock().toString().replace("Block{minecraft:", "").replace("Block{purgatory:", "").replace("}", "");
	}

	static void run(MinecraftServer server) {
		boolean ok = true;
		for (Sector s : Sector.values()) {
			ServerWorld w = server.getWorld(s.key);
			if (w == null) { Purgatory.LOGGER.error("SMOKE FAIL {}: dimension missing", s.id); ok = false; continue; }
			try {
				long seed = Run.seed(w);
				long t0 = System.nanoTime();
				Vec3d sp = Run.spawn(s, seed);
				BlockPos at = BlockPos.ofFloored(sp);
				BlockState below = w.getBlockState(at.down()), here = w.getBlockState(at);
				boolean standable = s == Sector.LAKE ? below.isOf(Blocks.WATER) || below.isAir() && here.isAir() : !below.isAir() && !here.isSolidBlock(w, at);
				double[] e = Exits.nearest(seed, sp.x, sp.z);
				BlockPos ex = BlockPos.ofFloored(e[0], 0, e[1]);
				StringBuilder column = new StringBuilder();
				int lastY = -1;
				String last = "";
				for (int y = 0; y < 256; y++) {
					String b = name(w.getBlockState(ex.withY(y)));
					if (!b.equals(last)) { if (lastY >= 0) column.append(lastY).append('-').append(y - 1).append('=').append(last).append(' '); last = b; lastY = y; }
				}
				column.append(lastY).append("-255=").append(last);
				String col = column.toString();
				boolean exitOk = switch (s) {
					case LAKE -> col.contains("magma_block") || col.contains("bubble_column");
					case MOUNTAIN -> col.contains("rope");
					case FOREST, HOLLOW, SKY -> true;
					case CAVES -> col.contains("glowstone");
					case ASH -> col.contains("dark_oak_door");
					case LAVA -> col.contains("chiseled_polished_blackstone");
				};
				int[] n = Notes.pos(s, seed);
				boolean note = false;
				for (int y = 1; y < 256 && !note; y++) note = w.getBlockState(new BlockPos(n[0], y, n[1])).isOf(Blocks.LECTERN);
				if (!note) { ok = false; Purgatory.LOGGER.error("SMOKE FAIL {}: no note lectern at {} {}", s.id, n[0], n[1]); }
				else Purgatory.LOGGER.info("SMOKE OK {} note at {} {}", s.id, n[0], n[1]);
				long ms = (System.nanoTime() - t0) / 1_000_000;
				Purgatory.LOGGER.info("SMOKE {} {}: arrive {} below={} here={} | exit {} {} ({} away) {} | {} ms | column: {}",
						standable && exitOk ? "OK" : "FAIL", s.id, at.toShortString(), name(below), name(here),
						(int) e[0], (int) e[1], (int) Math.hypot(e[0] - sp.x, e[1] - sp.z), exitOk ? "exit ok" : "EXIT MISSING", ms, col);
				if (!standable || !exitOk) ok = false;
			} catch (Exception ex) {
				Purgatory.LOGGER.error("SMOKE FAIL {}: {}", s.id, ex.toString(), ex);
				ok = false;
			}
		}
		Purgatory.LOGGER.info(ok ? "SMOKE ALL OK" : "SMOKE HAD FAILURES");
		server.stop(false);
	}
}
