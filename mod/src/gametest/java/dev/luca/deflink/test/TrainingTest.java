package dev.luca.deflink.test;

import dev.luca.deflink.config.Config;
import dev.luca.deflink.pvp.Fights;
import dev.luca.deflink.pvp.train.Style;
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
		c.runOnClient(mc -> { Config.get().trainStyle = 0; Config.get().trainLevel = 4; Config.get().trainArmor = 0; Training.open(null); });
		for (int i = 0; i < 1200 && !c.computeOnClient(mc -> mc.player != null && Training.inside() && Training.round > 0); i++) c.waitTicks(1);
		c.waitTicks(20);
		c.runOnClient(mc -> { mc.setScreen(null); say("the training world opens", Training.round == 1); });
		c.takeScreenshot("train_ready");
		if (System.getenv("DEFLINK_DUELS") == null) for (Style s : Style.values()) {
			c.runOnClient(mc -> { Config.get().trainStyle = s.ordinal(); Training.again(); mc.options.setPerspective(Perspective.THIRD_PERSON_BACK); });
			c.waitTicks(20);
			for (int i = 0; i < 1500 && c.computeOnClient(mc -> Training.lost) == 0; i++) {
				c.waitTicks(1);
				if (i == 150 || i == 100) c.takeScreenshot("train_" + s.name().toLowerCase() + i);
			}
			c.waitTicks(30);
			c.runOnClient(mc -> {
				String f = Fights.LIST.isEmpty() ? "-" : String.valueOf(Fights.get(Fights.lastId));
				dev.luca.deflink.DeflinkClient.LOGGER.info("TRAINING {} : {} {}", s, f, Fights.LIST.isEmpty() ? "" : Fights.get(Fights.lastId).causes(-1, 0).stream().map(e -> e.getKey() + "=" + e.getValue()[0]).toList());
				say(s + ": the bot beats someone who stands still", Training.lost == 1);
			});
			if (s == Style.CRYSTALS || s == Style.MACE) {
				c.runOnClient(mc -> { var f = Fights.get(Fights.lastId); dev.luca.deflink.DeflinkClient.LOGGER.info("TRAINING {} file {} bytes, {} changes, {} things", s, f.save().length, f.scene.changes.size(), f.things.size()); var r = new dev.luca.deflink.ui.ReplayScreen(null, f, 0); r.test("AROUND", -1, f.len * 0.8f); mc.setScreen(r); });
				c.waitTicks(20);
				c.takeScreenshot("train_replay_" + s);
				c.runOnClient(mc -> mc.setScreen(null));
			}
		}
		c.runOnClient(mc -> mc.options.setPerspective(Perspective.FIRST_PERSON));
		if (System.getenv("DEFLINK_DUELS") != null) for (Style s : new Style[]{Style.AXE}) for (int[] v : new int[][]{{3, 4}, {4, 5}, {3, 5}}) {
			c.runOnClient(mc -> Training.botFight(s, v[0], v[1], 24));
			for (int i = 0; i < 2400 && c.computeOnClient(mc -> Training.botFightOn()); i++) c.waitTicks(1);
			int[] q = c.computeOnClient(mc -> Training.botFightScore());
			dev.luca.deflink.DeflinkClient.LOGGER.info("TRAINING {} level {} against {}: {} to {} in {} ticks", s, v[0], v[1], q[0], q[1], q[2]);
		}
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
