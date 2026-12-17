package dev.luca.deflink;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.luca.deflink.team.Chess;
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
final class Shots {
	private Shots() {}

	private record Shot(String name, Runnable open) {}

	private static List<Shot> shots;
	private static int t = -1, step = 0, wait = 0;
	private static final String A = "a1b2c3d4e5f60718293a4b5c6d7e8f90", B = "0f1e2d3c4b5a69788796a5b4c3d2e1f0", C = "11223344556677889900aabbccddeeff";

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

	private static void fill() {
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
		hist.add(chat("1", A, "Mira", "base is at the mesa, bring torches", 600_000));
		hist.add(chat("2", B, "Kestrel", "on my way, got 3 totems", 420_000));
		hist.add(chat("3", me, "You", "nice. anyone need pearls?", 300_000));
		hist.add(chat("4", A, "Mira", "me! 4 please", 120_000));
		w.add("history", hist);
		ts.handle(w);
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
			JsonArray pos = new JsonArray(); pos.add(120.5); pos.add(64); pos.add(-340.5);
			s.add("pos", pos);
			s.addProperty("dim", "minecraft:overworld");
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

	private static List<Shot> plan() {
		List<Shot> s = new ArrayList<>();
		for (int scale : new int[]{4, 3, 2}) {
			String sz = "_gui" + scale;
			s.add(new Shot("scale" + sz, () -> { MinecraftClient mc = MinecraftClient.getInstance(); mc.options.getGuiScale().setValue(scale); mc.onResolutionChanged(); }));
			for (DeflinkScreen.Tab tab : new DeflinkScreen.Tab[]{DeflinkScreen.Tab.CHATS, DeflinkScreen.Tab.TEAM, DeflinkScreen.Tab.HOST, DeflinkScreen.Tab.ALERTS})
				s.add(new Shot("team_" + tab.name().toLowerCase() + sz, () -> MinecraftClient.getInstance().setScreen(DeflinkScreen.open(false, tab))));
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
		s.add(new Shot("soundboard", () -> MinecraftClient.getInstance().setScreen(new dev.luca.deflink.ui.SoundboardScreen(null))));
		s.add(new Shot("team_style", () -> MinecraftClient.getInstance().setScreen(new dev.luca.deflink.ui.TeamStyleScreen(null))));
		// the smallest screen Minecraft makes on "Auto" (427x240): where buttons and text collide first
		s.add(new Shot("scale_small", () -> {
			MinecraftClient mc = MinecraftClient.getInstance();
			mc.getWindow().setWindowedSize(1708, 960);
			mc.options.getGuiScale().setValue(4);
			mc.onResolutionChanged();
		}));
		for (DeflinkScreen.Tab tab : new DeflinkScreen.Tab[]{DeflinkScreen.Tab.CHATS, DeflinkScreen.Tab.TEAM, DeflinkScreen.Tab.HOST})
			s.add(new Shot("team_" + tab.name().toLowerCase() + "_small", () -> MinecraftClient.getInstance().setScreen(DeflinkScreen.open(false, tab))));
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
			try {
				fill();
			} catch (Throwable e) {
				DeflinkClient.LOGGER.error("SHOT sample team failed", e);
			}
			shots = plan();
		}
		t++;
		if (step < shots.size() && t == 40 + step * 30) {
			try {
				shots.get(step).open.run();
			} catch (Throwable e) {
				DeflinkClient.LOGGER.error("SHOT could not open {}", shots.get(step).name, e);
			}
		}
		if (step < shots.size() && t == 55 + step * 30) {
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
		if (shots != null && step >= shots.size() && t > 55 + shots.size() * 30 + 20) {
			DeflinkClient.LOGGER.info("SHOTS DONE");
			mc.scheduleStop();
		}
	}
}
