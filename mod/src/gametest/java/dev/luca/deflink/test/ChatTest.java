package dev.luca.deflink.test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.net.HostServer;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.net.Wire;
import dev.luca.deflink.team.Boards;
import dev.luca.deflink.team.Docs;
import dev.luca.deflink.team.Polls;
import dev.luca.deflink.team.Quiet;
import dev.luca.deflink.team.Stickers;
import dev.luca.deflink.team.TeamActions;
import dev.luca.deflink.team.TeamStore;
import dev.luca.deflink.team.TeamStore.ChatMsg;
import dev.luca.deflink.ui.DeflinkScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.function.BooleanSupplier;

/** The chat with a real team and a real mouse: write, react, edit, answer, pin, delete, stickers, drawings, polls, quiet. */
public class ChatTest implements FabricClientGameTest {
	private static final String MIRA = "11111111222243338444555555555555";
	private ClientGameTestContext c;

	private void say(String what, boolean ok) { DeflinkClient.LOGGER.info("CHATTEST {} {}", ok ? "passed" : "FAILED", what); }
	private void check(String what, BooleanSupplier b) {
		boolean ok = false;
		for (int i = 0; i < 100 && !ok; i++) { ok = c.computeOnClient(mc -> b.getAsBoolean()); if (!ok) c.waitTicks(1); }
		say(what, ok);
	}
	private static List<ChatMsg> all() { return TeamStore.get().chats.getOrDefault("team", List.of()); }
	private static ChatMsg last() { return all().isEmpty() ? null : all().get(all().size() - 1); }

	private void at(double x, double y, int button) {
		c.runOnClient(mc -> {});
		int k = c.computeOnClient(mc -> mc.getWindow().getScaleFactor());
		c.getInput().setCursorPos(x * k, y * k);
		c.waitTicks(2);
		c.getInput().pressMouse(button);
		c.waitTicks(3);
	}
	private void write(String t) { c.getInput().typeChars(t); c.waitTicks(1); c.getInput().pressKey(GLFW.GLFW_KEY_ENTER); c.waitTicks(3); }
	/** A row of the open menu. */
	private void row(int i, boolean reactions) {
		int[] b = c.computeOnClient(mc -> DeflinkScreen.chatPopup());
		if (b == null) { say("menu is open for row " + i, false); return; }
		at(b[0] + 40, b[1] + 3 + (reactions ? 22 : 0) + i * 17 + 8, 0);
	}
	/** Right-click the newest message. */
	private void menu() {
		int[] s = c.computeOnClient(mc -> new int[]{mc.getWindow().getScaledWidth(), mc.getWindow().getScaledHeight()});
		int fh = Math.min(s[1] - (s[1] < 300 ? 10 : s[1] / 14), 460), fw = Math.min(s[0] - Math.max(20, s[0] / 14), 800);
		at((s[0] + fw) / 2.0 - 140, (s[1] + fh) / 2.0 - 40, 1);
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (System.getenv("DEFLINK_ONLY") != null && !"chat".equals(System.getenv("DEFLINK_ONLY"))) return;
		c = context;
		TestSpeed.set(context);
		try (TestSingleplayerContext sp = context.worldBuilder().create()) {
			context.waitTicks(20);
			context.runOnClient(mc -> TeamActions.create());
			for (int i = 0; i < 400 && !TeamClient.get().isOnline(); i++) context.waitTicks(1);
			context.waitTicks(10);
			context.runOnClient(mc -> mc.setScreen(DeflinkScreen.open(false, DeflinkScreen.Tab.CHATS)));
			context.waitTicks(5);
			write("hello there");
			check("typed message is sent", () -> all().size() == 1 && last().text.equals("hello there"));
			String me = context.computeOnClient(mc -> TeamStore.get().myUuid());

			menu();
			context.takeScreenshot("chat_menu");
			int[] b = context.computeOnClient(mc -> DeflinkScreen.chatPopup());
			say("right-click opens the menu", b != null);
			if (b != null) at(b[0] + 4 + 2 * 17 + 8, b[1] + 12, 0);
			check("click on the heart reacts", () -> last().reacts() != null && last().reacts().has("r2"));
			context.getInput().pressKey(GLFW.GLFW_KEY_UP);
			context.waitTicks(2);
			write(" friends");
			check("arrow up edits my last message", () -> last().text.equals("hello there friends") && last().edited() && last().reacts() != null);
			menu(); row(0, true);
			write("answering :heart:");
			check("answer quotes it", () -> all().size() == 2 && last().re() != null && Wire.str(last().re(), "text", "").equals("hello there friends"));
			menu(); row(3, true);
			check("pinned", () -> last().pinned() && TeamStore.get().pinsIn("team").size() == 1);
			context.takeScreenshot("chat_answer");
			menu(); row(4, true);
			check("deleted, and no longer pinned", () -> last().deleted() && last().text.isEmpty() && TeamStore.get().pinsIn("team").isEmpty());

			// a sticker, sent by clicking it
			context.runOnClient(mc -> {
				int n = Stickers.SIZE;
				int[] px = new int[n * n];
				for (int i = 0; i < px.length; i++) px[i] = Math.hypot(i % n - 64, i / n - 64) < 50 ? 0xFFE04040 : 0xFFFFFFFF;
				int[] cut = Stickers.cut(px, n, 0.3f);
				say("background is cut, the thing stays", cut[0] >>> 24 == 0 && cut[64 * n + 64] == 0xFFE04040);
				int[] crop = Stickers.crop(new int[]{0xFF0000FF, 0xFF0000FF, 0xFF0000FF, 0xFF0000FF}, 2, 2, -1, 0, 2);
				say("outside the picture is see-through", crop[0] == 0 && crop[n - 1] == 0xFF0000FF);
				Stickers.add("dot", cut);
			});
			check("sticker reaches the team", () -> Stickers.byName("dot") != null);
			context.runOnClient(mc -> DeflinkScreen.previewChat("stickers"));
			context.waitTicks(2);
			b = context.computeOnClient(mc -> DeflinkScreen.chatPopup());
			at(b[0] + 5 + 13, b[1] + 24 + 13, 0);
			check("click sends it", () -> last().kind.equals("sticker"));
			check("its picture loads", () -> Stickers.tex(Stickers.byName("dot")) != null);
			write("look :dot: and :dot: here");

			// a voice message like the recorder makes it
			context.runOnClient(mc -> {
				String id = Docs.newId();
				Docs.putFile(id, new byte[]{'D', 'N', 0, 1, 0});
				TeamStore.get().sendChat("team", "voice", "sent a voice message", JsonParser.parseString("{\"blob\":\"" + id + "\",\"s\":3.5,\"w\":\"0123456789\"}").getAsJsonObject());
			});
			check("voice message", () -> last().kind.equals("voice"));

			// drawing with the mouse
			String board = context.computeOnClient(mc -> { Boards.Board x = Boards.create("team", "Test drawing"); return x.id; });
			context.waitTicks(4);
			context.runOnClient(mc -> mc.setScreen(DeflinkScreen.board(mc.currentScreen, board)));
			context.waitTicks(4);
			int[] w = context.computeOnClient(mc -> new int[]{mc.getWindow().getWidth(), mc.getWindow().getHeight()});
			context.getInput().setCursorPos(w[0] * 0.4, w[1] * 0.4);
			context.waitTicks(1);
			context.getInput().holdMouse(0);
			for (int i = 1; i <= 12; i++) { context.getInput().setCursorPos(w[0] * (0.4 + i * 0.015), w[1] * (0.4 + (i % 4) * 0.05)); context.waitTicks(1); }
			context.getInput().releaseMouse(0);
			context.waitTicks(4);
			context.takeScreenshot("chat_board");
			context.runOnClient(mc -> say("a line was drawn with the mouse", Boards.get(board).strokes.size() == 1 && Boards.get(board).strokes.get(0).p().length > 12));
			// Mira draws too
			context.runOnClient(mc -> TeamStore.get().handle(JsonParser.parseString("{\"t\":\"board\",\"op\":\"live\",\"id\":\"" + board + "\",\"from\":\"" + MIRA + "\",\"s\":{\"i\":\"0000000a\",\"c\":16711680,\"w\":8,\"p\":[400,400,900,700,1200,500]}}").getAsJsonObject()));
			context.waitTicks(2);
			context.runOnClient(mc -> say("somebody's pen shows while it moves", Boards.get(board).drawing(MIRA)));
			context.runOnClient(mc -> Boards.send("undo", board, null));
			check("undo", () -> Boards.get(board).strokes.isEmpty());
			context.runOnClient(mc -> mc.currentScreen.close());
			context.waitTicks(3);

			// polls live in the chat
			context.runOnClient(mc -> Polls.create("Which map?", List.of("Mesa", "Lake"), 0));
			check("poll card is in the chat and knows its poll", () -> last().kind.equals("poll") && Polls.of(last()) != null);
			context.runOnClient(mc -> Docs.vote(Polls.of(last()).id(), 1));
			check("vote counts", () -> Polls.myVote(Polls.of(last())) == 1);
			context.takeScreenshot("chat_all");
			context.runOnClient(mc -> mc.setScreen(DeflinkScreen.open(false, DeflinkScreen.Tab.PLANS)));
			context.waitTicks(4);
			context.runOnClient(mc -> say("plans open in the chat", DeflinkScreen.chatPopup() != null && DeflinkScreen.chatShown("team")));
			context.takeScreenshot("chat_plans");
			context.runOnClient(mc -> TeamStore.get().chatOp("del", last().id, null, null));
			check("deleting the card deletes the poll", () -> last().deleted() && Docs.of("poll").isEmpty());

			// 3.0: small things
			context.runOnClient(mc -> {
				say("calculator", "768  (12 stacks)".equals(DeflinkScreen.calc("=12*64")) && "7".equals(DeflinkScreen.calc("= 1 + 2*3")) && "0.5".equals(DeflinkScreen.calc("=1/2")) && "9".equals(DeflinkScreen.calc("=(1+2)^2"))
						&& "130  (2 stacks + 2)".equals(DeflinkScreen.calc("=65x2")) && DeflinkScreen.calc("=)") == null && DeflinkScreen.calc("=1/0") == null && DeflinkScreen.calc("hello") == null && DeflinkScreen.calc("=5") == null);
				mc.setScreen(DeflinkScreen.open(false, DeflinkScreen.Tab.CHATS));
			});
			context.waitTicks(3);
			context.getInput().typeChars("=3*27");
			context.waitTicks(3);
			context.takeScreenshot("chat_calc");
			context.getInput().pressKey(GLFW.GLFW_KEY_ENTER);
			check("a sum is sent with its answer", () -> last().text.equals("3*27 = 81  (1 stack + 17)"));
			int[] sz = context.computeOnClient(mc -> new int[]{mc.getWindow().getScaledWidth(), mc.getWindow().getScaledHeight()});
			int fh = Math.min(sz[1] - (sz[1] < 300 ? 10 : sz[1] / 14), 460), fw = Math.min(sz[0] - Math.max(20, sz[0] / 14), 800);
			at((sz[0] + fw) / 2.0 - 140, (sz[1] + fh) / 2.0 - 40, 0);
			context.getInput().pressMouse(0);
			check("two clicks make a heart", () -> last().reacts() != null && last().reacts().has("r2"));
			context.runOnClient(mc -> { JsonObject e = new JsonObject(); e.addProperty("what", "dice"); e.addProperty("text", "rolled a 6"); TeamStore.get().sendChat("team", "luck", "rolled a 99", e); });
			check("the host rolls the die", () -> last().kind.equals("luck") && last().text.matches("rolled a [1-6]"));
			context.runOnClient(mc -> { Config.get().nicks.put(me, "Boss"); say("nickname is shown, the real name stays", TeamStore.get().nameOf(me).equals("Boss") && !TeamStore.get().realName(me).equals("Boss")); });
			context.waitTicks(3);
			context.takeScreenshot("chat_nick");
			context.runOnClient(mc -> Config.get().nicks.clear());
			context.getInput().typeChars("half a thou");
			context.waitTicks(2);
			context.runOnClient(mc -> { mc.setScreen(null); });
			context.waitTicks(3);
			context.runOnClient(mc -> say("an unfinished message is kept", "half a thou".equals(Config.get().drafts.get("team"))));
			context.runOnClient(mc -> Config.get().drafts.clear());

			// someone else writes: quiet hours and what was read
			context.runOnClient(mc -> {
				mc.setScreen(null);
				TeamStore ts = TeamStore.get();
				ts.toasts.clear();
				Config.get().quietHours = true;
				Config.get().quietFrom = 0; Config.get().quietTo = 47;
				boolean q = Quiet.hours();
				if (!q) { Config.get().quietFrom = 47; Config.get().quietTo = 46; }
				ts.handle(from("x1", "are you asleep?"));
				say("quiet hours: no toast, but it counts as new", ts.toasts.isEmpty() && ts.unread.getOrDefault("team", 0) == 1);
			});
			context.waitTicks(3);
			context.runOnClient(mc -> Config.get().quietHours = false);
			context.waitTicks(3);
			context.runOnClient(mc -> {
				TeamStore ts = TeamStore.get();
				say("afterwards one line about it", ts.toasts.size() == 1 && ts.toasts.get(0).text.contains("1 new message"));
				ts.toasts.clear();
				ts.handle(from("x2", "good morning"));
				say("awake again: toast", ts.toasts.size() == 1);
				mc.setScreen(DeflinkScreen.open(false, DeflinkScreen.Tab.CHATS));
			});
			check("reading it clears the number", () -> TeamStore.get().unread.getOrDefault("team", 0) == 0);

			// a long chat: scroll up, jump to an old one, new ones don't push it away
			context.runOnClient(mc -> { for (int i = 0; i < 300; i++) TeamStore.get().sendChat("team", "text", "line " + i + (i % 7 == 0 ? " with quite a few more words in it, so that it needs a second line on most screens and maybe a third" : ""), null); });
			check("300 messages", () -> all().size() > 300 && last().text.startsWith("line 299"));
			context.runOnClient(mc -> DeflinkScreen.previewChat("up"));
			context.waitTicks(3);
			context.takeScreenshot("chat_up");
			context.runOnClient(mc -> {
				long t0 = System.nanoTime();
				say("frame rate " + mc.getCurrentFps(), true);
				DeflinkScreen.previewChat("none");
				mc.setScreen(null);
				TeamActions.disband();
			});
			context.waitTicks(60);
			context.runOnClient(mc -> say("closed", !HostServer.isRunning()));
		}
	}

	private static JsonObject from(String id, String text) {
		JsonObject o = Wire.msg("chat");
		o.addProperty("id", id); o.addProperty("ch", "team"); o.addProperty("from", MIRA); o.addProperty("name", "Mira");
		o.addProperty("kind", "text"); o.addProperty("text", text); o.addProperty("time", System.currentTimeMillis());
		return o;
	}
}
