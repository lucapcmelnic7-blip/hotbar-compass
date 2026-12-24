package dev.luca.deflink.test;

import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.team.StateSender;
import dev.luca.deflink.team.TeamActions;
import dev.luca.deflink.team.TeamStore;
import dev.luca.deflink.worlds.Windows;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.List;
import java.util.function.BooleanSupplier;

/** Two windows in one world, near and far: live picture, right perspective, people and animals, and the saved picture. */
public class WindowTest implements FabricClientGameTest {
	private static final String MIRA = "11111111222243338444555555555555";
	private ClientGameTestContext c;
	private TestSingleplayerContext sp;

	private void say(String what, boolean ok) { DeflinkClient.LOGGER.info("WINDOWTEST {} {}", ok ? "passed" : "FAILED", what); }
	private void check(String what, int ticks, BooleanSupplier b) {
		boolean ok = false;
		for (int i = 0; i < ticks && !ok; i++) { ok = c.computeOnClient(mc -> b.getAsBoolean()); if (!ok) c.waitTicks(1); }
		say(what, ok);
	}
	private void cmd(String... l) { for (String s : l) sp.getServer().runCommand(s); c.waitTicks(3); }
	private void look(String name, double x, double y, double z, float yaw, float pitch) {
		cmd("tp @p " + x + " " + y + " " + z + " " + yaw + " " + pitch);
		c.waitTicks(12);
		c.takeScreenshot("window_" + name);
	}
	private String put(BlockPos wall, Direction n, int w, int h, String to) {
		return c.computeOnClient(mc -> Windows.put(new Windows.Win("", "", "", TeamStore.get().myUuid(), to, StateSender.currentServer(mc), mc.world.getRegistryKey().getValue().toString(), wall, n, w, h, "")));
	}

	private static String doodle() { var v = dev.luca.deflink.team.games.Games.view; return v == null ? "" : dev.luca.deflink.net.Wire.str(v.v, "ph", ""); }

	/** A small place with a bit of everything. */
	private void garden(int x, int z) {
		int y = -60;
		cmd("fill " + (x - 20) + " -61 " + (z - 2) + " " + (x + 20) + " -61 " + (z + 40) + " grass_block",
				"fill " + (x - 4) + " " + y + " " + z + " " + (x + 4) + " " + (y + 5) + " " + z + " stone_bricks",
				"fill " + (x - 1) + " -61 " + (z + 1) + " " + (x + 1) + " -61 " + (z + 24) + " dirt_path",
				"fill " + (x + 5) + " -62 " + (z + 8) + " " + (x + 12) + " -61 " + (z + 16) + " water",
				"place feature minecraft:oak " + (x - 7) + " " + y + " " + (z + 12),
				"place feature minecraft:cherry " + (x + 10) + " " + y + " " + (z + 24),
				"place feature minecraft:birch " + (x - 12) + " " + y + " " + (z + 20),
				"fill " + (x - 4) + " " + y + " " + (z + 26) + " " + (x + 4) + " " + (y + 4) + " " + (z + 32) + " oak_planks hollow",
				"fill " + (x - 5) + " " + (y + 5) + " " + (z + 25) + " " + (x + 5) + " " + (y + 5) + " " + (z + 33) + " dark_oak_planks",
				"fill " + x + " " + y + " " + (z + 26) + " " + x + " " + (y + 1) + " " + (z + 26) + " air",
				"setblock " + (x - 2) + " " + y + " " + (z + 6) + " chest[facing=north]", "setblock " + (x - 3) + " " + y + " " + (z + 6) + " red_bed[facing=east]",
				"setblock " + (x + 3) + " " + y + " " + (z + 5) + " lantern", "setblock " + (x + 2) + " " + y + " " + (z + 9) + " poppy", "setblock " + (x - 2) + " " + y + " " + (z + 14) + " torch",
				"summon sheep " + (x + 3) + " " + y + " " + (z + 12) + " {NoAI:1b,Color:0}", "summon cow " + (x - 4) + " " + y + " " + (z + 10) + " {NoAI:1b}", "summon villager " + (x) + " " + y + " " + (z + 17) + " {NoAI:1b,Rotation:[180f,0f]}");
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (System.getenv("DEFLINK_ONLY") != null && !"window".equals(System.getenv("DEFLINK_ONLY"))) return;
		c = context;
		TestSpeed.set(context);
		try (TestSingleplayerContext s = context.worldBuilder().create()) {
			sp = s;
			context.waitTicks(20);
			context.runOnClient(mc -> TeamActions.create());
			for (int i = 0; i < 400 && !TeamClient.get().isOnline(); i++) context.waitTicks(1);
			cmd("gamemode creative @p", "time set noon", "gamerule doMobSpawning false", "gamerule doDaylightCycle false", "gamerule advance_time false", "gamerule spawn_mobs false", "weather clear");
			garden(0, 14);
			// a dark room with the window on its north wall (I look north, out comes the garden, which lies south of its wall)
			cmd("fill -7 -61 -8 7 -55 8 deepslate_tiles hollow", "setblock 0 -56 0 lantern[hanging=true]", "tp @p 0.5 -60 3.5 180 0");
			String a = put(new BlockPos(0, -60, -8), Direction.SOUTH, 3, 3, "");
			check("the first one is known", 60, () -> Windows.all().containsKey(a));
			context.takeScreenshot("window_waiting");
			String b = put(new BlockPos(0, -60, 14), Direction.SOUTH, 3, 3, a);
			check("they find each other", 60, () -> Windows.all().size() == 2 && Windows.other(Windows.all().get(a)) != null && Windows.other(Windows.all().get(a)).id().equals(b));
			check("picture is there", 300, () -> Windows.showing(a));
			check("animals and a villager in it", 100, () -> Windows.ghosts(a) >= 3);
			look("front", 0.5, -60, -1, 180, 0);
			look("close", 0.5, -60, -6.2, 180, 5);
			look("left", -3.5, -60, -4.5, -140, 0);
			look("right", 4.5, -60, -4.5, 140, 0);
			look("low", 0.5, -60, -5, 180, -30);
			cmd("setblock 0 -60 19 gold_block");
			context.waitTicks(20);
			look("changed", 0.5, -60, -4, 180, 8);
			// a wall right behind the garden's window must not show, and through the other one I see my room
			look("real", 0.5, -60, 16, 0, 8);
			look("other_side", 0.5, -60, 18, 180, 0);
			context.runOnClient(mc -> say("frame rate " + mc.getCurrentFps(), true));
			cmd("time set midnight");
			look("night", 0.5, -60, -4, 180, 0);
			cmd("time set noon");
			check("the place is saved", 400, () -> !Windows.all().get(b).snap().isEmpty() && !Windows.all().get(a).snap().isEmpty());
			// somebody on another server looks through the other side: what do they get?
			cmd("tp @p 0.5 -60 22 0 0");
			List<JsonObject> got = new java.util.concurrent.CopyOnWriteArrayList<>();
			context.waitTicks(20);
			context.runOnClient(mc -> { Windows.echo = got::add; Windows.receive(JsonParser.parseString("{\"op\":\"look\",\"id\":\"" + b + "\",\"from\":\"" + MIRA + "\",\"new\":true}").getAsJsonObject()); });
			check("a viewer gets the difference to the saved picture", 200, () -> got.stream().anyMatch(m -> m.has("all") && m.get("op").getAsString().equals("d") && m.get("to").getAsString().equals(MIRA) && m.get("b").getAsString().equals(Windows.all().get(b).snap())));
			check("and who is there, me too", 100, () -> got.stream().anyMatch(m -> m.get("op").getAsString().equals("e") && m.has("p") && m.getAsJsonObject("p").size() == 1 && m.getAsJsonArray("l").size() >= 4));
			context.runOnClient(mc -> got.clear());
			cmd("setblock 3 -60 22 emerald_block");
			check("and every new block", 200, () -> got.stream().anyMatch(m -> m.get("op").getAsString().equals("d") && !m.has("all") && m.get("n").toString().contains("emerald_block")));
			context.runOnClient(mc -> { int size = got.stream().filter(m -> m.get("op").getAsString().equals("e")).mapToInt(m -> m.toString().length()).max().orElse(0); DeflinkClient.LOGGER.info("WINDOWTEST size of one update {} bytes", size); Windows.echo = null; });

			// along as a spirit: my own world, sent and received
			cmd("tp @p 0.5 -60 22 180 0");
			context.runOnClient(mc -> { dev.luca.deflink.worlds.Spirit.loop(MIRA); mc.setScreen(new dev.luca.deflink.ui.SpiritScreen(null)); });
			check("spirit: their world arrives", 200, dev.luca.deflink.worlds.Spirit::there);
			check("spirit: with everybody in it", 100, () -> dev.luca.deflink.worlds.Spirit.people() >= 4);
			context.waitTicks(30);
			context.takeScreenshot("spirit_view");
			cmd("setblock 0 -60 24 diamond_block");
			context.runOnClient(mc -> { dev.luca.deflink.worlds.Spirit.yaw = 20; dev.luca.deflink.worlds.Spirit.pitch = 12; });
			context.waitTicks(20);
			context.takeScreenshot("spirit_turned");
			context.runOnClient(mc -> { TeamStore.get().pings.clear(); dev.luca.deflink.worlds.Spirit.point(); });
			check("spirit: pointing makes a mark", 40, () -> !TeamStore.get().pings.isEmpty());
			cmd("tp @p 30.5 -60 22 180 0");
			context.waitTicks(60);
			context.takeScreenshot("spirit_moved");
			context.runOnClient(mc -> { mc.setScreen(null); dev.luca.deflink.worlds.Spirit.loop(null); });
			// how the ghost looks to me, and to others
			cmd("tp @p 0.5 -60 18 0 0");
			context.runOnClient(mc -> dev.luca.deflink.worlds.Spirit.preview(MIRA, TeamStore.get().myUuid(), 60));
			context.waitTicks(30);
			context.takeScreenshot("ghost_me");
			context.runOnClient(mc -> mc.options.setPerspective(net.minecraft.client.option.Perspective.THIRD_PERSON_FRONT));
			context.waitTicks(20);
			context.takeScreenshot("ghost_others");
			context.runOnClient(mc -> { mc.options.setPerspective(net.minecraft.client.option.Perspective.FIRST_PERSON); mc.setScreen(dev.luca.deflink.ui.DeflinkScreen.open(false, dev.luca.deflink.ui.DeflinkScreen.Tab.WINDOWS)); });
			context.waitTicks(5);
			context.takeScreenshot("window_page");
			context.runOnClient(mc -> { mc.setScreen(null); Windows.start(TeamStore.get().myUuid(), ""); });
			cmd("tp @p 0.5 -60 18 180 0");
			context.waitTicks(5);
			context.takeScreenshot("window_placing");
			context.getInput().pressMouse(1);
			context.waitTicks(3);
			context.runOnClient(mc -> say("right click stops placing", !Windows.placing()));
			// the list of games is longer than the page, and a click turns it into a game
			context.runOnClient(mc -> mc.setScreen(dev.luca.deflink.ui.DeflinkScreen.open(false, dev.luca.deflink.ui.DeflinkScreen.Tab.GAMES)));
			context.waitTicks(4);
			// a round of Doodle Phone against three bots
			context.runOnClient(mc -> { dev.luca.deflink.team.games.Games.open("doodle"); for (int i = 0; i < 3; i++) dev.luca.deflink.team.games.Games.addBot(); dev.luca.deflink.team.games.Games.start(); mc.setScreen(dev.luca.deflink.ui.DeflinkScreen.open(false, dev.luca.deflink.ui.DeflinkScreen.Tab.GAMES)); });
			context.waitTicks(6);
			context.getInput().typeChars("A creeper on a tree house");
			context.waitTicks(2);
			context.takeScreenshot("doodle_write");
			context.getInput().pressKey(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER);
			check("doodle: on to drawing", 500, () -> doodle().equals("draw"));
			context.waitTicks(5);
			int[] q = context.computeOnClient(mc -> new int[]{mc.getWindow().getWidth(), mc.getWindow().getHeight()});
			context.takeScreenshot("doodle_draw");
			context.runOnClient(mc -> { var ja = new com.google.gson.JsonObject(); ja.add("s", com.google.gson.JsonParser.parseString("[{\"c\":5000000,\"w\":9,\"p\":[500,500,900,900,1300,500]}]")); dev.luca.deflink.team.games.Games.act(ja); });
			check("doodle: on to guessing", 500, () -> doodle().equals("guess"));
			context.waitTicks(5);
			context.takeScreenshot("doodle_guess");
			context.getInput().typeChars("no idea");
			context.getInput().pressKey(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER);
			check("doodle: drawing again", 500, () -> doodle().equals("draw"));
			context.runOnClient(mc -> { var ja = new com.google.gson.JsonObject(); ja.add("s", new com.google.gson.JsonArray()); dev.luca.deflink.team.games.Games.act(ja); });
			check("doodle: results", 500, () -> doodle().equals("show"));
			for (int i = 0; i < 3; i++) { context.waitTicks(20); context.runOnClient(mc -> { var ja = new com.google.gson.JsonObject(); ja.addProperty("next", true); dev.luca.deflink.team.games.Games.act(ja); }); }
			context.waitTicks(20);
			context.takeScreenshot("doodle_show");
			context.runOnClient(mc -> { dev.luca.deflink.team.games.Games.quit(); mc.setScreen(null); });
			// far away: only the saved picture is left
			cmd("forceload remove all");
			BlockPos far = new BlockPos(1000, -60, 0);
			cmd("tp @p 1000.5 -60 5 180 0");
			context.waitTicks(40);
			cmd("fill 995 -61 0 1005 -55 0 stone_bricks", "fill 995 -61 1 1005 -61 10 grass_block");
			String f = put(far, Direction.SOUTH, 4, 3, "");
			check("a third one", 60, () -> Windows.all().containsKey(f));
			context.runOnClient(mc -> { var w = Windows.all().get(b); Windows.put(new Windows.Win(b, "", "", w.who(), f, w.srv(), w.dim(), w.wall(), w.n(), w.w(), w.h(), w.snap())); });
			check("saved picture from far away", 400, () -> Windows.showing(f));
			context.runOnClient(mc -> say("and it isn't live", !Windows.live(Windows.all().get(b))));
			// and the way back: a friend is there and tells me what changes
			context.runOnClient(mc -> {
				var w = Windows.all().get(b);
				say("the gold block from the picture", !Windows.seen(f, new BlockPos(0, -60, 19)).isEmpty());
				// the box starts 24 to the left, 12 down, and right in front of the wall
				int cell = ((0 + 12) * 60 + (20 - 15)) * 49 + 24;
				Windows.receive(JsonParser.parseString("{\"op\":\"d\",\"id\":\"" + b + "\",\"from\":\"" + MIRA + "\",\"b\":\"" + w.snap() + "\",\"all\":true,\"n\":[\"minecraft:emerald_block\"],\"c\":[" + cell + ",0],\"sky\":7907327,\"fog\":12638463,\"day\":1.0}").getAsJsonObject());
				Windows.receive(JsonParser.parseString("{\"op\":\"e\",\"id\":\"" + b + "\",\"from\":\"" + MIRA + "\",\"l\":[[7,\"\",816,384,96,0,0,0,1]],\"p\":{\"7\":{\"u\":\"" + MIRA + "\",\"n\":\"Mira\",\"g\":[\"minecraft:diamond_sword*\",\"\",\"\",\"minecraft:diamond_chestplate\",\"\",\"\"]}}}").getAsJsonObject());
				say("a changed block arrives", Windows.seen(f, new BlockPos(0, -60, 20)).equals("minecraft:emerald_block"));
				say("a friend stands there", Windows.ghosts(f) == 1);
				say("and it's live", Windows.live(w));
			});
			look("far", 1001.5, -60, 5, 170, 0);
			context.runOnClient(mc -> Windows.remove(Windows.all().get(f)));
			check("removing one side removes both", 60, () -> !Windows.all().containsKey(f) && !Windows.all().containsKey(b));
			context.runOnClient(mc -> TeamActions.disband());
			context.waitTicks(40);
		}
	}
}
