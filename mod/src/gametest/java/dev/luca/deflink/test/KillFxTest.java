package dev.luca.deflink.test;

import dev.luca.deflink.cosmetics.KillEffects;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.util.math.Vec3d;

/** Photographs each kill effect in a real world: a zombie dies in front of the camera and the effect plays. */
public class KillFxTest implements FabricClientGameTest {
	private static final Vec3d SPOT = new Vec3d(0.5, 201, 6.5);

	@Override
	public void runTest(ClientGameTestContext context) {
		if (System.getenv("DEFLINK_ONLY") != null) return;
		TestSpeed.set(context);
		try (TestSingleplayerContext sp = context.worldBuilder().create()) {
			sp.getServer().runCommand("gamerule doDaylightCycle false");
			sp.getServer().runCommand("time set 6000");
			sp.getServer().runCommand("weather clear");
			sp.getServer().runCommand("fill -12 200 -6 12 200 18 grass_block");
			sp.getServer().runCommand("fill -12 201 -6 12 230 18 air");
			sp.getServer().runCommand("tp @p 0.5 201 -1.5 0 20");
			sp.getServer().runCommand("gamemode creative @p");
			context.waitTicks(40);
			sp.getClientWorld().waitForChunksRender();
			shoot(context, sp, "totem", new int[]{2, 6, 14, 24});
			shoot(context, sp, "tornado", new int[]{6, 22, 40});
			shoot(context, sp, "ender", new int[]{4, 14, 26});
			shoot(context, sp, "meteor", new int[]{5, 10, 22, 45});
			shoot(context, sp, "frost", new int[]{4, 14, 25});
			shoot(context, sp, "lightning", new int[]{1, 5});
			shoot(context, sp, "explosion", new int[]{2, 10});
			// the kill streak banner: three kills in a row
			context.runOnClient(mc -> {
				dev.luca.deflink.config.Config.get().killStreaks = true;
				for (int i = 0; i < 3; i++) dev.luca.deflink.team.Streaks.onKill(SPOT);
			});
			context.waitTicks(2);
			context.takeScreenshot("killfx_streak_1");
			context.waitTicks(10);
			context.takeScreenshot("killfx_streak_2");
		}
	}

	private static void shoot(ClientGameTestContext context, TestSingleplayerContext sp, String fx, int[] at) {
		sp.getServer().runCommand("kill @e[type=!player]");
		context.waitTicks(30);
		sp.getServer().runCommand("summon zombie 0.5 201 6.5 {NoAI:1b,Rotation:[180f,0f]}");
		context.waitTicks(10);
		sp.getServer().runCommand("kill @e[type=zombie]");
		context.waitTicks(2);
		context.runOnClient(mc -> KillEffects.play(fx, SPOT));
		int done = 0;
		for (int i = 0; i < at.length; i++) {
			context.waitTicks(at[i] - done);
			done = at[i];
			context.takeScreenshot("killfx_" + fx + "_" + (i + 1));
		}
		context.waitTicks(80);
	}
}
