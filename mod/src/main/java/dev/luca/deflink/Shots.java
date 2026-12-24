package dev.luca.deflink;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.luca.deflink.team.Chess;
import dev.luca.deflink.team.games.Games;
import dev.luca.deflink.team.TeamStore;
import dev.luca.deflink.ui.AskScreen;
import dev.luca.deflink.ui.DeflinkScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.util.ScreenshotRecorder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Screenshot test (-Ddeflink.shots=1): fills in a sample team and photographs every menu page at two GUI sizes. */
public final class Shots {
	private Shots() {}

	private record Shot(String name, Runnable open) {}

	private static List<Shot> shots;
	private static int t = -1, step = 0, wait = 0;
	public static final String PROJECT = "00000000000000a1";
	public static final String A = "a1b2c3d4e5f60718293a4b5c6d7e8f90", B = "0f1e2d3c4b5a69788796a5b4c3d2e1f0", C = "11223344556677889900aabbccddeeff";

	private static JsonObject member(String uuid, String name, String role, boolean online) {
		JsonObject o = new JsonObject();
		o.addProperty("uuid", uuid); o.addProperty("name", name); o.addProperty("role", role); o.addProperty("online", online);
		return o;
	}

	private static JsonObject chat(String id, String from, String name, String text, long ago) {
		JsonObject o = new JsonObject();
		o.addProperty("t", "chat"); o.addProperty("id", id); o.addProperty("ch", "team"); o.addProperty("from", from);
		o.addProperty("name", name); o.addProperty("kind", "text"); o.addProperty("text", text);
		o.addProperty("time", System.currentTimeMillis() - ago);
		return o;
	}

	private static JsonObject item(String id, int count, int dmg) {
		JsonObject o = new JsonObject();
		o.addProperty("i", id); o.addProperty("c", count); o.addProperty("d", dmg);
		return o;
	}

	private static JsonObject doc(String by, String name, long ago, Object... kv) {
		JsonObject o = new JsonObject();
		o.addProperty("by", by); o.addProperty("name", name); o.addProperty("time", System.currentTimeMillis() - ago);
		for (int i = 0; i < kv.length; i += 2) o.add((String) kv[i], com.google.gson.JsonParser.parseString(new com.google.gson.Gson().toJson(kv[i + 1])));
		return o;
	}

	private static JsonObject json(String s) { return com.google.gson.JsonParser.parseString(s).getAsJsonObject(); }

	private static void docs(JsonObject w, String me) {
		JsonObject d = new JsonObject(), pr = new JsonObject(), po = new JsonObject(), no = new JsonObject(), ph = new JsonObject(), aw = new JsonObject();
		String srv = dev.luca.deflink.team.StateSender.currentServer(MinecraftClient.getInstance());
		JsonObject p1 = doc(A, "Mira", 3_600_000, "title", "Beacon at the mesa", "srv", srv);
		p1.add("goals", json("{\"g\":[{\"i\":\"minecraft:iron_block\",\"n\":164},{\"i\":\"minecraft:beacon\",\"n\":1},{\"i\":\"minecraft:obsidian\",\"n\":24}]}").get("g"));
		pr.add(PROJECT, p1);
		JsonObject p2 = doc(B, "Kestrel", 90_000_000, "title", "Netherite for everyone", "srv", srv);
		p2.add("goals", json("{\"g\":[{\"i\":\"minecraft:netherite_ingot\",\"n\":16},{\"i\":\"minecraft:diamond\",\"n\":64}]}").get("g"));
		pr.add("00000000000000a2", p2);
		JsonObject p3 = doc(me, "You", 190_000_000, "title", "Iron farm", "srv", srv, "done", true);
		p3.add("goals", json("{\"g\":[{\"i\":\"minecraft:hopper\",\"n\":5}]}").get("g"));
		pr.add("00000000000000a3", p3);
		JsonObject e1 = doc(A, "Mira", 7_200_000, "q", "Raid the end city", "opts", List.of("I'm in", "Maybe", "Can't"), "at", System.currentTimeMillis() + 5_400_000);
		e1.add("votes", json("{\"" + A + "\":0,\"" + B + "\":0,\"" + C + "\":1}"));
		po.add("00000000000000b1", e1);
		JsonObject e2 = doc(B, "Kestrel", 20_000_000, "q", "Where do we build the new storage?", "opts", List.of("Mesa", "Under spawn", "At the lake"));
		e2.add("votes", json("{\"" + A + "\":0,\"" + me + "\":2}"));
		po.add("00000000000000b2", e2);
		no.add("00000000000000c1", doc(A, "Mira", 1_200_000, "x", 3.5, "y", 202.6, "z", 9.5, "dim", "minecraft:overworld", "srv", srv, "s", 12.4));
		JsonObject n2 = doc(B, "Kestrel", 400_000_000, "x", -120.5, "y", 64, "z", 340.5, "dim", "minecraft:the_nether", "srv", srv, "s", 31);
		n2.add("heard", json("{\"" + me + "\":true}"));
		no.add("00000000000000c2", n2);
		for (int i = 0; i < 5; i++) ph.add("00000000000000d" + i, doc(i % 2 == 0 ? A : B, i % 2 == 0 ? "Mira" : "Kestrel", 9_000_000L * (i + 1), "title", i == 0 ? "First beacon!" : "", "x", 120, "y", 70, "z", -340,
				"dim", "minecraft:overworld", "biome", i == 1 ? "minecraft:cherry_grove" : "minecraft:badlands", "with", List.of("Mira", "Bo"), "w", 1600, "h", 900));
		aw.add("00000000000000e1", json("{\"from\":" + (System.currentTimeMillis() - 700_000_000L) + ",\"time\":" + (System.currentTimeMillis() - 90_000_000L) + ",\"winners\":["
				+ "{\"title\":\"Top Killer\",\"uuid\":\"" + A + "\",\"name\":\"Mira\",\"line\":\"31 kills\",\"group\":\"skill\"},"
				+ "{\"title\":\"Lava Magnet\",\"uuid\":\"" + B + "\",\"name\":\"Kestrel\",\"line\":\"died in fire or lava 6 times\",\"group\":\"funny\"},"
				+ "{\"title\":\"Builder\",\"uuid\":\"" + me + "\",\"name\":\"You\",\"line\":\"placed 8204 blocks\",\"group\":\"work\"},"
				+ "{\"title\":\"Chatterbox\",\"uuid\":\"" + C + "\",\"name\":\"Bo\",\"line\":\"sent 412 messages\",\"group\":\"funny\"}]}"));
		d.add("project", pr); d.add("poll", po); d.add("note", no); d.add("photo", ph); d.add("award", aw);
		JsonObject sk = new JsonObject();
		sk.add("00000000000000f1", doc(A, "Mira", 1_000_000, "n", "owl"));
		d.add("sticker", sk);
		JsonObject wi = new JsonObject();
		wi.add("00000000000000d1", doc(A, "Mira", 2_000_000, "srv", "mc.example.net", "dim", "minecraft:overworld", "for", me, "f", 3, "w", 3, "h", 2, "x", 120, "y", 71, "z", -340));
		wi.add("00000000000000d2", doc(me, "You", 9_000_000, "srv", "play.example.org", "dim", "minecraft:overworld", "for", B, "f", 2, "w", 3, "h", 3, "x", -12, "y", 64, "z", 88));
		wi.add("00000000000000d3", doc(B, "Kestrel", 8_000_000, "srv", "mc.example.net", "dim", "minecraft:the_nether", "for", me, "to", "00000000000000d2", "f", 5, "w", 2, "h", 2, "x", 15, "y", 90, "z", 4));
		d.add("window", wi);
		w.add("docs", d);
		w.addProperty("clock", System.currentTimeMillis());
		w.addProperty("id", "test");
		w.add("week", json("{\"since\":" + (System.currentTimeMillis() - 260_000_000L) + ",\"who\":{\"" + A + "\":{\"kills\":14,\"placed\":820,\"msgs\":61,\"dist\":24100,\"deposited\":900},\"" + B
				+ "\":{\"kills\":9,\"deaths\":7,\"lava\":3,\"mined\":4120,\"dist\":18000},\"" + me + "\":{\"kills\":11,\"placed\":2310,\"pops\":4,\"mined\":1500,\"msgs\":33}}}"));
		w.add("stash", json("{\"k1\":{\"x\":1,\"y\":2,\"z\":3,\"dim\":\"minecraft:overworld\",\"srv\":\"" + srv + "\",\"block\":\"Chest\",\"by\":\"Mira\",\"items\":{\"minecraft:iron_block\":97,\"minecraft:obsidian\":30,\"minecraft:diamond\":41,\"minecraft:netherite_ingot\":5}}}"));
	}

	/** A made-up team, for pictures. */
	public static void fill() {
		TeamStore ts = TeamStore.get();
		String me = ts.myUuid();
		JsonObject w = new JsonObject();
		w.addProperty("t", "welcome"); w.addProperty("team", "Night Owls"); w.addProperty("role", "HOST"); w.addProperty("code", "DFL-7Q2M-K9XR-4TWB");
		JsonArray mem = new JsonArray();
		mem.add(member(me, "You", "HOST", true));
		mem.add(member(A, "Mira", "ADMIN", true));
		mem.add(member(B, "Kestrel", "MEMBER", true));
		mem.add(member(C, "Bo", "MEMBER", false));
		w.add("members", mem);
		JsonArray hist = new JsonArray();
		long H = 3_600_000;
		hist.add(with(chat("0", B, "Kestrel", "Poll: Where do we build the new storage?", 26 * H), "{\"kind\":\"poll\",\"poll\":\"00000000000000b2\"}"));
		hist.add(chat("1", A, "Mira", "base is at the mesa, bring torches", 3 * H));
		hist.add(with(chat("2", B, "Kestrel", "on my way, got 3 totems", 3 * H - 60_000), "{\"re\":{\"id\":\"1\",\"from\":\"" + A + "\",\"name\":\"Mira\",\"kind\":\"text\",\"text\":\"base is at the mesa, bring torches\"},\"reacts\":{\"r6\":[\"" + A + "\",\"" + me + "\"],\"r2\":[\"" + C + "\"]}}"));
		hist.add(with(chat("img", A, "Mira", "sent a screenshot", 2 * H), "{\"kind\":\"image\",\"img\":\"00000000-0000-4000-8000-000000000001\",\"pin\":{\"by\":\"" + B + "\"},\"reacts\":{\"s00000000000000f1\":[\"" + B + "\"]}}"));
		hist.add(with(chat("3", me, "You", "nice. anyone need pearls? I have a full shulker box of them and no idea where to put it, so please take some", 2 * H - 90_000), "{\"edited\":true}"));
		hist.add(with(chat("v", A, "Mira", "sent a voice message", 40 * 60_000), "{\"kind\":\"voice\",\"blob\":\"00000000000000f8\",\"s\":7.4,\"w\":\"013579864213568975310024689875321357642100135798\"}"));
		hist.add(chat("4", A, "Mira", "me! 4 please :owl:", 39 * 60_000));
		hist.add(with(chat("st", B, "Kestrel", "owl", 20 * 60_000), "{\"kind\":\"sticker\",\"st\":\"00000000000000f1\"}"));
		hist.add(with(chat("d", B, "Kestrel", "", 19 * 60_000), "{\"del\":true}"));
		hist.add(with(chat("bo", me, "You", "Mesa plan", 12 * 60_000), "{\"kind\":\"board\",\"board\":\"00000000000000f9\"}"));
		hist.add(with(chat("e", A, "Mira", "Event: Raid the end city", 9 * 60_000), "{\"kind\":\"poll\",\"poll\":\"00000000000000b1\"}"));
		hist.add(chat("6", me, "You", ":heart: :owl:", 5 * 60_000));
		hist.add(chat("7", B, "Kestrel", "see you there", 60_000));
		w.addProperty("ver", "2.6.0");
		long now = System.currentTimeMillis();
		w.add("seen", json("{\"team\":{\"" + A + "\":" + now + ",\"" + C + "\":" + (now - 12 * 60_000) + "},\"dm\":{},\"me\":{\"team\":" + (now - 6 * 60_000) + "},\"new\":{\"" + A + "\":2}}"));
		JsonArray pins = new JsonArray();
		for (var h : hist) if (h.getAsJsonObject().has("pin")) pins.add(h);
		w.add("pins", pins);
		chatFiles();
		w.add("history", hist);
		docs(w, me);
		ts.handle(w);
		StringBuilder st = new StringBuilder();
		java.util.Random r = new java.util.Random(4);
		for (int i = 0; i < 9; i++) {
			int x = 300 + i * 220, y = 900 + r.nextInt(300);
			st.append(i == 0 ? "" : ",").append("{\"i\":\"0000000").append(i).append("\",\"u\":\"").append(i % 2 == 0 ? A : me).append("\",\"c\":").append(new int[]{0xFF9A3C, 0x4FD0E0, 0xF2F2F2}[i % 3]).append(",\"w\":").append(4 + i % 3 * 5).append(",\"p\":[");
			for (int k = 0; k < 30; k++) st.append(k == 0 ? "" : ",").append(x + (int) (Math.cos(k * 0.35) * (60 + k * 6))).append(',').append(y + (int) (Math.sin(k * 0.35) * (60 + k * 6)));
			st.append("]}");
		}
		ts.handle(json("{\"t\":\"board\",\"op\":\"all\",\"id\":\"00000000000000f9\",\"by\":\"" + me + "\",\"name\":\"Mesa plan\",\"strokes\":[" + st + "]}"));
		mates();
	}

	private static JsonObject with(JsonObject o, String more) { for (var e : json(more).entrySet()) o.add(e.getKey(), e.getValue()); return o; }

	/** Two made-up pictures and a sticker for the chat. */
	private static void chatFiles() {
		try {
			int n = 128;
			var owl = new java.awt.image.BufferedImage(n, n, java.awt.image.BufferedImage.TYPE_INT_ARGB);
			for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
				double d = Math.hypot(x - 64, (y - 68) * 0.95), e = Math.min(Math.hypot(x - 44, y - 54), Math.hypot(x - 84, y - 54));
				boolean ear = y < 40 && y > 8 && (Math.abs(x - 30) < (y - 8) * 0.6 || Math.abs(x - 98) < (y - 8) * 0.6);
				int c = e < 8 ? 0xFF16161C : e < 19 ? 0xFFFFE08A : Math.abs(x - 64) < 7 - Math.abs(y - 72) * 0.6 ? 0xFFFF9A3C : d < 54 ? y > 84 ? 0xFFD9B48A : 0xFF8A5F3C : ear ? 0xFF6B472B : 0;
				owl.setRGB(x, y, c);
			}
			Path d = dev.luca.deflink.config.Config.dataDir();
			Files.createDirectories(d.resolve("files"));
			Files.createDirectories(d.resolve("images"));
			javax.imageio.ImageIO.write(owl, "png", d.resolve("files").resolve("00000000000000f1").toFile());
			var im = new java.awt.image.BufferedImage(640, 360, java.awt.image.BufferedImage.TYPE_INT_RGB);
			for (int y = 0; y < 360; y++) for (int x = 0; x < 640; x++) {
				double hill = 220 + 40 * Math.sin(x / 70.0) + 14 * Math.sin(x / 19.0), sun = Math.hypot(x - 470, y - 120);
				im.setRGB(x, y, y > hill ? y > hill + 40 ? 0x7A3E22 : 0xB8623A : sun < 34 ? 0xFFF2C0 : (255 - y / 4) << 16 | (150 + y / 5) << 8 | 110 + y / 4);
			}
			javax.imageio.ImageIO.write(im, "png", d.resolve("images").resolve("00000000-0000-4000-8000-000000000001.png").toFile());
		} catch (Exception e) { DeflinkClient.LOGGER.warn("sample chat pictures", e); }
	}

	/** Their live info. */
	public static void mates() {
		TeamStore ts = TeamStore.get();
		for (String[] m : new String[][]{{A, "14"}, {B, "6"}}) {
			JsonObject s = new JsonObject();
			s.addProperty("t", "state"); s.addProperty("from", m[0]);
			s.addProperty("hp", Integer.parseInt(m[1])); s.addProperty("max", 20); s.addProperty("food", 17);
			JsonArray armor = new JsonArray();
			armor.add(item("minecraft:netherite_helmet", 1, 120)); armor.add(item("minecraft:diamond_chestplate", 1, 400));
			armor.add(item("minecraft:netherite_leggings", 1, 30)); armor.add(item("minecraft:diamond_boots", 1, 0));
			s.add("armor", armor);
			s.add("off", item("minecraft:totem_of_undying", 1, 0));
			JsonObject cnt = new JsonObject();
			cnt.addProperty("totem", 3); cnt.addProperty("cart", 2); cnt.addProperty("pearl", 12); cnt.addProperty("gapple", 8); cnt.addProperty("crystal", 0);
			s.add("cnt", cnt);
			JsonArray inv = new JsonArray();
			String[] items = {"minecraft:netherite_sword", "minecraft:bow", "minecraft:ender_pearl", "minecraft:golden_apple", "minecraft:cobblestone", "minecraft:water_bucket"};
			for (int i = 0; i < 36; i++) inv.add(i < items.length ? item(items[i], i == 2 ? 12 : 1, 0) : new JsonObject());
			s.add("inv", inv);
			JsonArray pos = new JsonArray(); if (MinecraftClient.getInstance().world != null) { pos.add(m[0].equals(A) ? 2.5 : -3.5); pos.add(201); pos.add(m[0].equals(A) ? 6.5 : 8.5); } else { pos.add(120.5); pos.add(64); pos.add(-340.5); }
			s.add("pos", pos);
			s.addProperty("ms", m[0].equals(A) ? 45 : 190);
			s.addProperty("st", m[0].equals(A) ? "Building" : "Don't disturb");
			s.addProperty("dim", "minecraft:overworld");
			s.addProperty("srv", dev.luca.deflink.team.StateSender.currentServer(MinecraftClient.getInstance()));
			ts.handle(s);
		}
	}

	/** A bot game where white has a pawn ready to promote, and the "promote to" picker open. */
	private static void chessGame(boolean picker) {
		Chess.newGame("bot", "Villager (1200)", true, 5);
		Chess.Game g = Chess.game;
		java.util.Arrays.fill(g.b, 0);
		g.b[60] = 6; g.b[4 + 8] = 1;                       // white king e1, pawn e7
		g.b[0] = -6; g.b[7] = -4; g.b[17] = -1; g.b[22] = -1; // black king a8, rook h8, pawns
		g.b[50] = 1; g.b[51] = 1; g.b[45] = 2;
		g.wK = g.wQ = g.bK = g.bQ = false;
		g.moves.addAll(List.of("e4", "d5", "exd5", "Nf6", "Nc3", "Bg4", "Be2", "Bxe2", "Qxe2", "Qxd5", "Nxd5", "Nxd5", "O-O", "Nf4",
				"Qe5", "Nd3", "cxd3", "Rd8", "Qxe7+", "Bxe7", "d4", "Rxd4", "Nf3", "Rd7", "e5", "Kb8", "e6", "Ka8", "exd7", "Bf6"));
		g.whiteMs = 214_000; g.blackMs = 187_000;
		Chess.promoMove = picker ? 12 * 64 + 4 : -1;
	}

	private static void chatShots(List<Shot> s, String sz) {
		for (String w : new String[]{"up", "menu", "plus", "stickers", "react", "pins", "plans", "answer"})
			s.add(new Shot("chat_" + w + sz, () -> { MinecraftClient.getInstance().setScreen(DeflinkScreen.open(false, DeflinkScreen.Tab.CHATS)); DeflinkScreen.previewChat("none"); DeflinkScreen.previewChat(w); }));
		for (String w : new String[]{"poll", "event", "settings", "sticker", "board"})
			s.add(new Shot("chat_" + w + sz, () -> { DeflinkScreen.previewChat("none"); MinecraftClient.getInstance().setScreen(DeflinkScreen.chatWindow(w)); }));
		s.add(new Shot("scale_back" + sz, () -> MinecraftClient.getInstance().setScreen(null)));
	}

	private static List<Shot> plan() {
		List<Shot> l = everything();
		String only = System.getenv("DEFLINK_SHOTS"); // only the ones with this in their name
		if (only != null) l.removeIf(x -> !x.name.startsWith("scale") && !x.name.matches(only));
		return l;
	}

	private static List<Shot> everything() {
		List<Shot> s = new ArrayList<>();
		for (int scale : new int[]{4, 3, 2}) {
			String sz = "_gui" + scale;
			s.add(new Shot("scale" + sz, () -> { MinecraftClient mc = MinecraftClient.getInstance(); mc.options.getGuiScale().setValue(scale); mc.onResolutionChanged(); }));
			for (DeflinkScreen.Tab tab : new DeflinkScreen.Tab[]{DeflinkScreen.Tab.HOME, DeflinkScreen.Tab.PROJECTS, DeflinkScreen.Tab.ALBUM, DeflinkScreen.Tab.NOTES, DeflinkScreen.Tab.AWARDS, DeflinkScreen.Tab.CHATS, DeflinkScreen.Tab.TEAM, DeflinkScreen.Tab.HOST, DeflinkScreen.Tab.ALERTS})
				s.add(new Shot("team_" + tab.name().toLowerCase() + sz, () -> MinecraftClient.getInstance().setScreen(DeflinkScreen.open(false, tab))));
			s.add(new Shot("games_lobby" + sz, () -> { Games.reset(); MinecraftClient.getInstance().setScreen(DeflinkScreen.open(false, DeflinkScreen.Tab.GAMES)); }));
			s.add(new Shot("games_waiting" + sz, () -> { Games.open("poker"); Games.addBot(); Games.addBot(); Games.addBot(); Games.addBot(); MinecraftClient.getInstance().setScreen(DeflinkScreen.open(false, DeflinkScreen.Tab.GAMES)); }));
			s.add(new Shot("games_poker" + sz, () -> { Games.start(); MinecraftClient.getInstance().setScreen(DeflinkScreen.open(false, DeflinkScreen.Tab.GAMES)); }));
			s.add(new Shot("games_checkers" + sz, () -> { Games.open("checkers"); Games.addBot(); Games.start(); MinecraftClient.getInstance().setScreen(DeflinkScreen.open(false, DeflinkScreen.Tab.GAMES)); }));
			s.add(new Shot("games_ships" + sz, () -> { Games.open("battleship"); Games.addBot(); Games.start(); MinecraftClient.getInstance().setScreen(DeflinkScreen.open(false, DeflinkScreen.Tab.GAMES)); }));
			s.add(new Shot("games_battle" + sz, () -> {
				JsonObject a = new JsonObject();
				JsonArray f = new JsonArray();
				for (int v : dev.luca.deflink.team.games.Battleship.random(new java.util.Random(3))) f.add(v);
				a.add("ships", f);
				Games.act(a);
				for (int i = 0; i < 40; i++) { JsonObject o = new JsonObject(); o.addProperty("at", (i * 37) % 100); Games.act(o); }
				MinecraftClient.getInstance().setScreen(DeflinkScreen.open(false, DeflinkScreen.Tab.GAMES));
			}));
			s.add(new Shot("chess_lobby" + sz, () -> { Chess.game = null; Chess.invites.put(A, 5); MinecraftClient.getInstance().setScreen(DeflinkScreen.open(false, DeflinkScreen.Tab.CHESS)); }));
			s.add(new Shot("chess_game" + sz, () -> { chessGame(false); MinecraftClient.getInstance().setScreen(DeflinkScreen.open(false, DeflinkScreen.Tab.CHESS)); }));
			s.add(new Shot("chess_promote" + sz, () -> { chessGame(true); MinecraftClient.getInstance().setScreen(DeflinkScreen.open(false, DeflinkScreen.Tab.CHESS)); }));
			for (DeflinkScreen.Page p : DeflinkScreen.Page.values()) {
				boolean vis = p == DeflinkScreen.Page.COMPASS || p == DeflinkScreen.Page.SHIELD || p == DeflinkScreen.Page.SOUNDS;
				s.add(new Shot((vis ? "looks_" : "settings_") + p.name().toLowerCase() + sz, () -> {
					DeflinkScreen.previewPage(p, vis);
					MinecraftClient.getInstance().setScreen(DeflinkScreen.open(vis, vis ? DeflinkScreen.Tab.LOOKS : DeflinkScreen.Tab.SETTINGS));
				}));
			}
			for (DeflinkScreen.Tab tab : new DeflinkScreen.Tab[]{DeflinkScreen.Tab.WARDROBE, DeflinkScreen.Tab.EMOTES, DeflinkScreen.Tab.BROWSER})
				s.add(new Shot("visuals_" + tab.name().toLowerCase() + sz, () -> MinecraftClient.getInstance().setScreen(DeflinkScreen.open(true, tab))));
			s.add(new Shot("wardrobe_head" + sz, () -> { DeflinkScreen.previewWardrobe(dev.luca.deflink.cosmetics.Catalog.Slot.HEAD); MinecraftClient.getInstance().setScreen(DeflinkScreen.open(true, DeflinkScreen.Tab.WARDROBE)); }));
			s.add(new Shot("wardrobe_body" + sz, () -> { DeflinkScreen.previewWardrobe(dev.luca.deflink.cosmetics.Catalog.Slot.BODY); MinecraftClient.getInstance().setScreen(DeflinkScreen.open(true, DeflinkScreen.Tab.WARDROBE)); }));
			chatShots(s, sz);
			s.add(new Shot("team_windows" + sz, () -> MinecraftClient.getInstance().setScreen(DeflinkScreen.open(false, DeflinkScreen.Tab.WINDOWS))));
			s.add(new Shot("search" + sz, () -> { DeflinkScreen.previewSearch = "wing"; MinecraftClient.getInstance().setScreen(DeflinkScreen.open(false, DeflinkScreen.Tab.CHATS)); }));
			s.add(new Shot("team_list" + sz, () -> MinecraftClient.getInstance().setScreen(new dev.luca.deflink.ui.TeamListScreen(null))));
			s.add(new Shot("colour_picker" + sz, () -> MinecraftClient.getInstance().setScreen(new dev.luca.deflink.ui.ColorPickerScreen(null, "Main colour", 0x44AAFF, c -> {}))));
			s.add(new Shot("search_off" + sz, () -> { DeflinkScreen.previewSearch = null; MinecraftClient.getInstance().setScreen(DeflinkScreen.open(false, DeflinkScreen.Tab.TEAM)); }));
			s.add(new Shot("ask_control" + sz, () -> {
				TeamStore ts = TeamStore.get();
				ts.ask("Mira wants to control you", "They can move, click and type in your game. Press Esc any time to take it back.", "minecraft:lead",
						"Give control", "No", () -> {}, () -> {});
				MinecraftClient.getInstance().setScreen(new AskScreen(ts.toasts.get(ts.toasts.size() - 1)));
			}));
			s.add(new Shot("ask_chess" + sz, () -> {
				TeamStore ts = TeamStore.get();
				ts.ask("Kestrel wants to play chess", "5 minutes each. You can also answer later in Deflink > Chess.", "minecraft:clock", "Play", "Not now", () -> {}, null);
				MinecraftClient.getInstance().setScreen(new AskScreen(ts.toasts.get(ts.toasts.size() - 1)));
			}));
		}
		for (String th : java.util.Arrays.stream(dev.luca.deflink.ui.Theme.ALL).map(dev.luca.deflink.ui.Theme.Look::id).toArray(String[]::new))
			s.add(new Shot("theme_" + th, () -> { Games.reset(); dev.luca.deflink.config.Config.get().theme = th; MinecraftClient.getInstance().setScreen(DeflinkScreen.open(false, DeflinkScreen.Tab.HOME)); }));
		s.add(new Shot("scale_theme", () -> dev.luca.deflink.config.Config.get().theme = "auto"));
		s.add(new Shot("soundboard", () -> MinecraftClient.getInstance().setScreen(new dev.luca.deflink.ui.SoundboardScreen(null))));
		s.add(new Shot("status", () -> MinecraftClient.getInstance().setScreen(new dev.luca.deflink.ui.StatusScreen(null))));
		s.add(new Shot("stats", () -> {
			TeamStore ts = TeamStore.get();
			ts.stats.put(A, json("{\"kills\":31,\"deaths\":14,\"pops\":6,\"c_lava\":11,\"c_mob\":2}"));
			ts.stats.put(B, json("{\"kills\":9,\"deaths\":27,\"pops\":2,\"c_boom\":5,\"c_fall\":4}"));
			ts.stats.put(ts.myUuid(), json("{\"kills\":11,\"deaths\":2,\"pops\":4,\"c_void\":2}"));
			MinecraftClient.getInstance().setScreen(new dev.luca.deflink.ui.StatsScreen(null));
		}));
		s.add(new Shot("team_style", () -> MinecraftClient.getInstance().setScreen(new dev.luca.deflink.ui.TeamStyleScreen(null))));
		// the smallest screen Minecraft makes on "Auto" (427x240): where buttons and text collide first
		s.add(new Shot("scale_small", () -> {
			MinecraftClient mc = MinecraftClient.getInstance();
			mc.getWindow().setWindowedSize(1708, 960);
			mc.options.getGuiScale().setValue(4);
			mc.onResolutionChanged();
		}));
		for (DeflinkScreen.Tab tab : new DeflinkScreen.Tab[]{DeflinkScreen.Tab.HOME, DeflinkScreen.Tab.PROJECTS, DeflinkScreen.Tab.ALBUM, DeflinkScreen.Tab.NOTES, DeflinkScreen.Tab.AWARDS, DeflinkScreen.Tab.GAMES, DeflinkScreen.Tab.CHATS, DeflinkScreen.Tab.TEAM, DeflinkScreen.Tab.HOST})
			s.add(new Shot("team_" + tab.name().toLowerCase() + "_small", () -> MinecraftClient.getInstance().setScreen(DeflinkScreen.open(false, tab))));
		chatShots(s, "_small");
		s.add(new Shot("chess_lobby_small", () -> { Chess.game = null; Chess.invites.put(A, 5); MinecraftClient.getInstance().setScreen(DeflinkScreen.open(false, DeflinkScreen.Tab.CHESS)); }));
		s.add(new Shot("chess_game_small", () -> { chessGame(false); MinecraftClient.getInstance().setScreen(DeflinkScreen.open(false, DeflinkScreen.Tab.CHESS)); }));
		s.add(new Shot("chess_promote_small", () -> { chessGame(true); MinecraftClient.getInstance().setScreen(DeflinkScreen.open(false, DeflinkScreen.Tab.CHESS)); }));
		s.add(new Shot("settings_above_small", () -> { DeflinkScreen.previewPage(DeflinkScreen.Page.ABOVE, false); MinecraftClient.getInstance().setScreen(DeflinkScreen.open(false, DeflinkScreen.Tab.SETTINGS)); }));
		s.add(new Shot("settings_privacy_small", () -> { DeflinkScreen.previewPage(DeflinkScreen.Page.PRIVACY, false); MinecraftClient.getInstance().setScreen(DeflinkScreen.open(false, DeflinkScreen.Tab.SETTINGS)); }));
		s.add(new Shot("visuals_emotes_small", () -> MinecraftClient.getInstance().setScreen(DeflinkScreen.open(true, DeflinkScreen.Tab.EMOTES))));
		return s;
	}

	static void tick(MinecraftClient mc) {
		if (t < 0) {
			wait++;
			if (wait % 100 == 0) DeflinkClient.LOGGER.info("SHOT waiting, screen = {}", mc.currentScreen == null ? "none" : mc.currentScreen.getClass().getSimpleName());
			if (!(mc.currentScreen instanceof TitleScreen) && wait < 400) return;
			DeflinkClient.LOGGER.info("SHOT starting on {}", mc.currentScreen == null ? "none" : mc.currentScreen.getClass().getSimpleName());
			t = 0;
			DeflinkScreen.previewTeam = true;
			dev.luca.deflink.config.Config.get().animations = 0; // still pictures
			try {
				fill();
			} catch (Throwable e) {
				DeflinkClient.LOGGER.error("SHOT sample team failed", e);
			}
			shots = plan();
		}
		t++;
		if (step < shots.size() && t == 40 + step * 16) {
			try {
				shots.get(step).open.run();
			} catch (Throwable e) {
				DeflinkClient.LOGGER.error("SHOT could not open {}", shots.get(step).name, e);
			}
		}
		if (step < shots.size() && t == 51 + step * 16) {
			String name = shots.get(step).name;
			if (!name.startsWith("scale")) {
				ScreenshotRecorder.takeScreenshot(mc.getFramebuffer(), img -> {
					try (img) {
						Path dir = mc.runDirectory.toPath().resolve("deflink-shots");
						Files.createDirectories(dir);
						img.writeTo(dir.resolve(name + ".png"));
						DeflinkClient.LOGGER.info("SHOT saved {}", name);
					} catch (Exception e) {
						DeflinkClient.LOGGER.error("SHOT failed", e);
					}
				});
			}
			step++;
		}
		if (shots != null && step >= shots.size() && t > 55 + shots.size() * 16 + 20) {
			DeflinkClient.LOGGER.info("SHOTS DONE");
			mc.scheduleStop();
		}
	}
}
