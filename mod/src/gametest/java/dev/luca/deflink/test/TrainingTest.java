package dev.luca.deflink.test;

import dev.luca.deflink.config.Config;
import dev.luca.deflink.pvp.Fights;
import dev.luca.deflink.pvp.train.Style;
import dev.luca.deflink.pvp.train.Tech;
import dev.luca.deflink.pvp.train.Training;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.option.Perspective;

/** Opens the real training world, lets the bot beat me in every style, and bots of different strength fight each other. */
public class TrainingTest implements FabricClientGameTest {
	private static void say(String what, boolean ok) {
		dev.luca.deflink.DeflinkClient.LOGGER.info("TRAINING {} {}", ok ? "passed" : "FAILED", what);
		if (!ok) throw new AssertionError(what);
	}

	@Override
	public void runTest(ClientGameTestContext c) {
		if (System.getenv("DEFLINK_ONLY") != null && !"training".equals(System.getenv("DEFLINK_ONLY"))) return;
		TestSpeed.set(c);
		String duels = System.getenv("DEFLINK_DUELS");
		if (System.getenv("DEFLINK_MAPS") != null) c.runOnClient(mc -> { mc.options.getViewDistance().setValue(12); mc.options.getSimulationDistance().setValue(12); });
		c.runOnClient(mc -> { Config g = Config.get(); g.trainStyle = 0; g.trainLevel = 5; g.trainGear = 0; g.trainAuto = false; Training.open(null); });
		for (int i = 0; i < 2400 && !c.computeOnClient(mc -> mc.player != null && Training.inside() && Training.round > 0); i++) c.waitTicks(1);
		c.waitTicks(20);
		c.runOnClient(mc -> { mc.setScreen(null); say("the training world opens", Training.round == 1); });
		if (duels != null) {
			// "SWORD:0-1,1-2;AXE:3-4@BREACH_SWAP" and so on; the number after * is how many rounds
			for (String part : duels.split(";")) {
				String[] q = part.split(":");
				Style s = Style.valueOf(q[0]);
				for (String v : q[1].split(",")) {
					String[] n = v.split("\\*"), t = n[0].split("@"), l = t[0].split("-");
					Tech only = t.length > 1 ? Tech.named(t[1]) : null;
					c.runOnClient(mc -> Training.botFight(s, Float.parseFloat(l[0]), Float.parseFloat(l[1]), n.length > 1 ? Integer.parseInt(n[1]) : 20, only));
					for (int i = 0; i < 6000 && c.computeOnClient(mc -> Training.botFightOn()); i++) c.waitTicks(1);
					dev.luca.deflink.DeflinkClient.LOGGER.info("DUEL {} {}: {}", s, v, c.computeOnClient(mc -> Training.botFightScore()));
				}
			}
			c.runOnClient(mc -> { Training.stop(); mc.disconnect(net.minecraft.client.world.ClientWorld.QUITTING_MULTIPLAYER_TEXT); });
			c.waitTicks(20);
			c.runOnClient(mc -> mc.setScreen(new net.minecraft.client.gui.screen.TitleScreen()));
			c.waitTicks(5);
			return;
		}
		String maps = System.getenv("DEFLINK_MAPS");
		if (maps != null) {
			c.runOnClient(mc -> { mc.options.getViewDistance().setValue(12); mc.options.hudHidden = true; Config.get().liteOffered = true; });
			for (String m : maps.split(";")) {
				String[] q = m.split(":");
				Style s = Style.valueOf(q[0]);
				c.runOnClient(mc -> { Config.get().trainStyle = s.ordinal(); Training.again(); });
				c.waitTicks(10);
				for (int i = 0; i < 3000 && !(c.computeOnClient(mc -> Training.fighting())); i++) c.waitTicks(1);
				int n = 0;
				for (String v : q[1].split("/")) {
					float[] f = new float[5]; int k = 0;
					for (String t : v.split(",")) f[k++] = Float.parseFloat(t);
					c.runOnClient(mc -> Training.camera(f[0], f[1], f[2], f[3], f[4]));
					c.waitTicks(q[1].startsWith(v) ? 160 : 60);
					for (int i = 0; i < 200 && !c.computeOnClient(mc -> mc.worldRenderer.isTerrainRenderComplete()); i++) c.waitTicks(1);
					c.takeScreenshot("map_" + s + n++);
				}
			}
			c.runOnClient(mc -> { Training.stop(); mc.disconnect(net.minecraft.client.world.ClientWorld.QUITTING_MULTIPLAYER_TEXT); });
			c.waitTicks(20);
			c.runOnClient(mc -> mc.setScreen(new net.minecraft.client.gui.screen.TitleScreen()));
			c.waitTicks(5);
			return;
		}
		for (Style s : Style.values()) {
			c.runOnClient(mc -> { Config.get().trainStyle = s.ordinal(); Training.again(); mc.options.setPerspective(Perspective.THIRD_PERSON_BACK); });
			for (int i = 0; i < 3000 && !(c.computeOnClient(mc -> Training.fighting())); i++) c.waitTicks(1);
			for (int i = 0; i < 3000 && c.computeOnClient(mc -> Training.lost) == 0; i++) {
				c.waitTicks(1);
				if (i == 30 || i == 90) c.takeScreenshot("train_" + s.name().toLowerCase() + i);
			}
			c.waitTicks(40);
			c.takeScreenshot("train_result_" + s);
			c.runOnClient(mc -> {
				String f = Fights.LIST.isEmpty() ? "-" : String.valueOf(Fights.get(Fights.lastId));
				dev.luca.deflink.DeflinkClient.LOGGER.info("TRAINING {} : {} {}", s, f, Fights.LIST.isEmpty() ? "" : Fights.get(Fights.lastId).causes(-1, 0).stream().map(e -> e.getKey() + "=" + e.getValue()[0]).toList());
				say(s + ": the bot beats someone who stands still", Training.lost == 1);
			});
			c.runOnClient(mc -> { var f = Fights.get(Fights.lastId); dev.luca.deflink.DeflinkClient.LOGGER.info("TRAINING {} file {} bytes, {} changes, {} things", s, f.save().length, f.scene.changes.size(), f.things.size()); var r = new dev.luca.deflink.ui.ReplayScreen(null, f, 0); r.test("AROUND", -1, f.len * 0.8f); mc.setScreen(r); });
			c.waitTicks(20);
			c.takeScreenshot("train_replay_" + s);
			if (System.getenv("DEFLINK_STRIP") != null && s != Style.CRYSTALS) {
				// what happens around one hit, 50 ms apart
				for (int k = 0; k < 10; k++) {
					int kk = k;
					c.runOnClient(mc -> { var f = Fights.get(Fights.lastId); int t = f.ev.stream().filter(e -> e.k == 'h' && e.t > f.len / 3).findFirst().map(e -> e.t).orElse(1000); var r = new dev.luca.deflink.ui.ReplayScreen(null, f, 0); r.test("AROUND", -1, t - 250 + kk * 55); r.close(6); mc.setScreen(r); });
					c.waitTicks(4);
					c.takeScreenshot("strip_" + s + k);
				}
			}
			c.runOnClient(mc -> mc.setScreen(null));
		}
		c.runOnClient(mc -> mc.options.setPerspective(Perspective.FIRST_PERSON));
		// slowed down, with a pretended ping, and only moving
		c.runOnClient(mc -> { Config g = Config.get(); g.trainStyle = 0; g.trainDummy = true; g.trainPing = 100; g.trainSpeed = 50; Training.again(); });
		for (int i = 0; i < 3000 && !(c.computeOnClient(mc -> Training.fighting())); i++) c.waitTicks(1);
		c.waitTicks(120);
		c.runOnClient(mc -> {
			say("half speed", Math.abs(mc.getServer().getTickManager().getTickRate() - 10) < 0.1);
			say("the dummy doesn't hurt anybody", mc.player.getHealth() == 20 && Training.lost == 0);
			Config g = Config.get(); g.trainDummy = false; g.trainPing = 0; g.trainSpeed = 100;
			Training.finishIt();
		});
		c.waitTicks(60);
		c.takeScreenshot("train_won");
		c.runOnClient(mc -> {
			var f = Fights.get(Fights.lastId);
			dev.luca.deflink.DeflinkClient.LOGGER.info("TRAINING won: {} {}", f, mc.currentScreen);
			say("a round won, with its result", Training.won == 1 && mc.currentScreen instanceof dev.luca.deflink.ui.RoundScreen && f.result == dev.luca.deflink.pvp.Fight.WON && f.len > 4000);
			say("normal speed again", Math.abs(mc.getServer().getTickManager().getTickRate() - 20) < 0.1);
			Training.nextRound();
			mc.setScreen(null);
		});
		for (int i = 0; i < 400 && !(c.computeOnClient(mc -> Training.fighting())); i++) c.waitTicks(1);
		c.runOnClient(mc -> say("the next round starts", Training.fighting() && Training.round == 2));
		c.runOnClient(mc -> dev.luca.deflink.ui.FightsView.test(4, "", "", 0, 0));
		c.waitTicks(10);
		c.takeScreenshot("train_page0");
		c.runOnClient(mc -> { Config.get().trainTech = "PEARL_CATCH"; Config.get().trainStyle = 2; Config.get().trainBot = 7; Config.get().trainPlay = 4; dev.luca.deflink.ui.FightsView.test(4, "", "", 0, 120); });
		c.waitTicks(10);
		c.takeScreenshot("train_page1");
		c.runOnClient(mc -> { Config.get().trainTech = ""; Config.get().trainBot = 0; Config.get().trainPlay = 0; mc.setScreen(null); });
		// leaving a world for the training room, which exists already
		c.runOnClient(mc -> { Training.comeBack = true; Training.open(null); Training.comeBack = false; });
		for (int i = 0; i < 1200 && !c.computeOnClient(mc -> mc.player != null && Training.inside() && Training.round > 0); i++) c.waitTicks(1);
		c.runOnClient(mc -> say("back in from another world", mc.player != null && Training.round == 1));
		c.runOnClient(mc -> { Training.stop(); mc.disconnect(net.minecraft.client.world.ClientWorld.QUITTING_MULTIPLAYER_TEXT); });
		c.waitTicks(20);
		c.runOnClient(mc -> { dev.luca.deflink.DeflinkClient.LOGGER.info("TRAINING left, now on {}", mc.currentScreen); say("the world is closed", mc.world == null); mc.setScreen(new net.minecraft.client.gui.screen.TitleScreen()); });
		c.waitTicks(5);
	}
}
