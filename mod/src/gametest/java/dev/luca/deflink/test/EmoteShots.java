package dev.luca.deflink.test;

import dev.luca.deflink.config.Config;
import dev.luca.deflink.cosmetics.Catalog;
import dev.luca.deflink.cosmetics.Cosmetics;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.option.Perspective;

import java.util.ArrayList;
import java.util.List;

/** Not a test: every emote in 7 moments, to look at. Runs when DEFLINK_EMOTES is set ("all" or a list). */
public class EmoteShots implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		String want = System.getenv("DEFLINK_EMOTES");
		if (want == null) return;
		TestSpeed.set(context);
		try (TestSingleplayerContext sp = context.worldBuilder().create()) {
			sp.getServer().runCommand("time set 6000");
			sp.getServer().runCommand("fill -16 200 -16 16 200 16 smooth_quartz");
			sp.getServer().runCommand("tp @p 0.5 201 0.5 0 8");
			context.waitTicks(40);
			context.runOnClient(mc -> { mc.options.hudHidden = true; Config.get().liteOffered = true; Config.get().cosmetics.clear(); Cosmetics.changed(); mc.options.setPerspective(Perspective.THIRD_PERSON_FRONT); });
			List<Catalog.Emote> l = new ArrayList<>(List.of(Catalog.EMOTES));
			l.addAll(List.of(Catalog.DUO));
			for (Catalog.Emote e : l) {
				if (!want.equals("all") && !List.of(want.split(",")).contains(e.id())) continue;
				int len = Cosmetics.emoteLength(e.id());
				for (int k = 0; k < 7; k++) {
					int at = (int) (len * (k + 0.5) / 7);
					context.runOnClient(mc -> {
						mc.player.setYaw(0); mc.player.setHeadYaw(0); mc.player.setBodyYaw(-38); mc.player.lastBodyYaw = -38;
						Cosmetics.testEmote(e.id(), at);
					});
					context.takeScreenshot(TestScreenshotOptions.of("em_" + e.id() + "_" + k).withSize(480, 400).disableCounterPrefix());
				}
			}
			context.runOnClient(mc -> { Cosmetics.playEmote(""); mc.options.setPerspective(Perspective.FIRST_PERSON); mc.options.hudHidden = false; });
		}
	}
}
