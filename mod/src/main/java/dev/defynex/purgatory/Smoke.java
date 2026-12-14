package dev.defynex.purgatory;

import net.minecraft.block.BlockState;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/** CI check: boots a real server, generates each sector around its start and exit, logs what is there, then stops. */
final class Smoke {
	private Smoke() {}

	static void run(MinecraftServer server) {
		boolean ok = true;
		for (Sector s : Sector.values()) {
			ServerWorld w = server.getWorld(s.key);
			if (w == null) { Purgatory.LOGGER.error("SMOKE FAIL {}: dimension missing", s.id); ok = false; continue; }
			try {
				long seed = w.getSeed();
				Vec3d sp = Run.spawn(s, seed);
				BlockPos at = BlockPos.ofFloored(sp);
				dev.defynex.purgatory.gen.Builder.around(w, sp.x, sp.z, 1);
				BlockState below = w.getBlockState(at.down()), here = w.getBlockState(at);
				double[] e = s.exit(seed);
				BlockPos ex = BlockPos.ofFloored(e[0], 60, e[1]);
				dev.defynex.purgatory.gen.Builder.around(w, e[0], e[1], 1);
				StringBuilder column = new StringBuilder();
				for (int y = 30; y <= 170; y += 10) {
					String b = w.getBlockState(new BlockPos(ex.getX(), y, ex.getZ())).getBlock().toString().replace("Block{minecraft:", "").replace("}", "");
					column.append(y).append('=').append(b).append(' ');
				}
				boolean solid = !below.isAir() || (s == Sector.STILL_WATER && column.indexOf("water") > 0);
				Purgatory.LOGGER.info("SMOKE {} {}: spawn {} below={} at={} | exit {} {} column: {}", solid ? "OK" : "FAIL", s.id,
						at.toShortString(), below.getBlock(), here.getBlock(), (int) e[0], (int) e[1], column);
				if (!solid) ok = false;
				if (s == Sector.SPREAD) {
					double[] u = dev.defynex.purgatory.gen.SpreadGen.path(seed);
					int stones = 0;
					for (int k = 2; k < 20; k++) {
						dev.defynex.purgatory.gen.Builder.around(w, u[0] * k * 3, u[1] * k * 3, 0);
						for (int y = 37; y <= 44; y++) for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++)
							if (!w.getBlockState(BlockPos.ofFloored(u[0] * k * 3 + dx, y, u[1] * k * 3 + dz)).isAir()) { stones++; dx = 9; dz = 9; y = 99; }
					}
					boolean barrel = false;
					for (int dy = 38; dy <= 44; dy++) if (w.getBlockState(BlockPos.ofFloored(e[0], dy, e[1])).isOf(net.minecraft.block.Blocks.BARREL)) barrel = true;
					Purgatory.LOGGER.info("SMOKE {} spread path: {}/18 steps have stones, barrel at exit: {}", stones >= 16 && barrel ? "OK" : "FAIL", stones, barrel);
					if (stones < 16 || !barrel) ok = false;
				}
			} catch (Exception ex) {
				Purgatory.LOGGER.error("SMOKE FAIL {}: {}", s.id, ex.toString(), ex);
				ok = false;
			}
		}
		Purgatory.LOGGER.info(ok ? "SMOKE ALL OK" : "SMOKE HAD FAILURES");
		server.stop(false);
	}
}
