package dev.luca.deflink.test;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;
import net.minecraft.world.chunk.ChunkStatus;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Not a test: photographs real Minecraft worlds for the menu's themes. Runs only when DEFLINK_SCENES is set:
 * "scan" or "scan:name,name" looks for good spots; "shoot:name=x/y/z/yaw/pitch;..." takes the final pictures.
 */
public class SceneShots implements FabricClientGameTest {
	record Spot(String name, String dim, String biome, String kind, int time) {}

	static final Spot[] SPOTS = {
			new Spot("mountains", "overworld", "jagged_peaks", "land", 1500),
			new Spot("stony", "overworld", "stony_peaks", "land", 1500),
			new Spot("frozen", "overworld", "frozen_peaks", "land", 1500),
			new Spot("windy", "overworld", "windswept_hills", "land", 1500),
			new Spot("cherry", "overworld", "cherry_grove", "land", 2500),
			new Spot("snow", "overworld", "ice_spikes", "land", 23600),
			new Spot("mesa", "overworld", "eroded_badlands", "land", 12200),
			new Spot("jungle", "overworld", "jungle", "land", 3000),
			new Spot("reef", "overworld", "warm_ocean", "water", 6000),
			new Spot("lush", "overworld", "lush_caves", "cave", 6000),
			new Spot("dripstone", "overworld", "dripstone_caves", "cave", 6000),
			new Spot("deepdark", "overworld", "deep_dark", "cave", 6000),
			new Spot("meadow", "overworld", "flower_forest", "land", 1000),
			new Spot("crimson", "the_nether", "crimson_forest", "cave", 6000),
			new Spot("warped", "the_nether", "warped_forest", "cave", 6000),
			new Spot("lava", "the_nether", "nether_wastes", "cave", 6000),
			new Spot("end", "the_end", "end_highlands", "land", 6000)};

	private static final class Cand { Vec3d p; float yaw, pitch; double score; }

	@Override
	public void runTest(ClientGameTestContext context) {
		String job = System.getenv("DEFLINK_SCENES");
		if (job == null) return;
		context.runOnClient(mc -> {
			mc.options.getMenuBackgroundBlurriness().setValue(0);
			mc.options.getViewDistance().setValue(3);
			mc.options.getSimulationDistance().setValue(5);
			mc.options.getCloudRenderDistance().setValue(24);
			mc.options.getGamma().setValue(1.0);
		});
		if (job.contains("farlands")) farlands(context, job);
		if (job.equals("farlands")) return;
		boolean scan = job.startsWith("scan");
		String rest = job.contains(":") ? job.substring(job.indexOf(':') + 1) : "";
		try (TestSingleplayerContext sp = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(w -> w.setSeed("deflink")).create()) {
			prepare(context, sp);
			if (scan) {
				for (Spot s : SPOTS) {
					if (!rest.isEmpty() && !List.of(rest.split(",")).contains(s.name)) continue;
					try { scan(context, sp, s); } catch (Throwable t) { say(s.name + " failed: " + t); }
				}
			} else for (String one : rest.split(";")) {
				String[] kv = one.split("="), v = kv[1].split("/");
				String base = kv[0].replaceAll("[0-9]", "");
				Spot s = null;
				for (Spot x : SPOTS) if (x.name.equals(base)) s = x;
				if (s == null) continue;
				shoot(context, sp, s, new Vec3d(Double.parseDouble(v[0]), Double.parseDouble(v[1]), Double.parseDouble(v[2])), Float.parseFloat(v[3]), Float.parseFloat(v[4]), 11, "scene_" + kv[0], 1280, 720);
			}
		}
	}

	static void say(String s) { dev.luca.deflink.DeflinkClient.LOGGER.info("SCENE {}", s); }

	private static void prepare(ClientGameTestContext context, TestSingleplayerContext sp) {
		sp.getServer().runCommand("gamemode spectator @p");
		sp.getServer().runCommand("effect give @p minecraft:night_vision infinite 0 true");
		sp.getServer().runCommand("weather clear");
		context.runOnClient(mc -> { mc.options.hudHidden = true; dev.luca.deflink.config.Config.get().liteOffered = true; dev.luca.deflink.config.Config.get().panicHidden = true; });
	}

	private static ServerWorld world(MinecraftServer s, String dim) {
		return s.getWorld(RegistryKey.of(RegistryKeys.WORLD, Identifier.ofVanilla(dim)));
	}

	private static void scan(ClientGameTestContext context, TestSingleplayerContext sp, Spot s) {
		List<Cand> best = sp.getServer().computeOnServer(server -> {
			ServerWorld w = world(server, s.dim);
			BlockPos from = s.dim.equals("the_end") ? new BlockPos(1500, 64, 0) : new BlockPos(0, s.kind.equals("cave") && s.dim.equals("overworld") ? -20 : 64, 0);
			var hit = w.locateBiome(b -> b.matchesId(Identifier.ofVanilla(s.biome)), from, 6400, 32, 64);
			if (hit == null) { say(s.name + ": biome not found"); return List.<Cand>of(); }
			BlockPos at = hit.getFirst();
			say(s.name + " biome at " + at.toShortString());
			load(w, at, 7);
			Random r = new Random(7);
			List<Cand> all = new ArrayList<>();
			for (int i = 0; i < 260; i++) {
				int x = at.getX() + r.nextInt(120) - 60, z = at.getZ() + r.nextInt(120) - 60, y;
				if (s.kind.equals("cave")) y = Math.max(w.getBottomY() + 6, (s.dim.equals("overworld") ? at.getY() : 64) + r.nextInt(70) - 35);
				else if (s.kind.equals("water")) y = w.getTopY(Heightmap.Type.OCEAN_FLOOR, x, z) + 2 + r.nextInt(5);
				else y = w.getTopY(Heightmap.Type.MOTION_BLOCKING, x, z) + 2 + r.nextInt(s.name.equals("meadow") || s.name.equals("cherry") ? 7 : 14);
				BlockPos p = new BlockPos(x, y, z);
				boolean ok = s.kind.equals("water") ? w.getBlockState(p).isOf(Blocks.WATER) && w.getBlockState(p.up(3)).isOf(Blocks.WATER) : w.getBlockState(p).isAir() && w.getBlockState(p.up()).isAir();
				if (!ok || s.kind.equals("cave") && !w.getBiome(p).matchesId(Identifier.ofVanilla(s.biome))) continue;
				for (int k = 0; k < 8; k++) {
					Cand c = new Cand();
					c.p = Vec3d.ofCenter(p); c.yaw = k * 45 + r.nextInt(30); c.pitch = s.kind.equals("land") ? 4 + r.nextInt(12) : r.nextInt(16);
					double sum = 0, near = 0; int sky = 0, n = 0, mid = 0, own = 0, up = 0;
					for (int a = -3; a <= 3; a++) for (int b = -2; b <= 2; b++) {
						Vec3d dir = Vec3d.fromPolar(c.pitch + b * 13, c.yaw + a * 12);
						var h = w.raycast(new RaycastContext(c.p, c.p.add(dir.multiply(90)), RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, net.minecraft.block.ShapeContext.absent()));
						double d = h.getType() == HitResult.Type.MISS ? 90 : h.getPos().distanceTo(c.p);
						n++; sum += Math.min(d, 60);
						if (d >= 90) sky++; else if (d > 14) mid++;
						if (d < 6) near++;
						if (d < 90 && w.getBiome(BlockPos.ofFloored(h.getPos())).matchesId(Identifier.ofVanilla(s.biome))) own++;
						if (d < 90 && h.getPos().y > c.p.y + 6) up++;
					}
					double skyShare = sky / (double) n;
					c.score = sum / n + mid * 1.6 - near * 6 + own * (s.kind.equals("land") ? 3 : 0) + up * (s.kind.equals("land") && !s.name.equals("meadow") ? 3 : 0) - (s.kind.equals("land") ? Math.abs(skyShare - 0.38) * 90 : 0);
					all.add(c);
				}
			}
			all.sort((a, b) -> Double.compare(b.score, a.score));
			List<Cand> out = new ArrayList<>();
			for (Cand c : all) {
				boolean far = true;
				for (Cand o : out) if (o.p.distanceTo(c.p) < 16 && Math.abs(o.yaw - c.yaw) < 60) far = false;
				if (far) out.add(c);
				if (out.size() >= 5) break;
			}
			return out;
		});
		int i = 0;
		for (Cand c : best) {
			i++;
			say(String.format(java.util.Locale.ROOT, "%s%d=%.1f/%.1f/%.1f/%.0f/%.0f score %.0f", s.name, i, c.p.x, c.p.y, c.p.z, c.yaw, c.pitch, c.score));
			shoot(context, sp, s, c.p, c.yaw, c.pitch, 7, "scan_" + s.name + i, 480, 270);
		}
	}

	private static void load(ServerWorld w, BlockPos at, int r) {
		int cx = at.getX() >> 4, cz = at.getZ() >> 4;
		for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) w.getChunk(cx + x, cz + z, ChunkStatus.FULL, true);
	}

	private static void shoot(ClientGameTestContext context, TestSingleplayerContext sp, Spot s, Vec3d p, float yaw, float pitch, int dist, String name, int w, int h) {
		sp.getServer().runOnServer(server -> load(world(server, s.dim), BlockPos.ofFloored(p), dist + 1));
		context.runOnClient(mc -> mc.options.getViewDistance().setValue(dist));
		sp.getServer().runCommand(s.dim.equals("the_nether") ? "effect clear @p" : "effect give @p minecraft:night_vision infinite 0 true");
		if (s.name.equals("lush") && name.startsWith("scene")) sp.getServer().runOnServer(server -> {
			// a flooded lush cave: every hole filled with water, plants stay
			ServerWorld lw = server.getOverworld();
			BlockPos c = BlockPos.ofFloored(p);
			int n = 0;
			for (BlockPos q : BlockPos.iterate(c.add(-60, -14, -60), c.add(60, 24, 60))) {
				BlockState st = lw.getBlockState(q);
				BlockState to = st.isAir() || st.isOf(Blocks.LAVA) ? Blocks.WATER.getDefaultState() : st.contains(net.minecraft.state.property.Properties.WATERLOGGED) ? st.with(net.minecraft.state.property.Properties.WATERLOGGED, true) : null;
				if (to != null) { lw.setBlockState(q.toImmutable(), to, Block.NOTIFY_LISTENERS | Block.FORCE_STATE | Block.SKIP_DROPS, 0); n++; }
			}
			say("flooded " + n);
		});
		sp.getServer().runCommand("time set " + s.time);
		sp.getServer().runCommand(String.format(java.util.Locale.ROOT, "execute in minecraft:%s run tp @p %.2f %.2f %.2f %.1f %.1f", s.dim, p.x, p.y - 1.62, p.z, yaw, pitch));
		context.waitTicks(dist > 8 ? 140 : 45);
		context.takeScreenshot(TestScreenshotOptions.of(name).withSize(w, h));
	}

	// ------------------------------------------------------------------ the Far Lands

	/** Classic gradient noise, with the old overflow: past 2^31 the cell number sticks and the blend runs away. */
	private static final class Noise {
		final int[] p = new int[512];
		final double ox, oy, oz;

		Noise(Random r) {
			ox = r.nextDouble() * 256; oy = r.nextDouble() * 256; oz = r.nextDouble() * 256;
			for (int i = 0; i < 256; i++) p[i] = i;
			for (int i = 0; i < 256; i++) { int j = r.nextInt(256 - i) + i, t = p[i]; p[i] = p[j]; p[j] = t; p[i + 256] = p[i]; }
		}

		static double grad(int h, double x, double y, double z) {
			h &= 15;
			double u = h < 8 ? x : y, v = h < 4 ? y : h != 12 && h != 14 ? z : x;
			return ((h & 1) == 0 ? u : -u) + ((h & 2) == 0 ? v : -v);
		}
		static double fade(double t) { return t * t * t * (t * (t * 6 - 15) + 10); }
		static double lerp(double t, double a, double b) { return a + t * (b - a); }

		double at(double x, double y, double z) {
			x += ox; y += oy; z += oz;
			int X = (int) x, Y = (int) y, Z = (int) z; // sticks at 2147483647: this is what made the Far Lands
			if (x < X) X--; if (y < Y) Y--; if (z < Z) Z--;
			x -= X; y -= Y; z -= Z;
			X &= 255; Y &= 255; Z &= 255;
			double u = fade(x), v = fade(y), w = fade(z);
			int a = p[X] + Y, aa = p[a & 511] + Z, ab = p[a + 1 & 511] + Z, b = p[X + 1] + Y, ba = p[b & 511] + Z, bb = p[b + 1 & 511] + Z;
			return lerp(w, lerp(v, lerp(u, grad(p[aa & 511], x, y, z), grad(p[ba & 511], x - 1, y, z)), lerp(u, grad(p[ab & 511], x, y - 1, z), grad(p[bb & 511], x - 1, y - 1, z))),
					lerp(v, lerp(u, grad(p[aa + 1 & 511], x, y, z - 1), grad(p[ba + 1 & 511], x - 1, y, z - 1)), lerp(u, grad(p[ab + 1 & 511], x, y - 1, z - 1), grad(p[bb + 1 & 511], x - 1, y - 1, z - 1))));
		}
	}

	private static double octaves(Noise[] n, double x, double y, double z, double sx, double sy, double sz) {
		double v = 0, f = 1;
		for (Noise o : n) { v += o.at(x * sx * f, y * sy * f, z * sz * f) / f; f /= 2; }
		return v;
	}

	private void farlands(ClientGameTestContext context, String job) {
		Spot s = new Spot("farlands", "overworld", "", "land", 1800);
		int SX = 176, SZ = 224, H = 128, base = -60;
		try (TestSingleplayerContext sp = context.worldBuilder().create()) {
			prepare(context, sp);
			sp.getServer().runOnServer(server -> {
				ServerWorld w = server.getOverworld();
				Random r = new Random(1234);
				Noise[] lo = new Noise[16], hi = new Noise[16], sel = new Noise[8];
				for (int i = 0; i < 16; i++) lo[i] = new Noise(r);
				for (int i = 0; i < 16; i++) hi[i] = new Noise(r);
				for (int i = 0; i < 8; i++) sel[i] = new Noise(r);
				double k = 684.412;
				// the density grid of old terrain: one value every 4x8x4 blocks, blended in between
				int gx = SX / 4 + 1, gy = H / 8 + 1, gz = SZ / 4 + 1;
				double[][][] d = new double[gx][gy][gz];
				long wall = 12_550_820L / 4;
				for (int x = 0; x < gx; x++) for (int z = 0; z < gz; z++) for (int y = 0; y < gy; y++) {
					double X = wall - 14 + x, Z = z;
					double a = octaves(lo, X, y, Z, k, k, k) / 512, b = octaves(hi, X, y, Z, k, k, k) / 512, c = (octaves(sel, X, y, Z, k / 80, k / 160, k / 80) / 10 + 1) / 2;
					double v = c < 0 ? a : c > 1 ? b : a + (b - a) * c;
					double off = (y - 8.5) * 12 * 128 / 128 / 0.6;
					if (off < 0) off *= 4;
					v -= off;
					if (y > gy - 4) { double t = (y - (gy - 4)) / 3.0; v = v * (1 - t) - 10 * t; }
					d[x][y][z] = v;
				}
				for (int cx = 0; cx <= SX / 16; cx++) for (int cz = 0; cz <= SZ / 16; cz++) w.getChunk(cx, cz);
				BlockState stone = Blocks.STONE.getDefaultState(), dirt = Blocks.DIRT.getDefaultState(), grass = Blocks.GRASS_BLOCK.getDefaultState(), water = Blocks.WATER.getDefaultState(), sand = Blocks.SAND.getDefaultState();
				BlockPos.Mutable p = new BlockPos.Mutable();
				int fl = Block.NOTIFY_LISTENERS | Block.FORCE_STATE | Block.SKIP_DROPS;
				for (int x = 0; x < SX; x++) for (int z = 0; z < SZ; z++) {
					int depth = -1;
					for (int y = H - 1; y >= 0; y--) {
						int ix = x / 4, iy = y / 8, iz = z / 4;
						double fx = x % 4 / 4.0, fy = y % 8 / 8.0, fz = z % 4 / 4.0;
						double v = Noise.lerp(fy, Noise.lerp(fx, Noise.lerp(fz, d[ix][iy][iz], d[ix][iy][iz + 1]), Noise.lerp(fz, d[ix + 1][iy][iz], d[ix + 1][iy][iz + 1])),
								Noise.lerp(fx, Noise.lerp(fz, d[ix][iy + 1][iz], d[ix][iy + 1][iz + 1]), Noise.lerp(fz, d[ix + 1][iy + 1][iz], d[ix + 1][iy + 1][iz + 1])));
						BlockState st;
						if (v > 0) { depth++; st = depth == 0 ? y < 63 ? y > 58 ? sand : dirt : grass : depth < 4 ? y < 64 && y > 57 ? sand : dirt : stone; }
						else { depth = -1; st = y < 64 ? water : null; }
						if (st == null) continue;
						if (y < 40 && st != water && depth > 6) continue; // nobody sees down there
						w.setBlockState(p.set(x, base + y, z), st, fl, 0);
					}
				}
				say("far lands built");
			});
			context.waitTicks(60);
			if (job.contains("farlands@")) {
				String[] v = job.substring(job.indexOf("farlands@") + 9).split(";")[0].split("/");
				shoot(context, sp, s, new Vec3d(Double.parseDouble(v[0]), Double.parseDouble(v[1]), Double.parseDouble(v[2])), Float.parseFloat(v[3]), Float.parseFloat(v[4]), 11, "scene_farlands", 1280, 720);
				return;
			}
			double[][] views = {{20, 40, 112, -80, 6}, {12, 34, 100, -85, 2}, {24, 30, 130, -100, 0}};
			for (int i = 0; i < views.length; i++) { double[] v = views[i]; shoot(context, sp, s, new Vec3d(v[0], v[1], v[2]), (float) v[3], (float) v[4], 9, "scan_farlands" + (i + 1), 480, 270); }
		}
	}
}
