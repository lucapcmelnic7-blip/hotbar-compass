package dev.defynex.purgatory.test;

import dev.defynex.purgatory.Run;
import dev.defynex.purgatory.Sector;
import dev.defynex.purgatory.gen.Exits;
import dev.defynex.purgatory.gen.terrain.AshTerrain;
import dev.defynex.purgatory.gen.terrain.ForestTerrain;
import dev.defynex.purgatory.gen.terrain.HollowTerrain;
import dev.defynex.purgatory.gen.terrain.LavaTerrain;
import dev.defynex.purgatory.gen.terrain.MountainTerrain;
import dev.defynex.purgatory.gen.terrain.SkyTerrain;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.server.world.ServerWorld;

/** Walks through every sector and photographs the arrival, a look around, and the exit. */
public class SectorTour implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext sp = context.worldBuilder().create()) {
			sp.getServer().runCommand("gamerule doDaylightCycle false");
			context.waitTicks(20);
			entrance(context, sp);
			for (Sector s : Sector.values()) tour(context, sp, s);
		}
	}

	/** The skull cave in the overworld, built with the admin command, seen from four sides. */
	private static void entrance(ClientGameTestContext context, TestSingleplayerContext sp) {
		int y = sp.getServer().computeOnServer(server -> {
			ServerWorld w = server.getOverworld();
			w.getChunk(0, 0);
			return w.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, 0, 0);
		});
		sp.getServer().runCommand("gamemode spectator @p");
		sp.getServer().runCommand("tp @p 0 " + y + " 0 180 0");
		context.waitTicks(20);
		sp.getServer().runCommand("execute as @p at @p run purgatory buildentrance");
		context.waitTicks(40);
		for (int k = 0; k < 4; k++) {
			double a = k * Math.PI / 2;
			double x = Math.sin(a) * -112, z = Math.cos(a) * 112;
			float yaw = (float) Math.toDegrees(Math.atan2(x, -z));
			sp.getServer().runCommand(String.format(java.util.Locale.ROOT, "tp @p %.1f %d %.1f %.0f 10", x, y + 55, z, yaw));
			context.waitTicks(40);
			waitChunks(context, sp);
			context.waitTicks(20);
			context.takeScreenshot("pg_entry_" + k);
		}
	}

	private static void tour(ClientGameTestContext context, TestSingleplayerContext sp, Sector s) {
		sp.getServer().runCommand("gamemode survival @p");
		sp.getServer().runCommand("execute as @p run purgatory goto " + s.id);
		context.waitTicks(100);
		waitChunks(context, sp);
		context.waitTicks(40);
		context.takeScreenshot("pg_" + s.ordinal() + s.id + "_1arrive");
		// a slow look to the side, to see the land
		context.runOnClient(mc -> { mc.player.setYaw(mc.player.getYaw() + 120); mc.player.setPitch(s == Sector.SKY ? -55 : 10); });
		if (s == Sector.HOLLOW) context.runOnClient(mc -> dev.defynex.purgatory.client.Echo.ping(mc.player.getEntityPos(), 1.6f));
		context.waitTicks(s == Sector.HOLLOW ? 8 : 30);
		waitChunks(context, sp);
		context.waitTicks(20);
		context.takeScreenshot("pg_" + s.ordinal() + s.id + "_2around");
		// the nearest exit, seen from a few blocks away
		double[] v = sp.getServer().computeOnServer(server -> {
			ServerWorld w = server.getWorld(s.key);
			long seed = Run.seed(w);
			double[] e = Exits.nearest(seed, Exits.ARRIVE_X, Exits.ARRIVE_Z);
			int ex = (int) Math.floor(e[0]), ez = (int) Math.floor(e[1]);
			double back = 14, y;
			double pitch = 25;
			switch (s) {
				case LAKE -> { y = dev.defynex.purgatory.gen.terrain.LakeTerrain.WATER + 6; back = 6; pitch = 50; }
				case MOUNTAIN -> { y = MountainTerrain.rope(seed, e)[2] + 9; pitch = 40; }
				case FOREST -> y = ForestTerrain.ground(seed, ex, ez) + 8;
				case HOLLOW -> { y = HollowTerrain.FLOOR + 7; back = 7; pitch = 45; }
				case CAVES -> { y = dev.defynex.purgatory.gen.terrain.CaveTerrain.poi(seed, e[0], e[1])[2] + 5; back = 6; pitch = -20; }
				case ASH -> { y = AshTerrain.ground(seed, ex, ez) + 4; back = 9; pitch = 10; }
				case SKY -> y = SkyTerrain.CLOUD + 7;
				default -> y = LavaTerrain.TOP + 7;
			}
			if (s == Sector.LAVA) {
				double[] d = dev.defynex.purgatory.gen.Builds.templeDoor(w);
				if (d != null) return new double[]{d[0], d[1], d[2], d[4], d[3]};
			}
			return new double[]{e[0], y, e[1] + back, pitch, 180};
		});
		sp.getServer().runCommand("gamemode spectator @p");
		// the dark sectors' exits are shot with night vision, so the photo shows what to look for
		if (s == Sector.LAKE || s == Sector.HOLLOW || s == Sector.CAVES) sp.getServer().runCommand("effect give @p night_vision 600 0 true");
		sp.getServer().runCommand(String.format(java.util.Locale.ROOT, "execute in %s run tp @p %.1f %.1f %.1f %.0f %.0f",
				s.key.getValue(), v[0], v[1], v[2], v[4], v[3]));
		context.waitTicks(40);
		waitChunks(context, sp);
		context.waitTicks(30);
		context.takeScreenshot("pg_" + s.ordinal() + s.id + "_3exit");
		// the wide view from above
		sp.getServer().runCommand(String.format(java.util.Locale.ROOT, "execute in %s run tp @p %.1f %.1f %.1f 135 35",
				s.key.getValue(), v[0] - 30, Math.min(250, v[1] + 30), v[2] + 30));
		context.waitTicks(40);
		waitChunks(context, sp);
		context.waitTicks(20);
		context.takeScreenshot("pg_" + s.ordinal() + s.id + "_4wide");
		// something worth a close look
		double[] show = sp.getServer().computeOnServer(server -> s.terrain().showcase(Run.seed(server.getWorld(s.key))));
		if (show != null) {
			sp.getServer().runCommand(String.format(java.util.Locale.ROOT, "execute in %s run tp @p %.1f %.1f %.1f %.0f %.0f",
					s.key.getValue(), show[0], show[1], show[2], show[3], show[4]));
			context.waitTicks(40);
			waitChunks(context, sp);
			context.waitTicks(25);
			if (s == Sector.HOLLOW) context.runOnClient(mc -> dev.defynex.purgatory.client.Echo.ping(mc.player.getEntityPos(), 1.6f));
			context.takeScreenshot("pg_" + s.ordinal() + s.id + "_6show");
		}
		// the landmark, as you see it when you arrive
		double[] lm = sp.getServer().computeOnServer(server -> dev.defynex.purgatory.gen.Builds.landmarkCamera(server.getWorld(s.key)));
		if (lm != null) {
			sp.getServer().runCommand(String.format(java.util.Locale.ROOT, "execute in %s run tp @p %.1f %.1f %.1f %.0f %.0f",
					s.key.getValue(), lm[0], lm[1], lm[2], lm[3], lm[4]));
			context.waitTicks(40);
			waitChunks(context, sp);
			context.waitTicks(30);
			context.takeScreenshot("pg_" + s.ordinal() + s.id + "_0landmark");
		}
		// the hand-made builds nearest the arrival
		var cams = sp.getServer().computeOnServer(server -> dev.defynex.purgatory.gen.Builds.cameras(server.getWorld(s.key), 5));
		// the dark sectors get night vision for these shots only, so the builds can be judged
		if (s == Sector.LAKE || s == Sector.HOLLOW || s == Sector.CAVES) sp.getServer().runCommand("effect give @p night_vision 600 0 true");
		for (int i = 0; i < cams.size(); i++) {
			double[] cam = cams.get(i);
			sp.getServer().runCommand(String.format(java.util.Locale.ROOT, "execute in %s run tp @p %.1f %.1f %.1f %.0f %.0f",
					s.key.getValue(), cam[0], cam[1], cam[2], cam[3], cam[4]));
			context.waitTicks(40);
			waitChunks(context, sp);
			context.waitTicks(30);
			context.takeScreenshot("pg_" + s.ordinal() + s.id + "_7build" + (char) ('a' + i));
		}
		sp.getServer().runCommand("effect clear @p night_vision");
		// the Author's note
		int[] n = sp.getServer().computeOnServer(server -> dev.defynex.purgatory.Notes.pos(s, Run.seed(server.getWorld(s.key))));
		double ny = sp.getServer().computeOnServer(server -> {
			var w = server.getWorld(s.key);
			for (int y = 255; y > 0; y--) if (w.getBlockState(new net.minecraft.util.math.BlockPos(n[0], y, n[1])).isOf(net.minecraft.block.Blocks.LECTERN)) return (double) y;
			return 100.0;
		});
		sp.getServer().runCommand(String.format(java.util.Locale.ROOT, "execute in %s run tp @p %.1f %.1f %.1f 180 30",
				s.key.getValue(), n[0] + 0.5, ny + 2.5, n[1] + 4.5));
		context.waitTicks(40);
		waitChunks(context, sp);
		context.waitTicks(20);
		if (s == Sector.HOLLOW) context.runOnClient(mc -> dev.defynex.purgatory.client.Echo.ping(new net.minecraft.util.math.Vec3d(n[0] + 0.5, ny - 1, n[1] + 3.5), 1.4f));
		context.waitTicks(s == Sector.HOLLOW ? 8 : 1);
		context.takeScreenshot("pg_" + s.ordinal() + s.id + "_5note");
		sp.getServer().runCommand("execute as @p run purgatory exit");
		context.waitTicks(40);
	}

	private static void waitChunks(ClientGameTestContext context, TestSingleplayerContext sp) {
		try { sp.getClientWorld().waitForChunksRender(); } catch (Throwable t) { context.waitTicks(60); }
	}
}
