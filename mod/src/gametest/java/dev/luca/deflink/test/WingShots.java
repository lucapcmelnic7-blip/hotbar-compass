package dev.luca.deflink.test;

import dev.luca.deflink.config.Config;
import dev.luca.deflink.cosmetics.Catalog;
import dev.luca.deflink.cosmetics.Cosmetics;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.option.Perspective;

/** Pictures only (DEFLINK_PETS=wings): every pair of wings from behind and from the front, facing south and east. */
public class WingShots implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!"wings".equals(System.getenv("DEFLINK_PETS"))) return;
		TestSpeed.set(context);
		try (TestSingleplayerContext sp = context.worldBuilder().create()) {
			sp.getServer().runCommand("time set 6000");
			sp.getServer().runCommand("fill -16 200 -16 16 200 40 grass_block");
			sp.getServer().runCommand("tp @p 0.5 201 0.5 0 0");
			context.waitTicks(40);
			sp.getClientWorld().waitForChunksRender();
			context.runOnClient(mc -> mc.options.hudHidden = true);
			for (Catalog.Entry e : Catalog.ALL) {
				if (e.slot() != Catalog.Slot.WINGS) continue;
				context.runOnClient(mc -> { Config.get().cosmetics.clear(); Config.get().cosmeticColors.clear(); Config.get().cosmetics.put("WINGS", e.id()); Cosmetics.changed(); });
				for (int yaw = 0; yaw <= 90; yaw += 90) {
					sp.getServer().runCommand("tp @p 0.5 201 0.5 " + yaw + " 10");
					context.runOnClient(mc -> mc.options.setPerspective(Perspective.THIRD_PERSON_BACK));
					context.waitTicks(12);
					context.takeScreenshot("wing_" + e.id() + "_" + yaw + "_back");
					context.runOnClient(mc -> mc.options.setPerspective(Perspective.THIRD_PERSON_FRONT));
					context.waitTicks(3);
					context.takeScreenshot("wing_" + e.id() + "_" + yaw + "_front");
				}
			}
		}
	}
}
