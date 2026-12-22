package dev.luca.deflink.test;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.luca.deflink.Shots;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.stream.ShareCheck;
import dev.luca.deflink.team.TeamStore;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** The HUD with a made-up team in a real world, every theme, and one frame through the whole screen share. */
public class HudTest implements FabricClientGameTest {
	private static JsonObject event(String kind, String from, String name, double x, double y, double z) {
		JsonObject o = new JsonObject();
		o.addProperty("t", "event"); o.addProperty("kind", kind); o.addProperty("from", from); o.addProperty("name", name);
		o.addProperty("x", x); o.addProperty("y", y); o.addProperty("z", z);
		o.addProperty("dim", "minecraft:overworld"); o.addProperty("srv", "Singleplayer");
		return o;
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		context.runOnClient(mc -> { mc.options.getViewDistance().setValue(3); mc.options.getSimulationDistance().setValue(5); });
		try (TestSingleplayerContext sp = context.worldBuilder().create()) {
			sp.getServer().runCommand("gamerule doDaylightCycle false");
			sp.getServer().runCommand("time set 6000");
			sp.getServer().runCommand("fill -20 200 -10 20 200 40 grass_block");
			sp.getServer().runCommand("tp @p 0.5 201 -1.5 0 5");
			sp.getServer().runCommand("gamemode survival @p");
			sp.getServer().runCommand("give @p totem_of_undying 1");
			context.waitTicks(40);
			sp.getClientWorld().waitForChunksRender();
			context.runOnClient(mc -> {
				Shots.fill();
				TeamStore ts = TeamStore.get();
				JsonObject wp = event("wp", Shots.A, "Mira", 6.5, 202, 14.5);
				wp.addProperty("id", "w1"); wp.addProperty("name", "Mesa base"); wp.addProperty("color", 0x6FD3E8); wp.addProperty("by", "Mira");
				ts.handle(wp);
				JsonObject wp2 = event("wp", Shots.A, "Mira", 0.5, 202, 20.5);
				wp2.addProperty("id", "w2"); wp2.addProperty("name", "Portal"); wp2.addProperty("color", 0xC79BFF);
				ts.handle(wp2);
				ts.handle(event("death", Shots.B, "Kestrel", -7.5, 201, 13.5));
				JsonObject ping = event("ping", Shots.A, "Mira", -2.5, 201, 9.5);
				ping.addProperty("pk", "loot"); ping.addProperty("target", "Chest");
				ts.handle(ping);
				ts.toast("Kestrel is on the way", "with ender pearl", "minecraft:ender_pearl", 0xFF55FF55, null);
				ts.toast("Mira mentioned you", "@You come to the mesa", null, 0xFFE89868, null);
				ts.notice("Voice note left here (12s)");
				Config.get().panicHidden = false;
				Config.get().pinnedProject = Shots.PROJECT;
				Config.get().framesEnabled = true;
			});
			context.waitTicks(12);
			context.takeScreenshot("hud_hearts");
			context.runOnClient(mc -> { Config.get().frameStyle = Config.FrameStyle.BAR; Config.get().cardBar = true; Config.get().theme = "sculk"; Shots.mates(); });
			context.waitTicks(12);
			context.takeScreenshot("hud_bars");
			context.runOnClient(mc -> ShareCheck.start(mc));
			context.waitTicks(40);
			context.runOnClient(mc -> { String r = ShareCheck.result(mc); dev.luca.deflink.DeflinkClient.LOGGER.info("SHARECHECK {}", r); });
			context.runOnClient(mc -> { Config.get().theme = "auto"; Config.get().frameStyle = Config.FrameStyle.HEARTS; Config.get().cardBar = false; Config.get().pinnedProject = ""; TeamStore.get().reset(); });
		}
	}
}
