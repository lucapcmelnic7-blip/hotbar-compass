package dev.luca.deflink.test;

import dev.luca.deflink.config.Config;
import dev.luca.deflink.cosmetics.Catalog;
import dev.luca.deflink.cosmetics.Cosmetics;
import dev.luca.deflink.cosmetics.KillEffects;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.option.Perspective;
import net.minecraft.util.math.Vec3d;

/** Photographs the cosmetics on the test player, from behind and from the front, plus body effects and the rainbow kill. */
public class CosmeticsTest implements FabricClientGameTest {
	private static final String[][] OUTFITS = {
			{"crown", "sunglasses", "angel", "", "", "sparkle"},
			{"wizard_hat", "", "phoenix", "", "", "fire"},
			{"top_hat", "monocle", "", "", "royal", ""},
			{"viking_helmet", "", "demon", "", "", ""},
			{"witch_hat", "", "", "", "night", ""},
			{"santa_hat", "", "", "backpack", "", "", "fox_tail"},
			{"cowboy_hat", "mask", "", "guitar", "", ""},
			{"astronaut", "", "crystal", "jetpack", "", ""},
			{"frog_hat", "", "butterfly", "", "", ""},
			{"pirate_hat", "", "", "sword", "galaxy", ""},
			{"headphones", "3d_glasses", "ender", "", "", ""},
			{"beanie", "", "", "quiver", "", "", "cat_tail"},
			{"party_hat", "clown_nose", "fairy", "", "", ""},
			{"chef_hat", "", "mech", "", "", ""},
			{"bunny_ears", "", "shadow", "", "", ""},
			{"propeller_cap", "", "dragon", "", "", ""},
			{"fedora", "", "", "", "lava", ""},
			{"grad_cap", "", "", "", "storm", ""},
			{"mushroom_cap", "", "", "", "frost", ""},
			{"cat_ears", "", "", "", "digital", ""},
			{"devil_horns", "", "", "", "ember", ""},
			{"flower_crown", "", "", "", "aurora", ""},
			{"", "", "", "", "ocean", ""},
			{"", "", "", "", "sakura", ""},
			{"", "", "", "", "copper", ""},
	};

	@Override
	public void runTest(ClientGameTestContext context) {
		if (System.getenv("DEFLINK_ONLY") != null) return;
		TestSpeed.set(context);
		try (TestSingleplayerContext sp = context.worldBuilder().create()) {
			sp.getServer().runCommand("gamerule doDaylightCycle false");
			sp.getServer().runCommand("time set 6000");
			sp.getServer().runCommand("weather clear");
			sp.getServer().runCommand("fill -16 200 -16 16 200 40 grass_block");
			sp.getServer().runCommand("fill -16 201 -16 16 230 40 air");
			sp.getServer().runCommand("gamemode creative @p");
			sp.getServer().runCommand("tp @p 0.5 201 0.5 0 0");
			context.waitTicks(40);
			sp.getClientWorld().waitForChunksRender();
			context.runOnClient(mc -> mc.options.hudHidden = true);
			int n = 0;
			for (String[] o : OUTFITS) {
				n++;
				final String[] out = o;
				context.runOnClient(mc -> {
					Config c = Config.get();
					c.cosmetics.clear();
					put(c, Catalog.Slot.HEAD, out[0]);
					put(c, Catalog.Slot.FACE, out[1]);
					put(c, Catalog.Slot.WINGS, out[2]);
					put(c, Catalog.Slot.BACK, out[3]);
					put(c, Catalog.Slot.CAPE, out[4]);
					put(c, Catalog.Slot.TRAIL, out[5]);
					if (out.length > 6) put(c, Catalog.Slot.TAIL, out[6]);
					Cosmetics.changed();
					mc.options.setPerspective(Perspective.THIRD_PERSON_BACK);
				});
				sp.getServer().runCommand("tp @p 0.5 201 0.5 0 10");
				context.waitTicks(12);
				context.takeScreenshot("cos_" + String.format("%02d", n) + "_back");
				context.runOnClient(mc -> mc.options.setPerspective(Perspective.THIRD_PERSON_FRONT));
				context.waitTicks(4);
				context.takeScreenshot("cos_" + String.format("%02d", n) + "_front");
			}
			// recoloured: blue crown with green gems, purple angel wings
			context.runOnClient(mc -> {
				Config c = Config.get();
				c.cosmetics.clear();
				put(c, Catalog.Slot.HEAD, "crown");
				put(c, Catalog.Slot.WINGS, "angel");
				c.cosmeticColors.put("HEAD", new int[]{0x44AAFF, 0x30E060});
				c.cosmeticColors.put("WINGS", new int[]{0xB070FF, -1});
				Cosmetics.changed();
				mc.options.setPerspective(Perspective.THIRD_PERSON_BACK);
			});
			context.waitTicks(8);
			context.takeScreenshot("cos_colours_back");
			context.runOnClient(mc -> { mc.options.setPerspective(Perspective.THIRD_PERSON_FRONT); Config.get().cosmeticColors.clear(); });
			context.waitTicks(4);
			context.takeScreenshot("cos_colours_front");
			// a duo emote (just me here)
			context.runOnClient(mc -> { Config.get().cosmetics.clear(); Cosmetics.changed(); Cosmetics.playEmote("duo_highfive"); });
			context.waitTicks(10);
			context.takeScreenshot("cos_duo_highfive");
			context.runOnClient(mc -> Cosmetics.playEmote(""));
			// flying: wings spread
			context.runOnClient(mc -> {
				Config c = Config.get();
				c.cosmetics.clear();
				put(c, Catalog.Slot.WINGS, "angel");
				put(c, Catalog.Slot.HALO, "halo");
				Cosmetics.changed();
				mc.player.getAbilities().flying = true;
				mc.options.setPerspective(Perspective.THIRD_PERSON_BACK);
			});
			sp.getServer().runCommand("tp @p 0.5 203 0.5 0 10");
			context.waitTicks(10);
			context.takeScreenshot("cos_fly_angel");
			// walking: trails, footprints, afterimages, soul shadow
			for (String[] w : new String[][]{{"footprints", "rainbow"}, {"ghosts", ""}, {"soul_shadow", "clouds"}, {"outline", "metal"}}) {
				context.runOnClient(mc -> {
					mc.player.getAbilities().flying = false;
					Config c = Config.get();
					c.cosmetics.clear();
					put(c, Catalog.Slot.BODY, w[0]);
					put(c, Catalog.Slot.TRAIL, w[1]);
					put(c, Catalog.Slot.CAPE, "copper");
					Cosmetics.changed();
					mc.options.setPerspective(Perspective.THIRD_PERSON_BACK);
				});
				for (int i = 0; i < 40; i++) {
					double z = 0.5 + i * 0.22;
					sp.getServer().runCommand("tp @p 0.5 201 " + z + " 0 25");
					final int k = i;
					context.runOnClient(mc -> {
						mc.player.setVelocity(0, 0, 0.22);
						mc.player.setSprinting(true);
						if (w[0].equals("ghosts") && k % 2 == 0) dev.luca.deflink.cosmetics.BodyFx.testGhost(mc.player);
					});
					context.waitTicks(1);
				}
				context.takeScreenshot("cos_body_" + w[0]);
			}
			// the pause menu with the Deflink card
			context.runOnClient(mc -> { mc.options.hudHidden = false; mc.setScreen(new net.minecraft.client.gui.screen.GameMenuScreen(true)); });
			context.waitTicks(15);
			context.takeScreenshot("cos_pause_menu");
			context.runOnClient(mc -> { mc.setScreen(null); mc.options.hudHidden = true; });
			context.waitTicks(5);
			// rainbow kill
			context.runOnClient(mc -> {
				Config.get().cosmetics.clear();
				Cosmetics.changed();
				mc.options.setPerspective(Perspective.FIRST_PERSON);
			});
			sp.getServer().runCommand("tp @p 0.5 201 -1.5 0 15");
			context.waitTicks(10);
			context.runOnClient(mc -> KillEffects.play("rainbow", new Vec3d(0.5, 201, 6.5)));
			int[] at = {6, 14, 22, 40};
			int done = 0;
			for (int i = 0; i < at.length; i++) {
				context.waitTicks(at[i] - done);
				done = at[i];
				context.takeScreenshot("cos_killfx_rainbow_" + (i + 1));
			}
			// performance: 12 s with everything on, then print where Deflink spent its time
			context.waitTicks(240);
			context.runOnClient(mc -> {
				dev.luca.deflink.DeflinkClient.LOGGER.info("PERF particles={} fps={}", dev.luca.deflink.cosmetics.SoftFx.count(), mc.getCurrentFps());
				for (String l : dev.luca.deflink.util.Safe.report()) dev.luca.deflink.DeflinkClient.LOGGER.info("PERF {}", l);
			});
		}
	}

	private static void put(Config c, Catalog.Slot s, String id) {
		if (!id.isEmpty()) c.cosmetics.put(s.name(), id);
	}
}
