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
			shoot(context, sp, "totem", new int[]{8, 22, 30});
			shoot(context, sp, "tornado", new int[]{12, 32});
			shoot(context, sp, "ender", new int[]{10, 22});
			shoot(context, sp, "meteor", new int[]{7, 13, 45});
			shoot(context, sp, "frost", new int[]{10, 29});
			shoot(context, sp, "lightning", new int[]{3});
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
