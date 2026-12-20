package dev.nullbook.test;

import dev.nullbook.client.NullScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** Photographs the Null menu, the book in hand, and a wormhole. */
public class BookTour implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext sp = context.worldBuilder().create()) {
			sp.getServer().runCommand("gamerule doDaylightCycle false");
			sp.getServer().runCommand("time set 18000");
			sp.getServer().runCommand("xp add @p 100 levels");
			sp.getServer().runCommand("execute as @p run nullbook");
			context.waitTicks(40);
			try { sp.getClientWorld().waitForChunksRender(); } catch (Throwable t) { context.waitTicks(60); }
			context.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(0));
			context.waitTicks(40);
			context.runOnClient(mc -> mc.options.setPerspective(net.minecraft.client.option.Perspective.THIRD_PERSON_FRONT));
			context.waitTicks(20);
			context.takeScreenshot("nb_0_held");
			context.runOnClient(mc -> mc.options.setPerspective(net.minecraft.client.option.Perspective.FIRST_PERSON));
			context.runOnClient(mc -> mc.setScreen(new NullScreen()));
			context.waitTicks(30);
			context.takeScreenshot("nb_1_menu");
			context.runOnClient(mc -> mc.setScreen(null));
			context.runOnClient(mc -> mc.setScreen(new NullScreen()));
			context.waitTicks(5);
			context.takeScreenshot("nb_2_opening");
			context.runOnClient(mc -> { var s = (NullScreen) mc.currentScreen; s.keyPressed(new net.minecraft.client.input.KeyInput(org.lwjgl.glfw.GLFW.GLFW_KEY_TAB, 0, 0)); });
			context.waitTicks(20);
			context.takeScreenshot("nb_3_place");
			context.runOnClient(mc -> mc.setScreen(null));
			// a wormhole to a spot nearby, then look at it
			sp.getServer().runCommand("execute as @p at @p run tp @p ~ ~ ~ 0 0");
			context.waitTicks(10);
			sp.getServer().runCommand("execute as @p at @p run nullwormhole coords 40 100 40");
			context.waitTicks(80);
			context.takeScreenshot("nb_4_wormhole");
			context.waitTicks(30);
			context.takeScreenshot("nb_5_wormhole");
		}
	}
}
