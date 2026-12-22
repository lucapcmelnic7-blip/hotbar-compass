package dev.luca.deflink.test;

import dev.luca.deflink.config.Config;
import dev.luca.deflink.cosmetics.Catalog;
import dev.luca.deflink.cosmetics.Cosmetics;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.option.Perspective;

/** Pictures only (DEFLINK_PETS=1): every pet next to the player, standing still and running. */
public class PetShots implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		String which = System.getenv("DEFLINK_PETS");
		if (which == null || which.isEmpty()) return;
		TestSpeed.set(context);
		try (TestSingleplayerContext sp = context.worldBuilder().create()) {
			sp.getServer().runCommand("time set 6000");
			sp.getServer().runCommand("fill -16 200 -16 16 200 40 grass_block");
			sp.getServer().runCommand("gamemode creative @p");
			sp.getServer().runCommand("tp @p 0.5 201 0.5 0 0");
			context.waitTicks(40);
			sp.getClientWorld().waitForChunksRender();
			context.runOnClient(mc -> { mc.options.hudHidden = true; mc.options.setPerspective(Perspective.THIRD_PERSON_FRONT); });
			for (Catalog.Entry e : Catalog.ALL) {
				if (e.slot() != Catalog.Slot.PET || !(which.equals("1") || ("," + which + ",").contains("," + e.id() + ","))) continue;
				context.runOnClient(mc -> { Config.get().cosmetics.clear(); Config.get().cosmetics.put("PET", e.id()); Cosmetics.changed(); });
				sp.getServer().runCommand("tp @p 0.5 201 0.5 0 10");
				context.waitTicks(95);
				context.takeScreenshot("pet_" + e.id() + "_front");
				context.getInput().holdKey(o -> o.forwardKey);
				context.waitTicks(16);
				context.takeScreenshot("pet_" + e.id() + "_walk");
				context.getInput().releaseKey(o -> o.forwardKey);
			}
			// the menu: the figure with a pet, and trying things on (the figure lives in a world, so these are taken here)
			context.runOnClient(mc -> {
				Config c = Config.get();
				c.cosmetics.clear(); c.cosmetics.put("PET", "axolotl"); c.cosmetics.put("HEAD", "crown"); c.petName = "Bubbles"; Cosmetics.changed();
				dev.luca.deflink.ui.DeflinkScreen.previewWardrobe(Catalog.Slot.PET);
				mc.setScreen(dev.luca.deflink.ui.DeflinkScreen.open(true, dev.luca.deflink.ui.DeflinkScreen.Tab.WARDROBE));
			});
			context.waitTicks(20);
			context.takeScreenshot("doll_pet");
			context.getInput().setCursorPos(560, 200);
			context.waitTicks(20);
			context.takeScreenshot("doll_tryon");
			context.setScreen(() -> dev.luca.deflink.ui.DeflinkScreen.open(true, dev.luca.deflink.ui.DeflinkScreen.Tab.EMOTES));
			context.waitTicks(10);
			context.takeScreenshot("doll_emote");
			context.setScreen(() -> new dev.luca.deflink.ui.EmoteWheelScreen());
			context.waitTicks(1);
			context.takeScreenshot("doll_wheel");
			context.setScreen(() -> null);
		}
	}
}
