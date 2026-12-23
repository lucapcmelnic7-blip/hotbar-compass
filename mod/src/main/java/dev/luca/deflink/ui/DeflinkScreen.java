package dev.luca.deflink.ui;

import static dev.luca.deflink.ui.Theme.ACC;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.hud.Project;
import dev.luca.deflink.hud.TeamHud;
import dev.luca.deflink.marks.MarkStyle;
import dev.luca.deflink.net.HostServer;
import dev.luca.deflink.net.Link;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.sound.CustomSounds;
import dev.luca.deflink.team.Chess;
import dev.luca.deflink.team.Events;
import dev.luca.deflink.team.Images;
import dev.luca.deflink.team.MateState;
import dev.luca.deflink.cosmetics.CapeTextures;
import dev.luca.deflink.cosmetics.Catalog;
import dev.luca.deflink.cosmetics.CosmeticModel;
import dev.luca.deflink.cosmetics.Cosmetics;
import dev.luca.deflink.cosmetics.Profile;
import dev.luca.deflink.team.TeamActions;
import dev.luca.deflink.team.TeamStore;
import dev.luca.deflink.team.Voice;
import dev.luca.deflink.team.Warnings;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.option.KeybindsScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.Function;
import java.util.function.Supplier;

/** The Deflink menu (J): Chats, Team, Chess, Host, Alerts, Settings. */
public class DeflinkScreen extends Screen {
	public enum Tab { HOME, CHATS, TEAM, PROJECTS, PLANS, GAMES, ALBUM, NOTES, AWARDS, BROWSER, WARDROBE, EMOTES, ALERTS, SETTINGS, HOST, CHESS, LOOKS, PVP }

	/** What's on the rail on the left, in groups. */
	private static final Tab[][] RAIL = {{Tab.HOME, Tab.CHATS, Tab.TEAM}, {Tab.PROJECTS, Tab.PLANS, Tab.GAMES, Tab.ALBUM, Tab.NOTES, Tab.AWARDS, Tab.PVP}, {Tab.BROWSER, Tab.WARDROBE, Tab.EMOTES}, {Tab.ALERTS, Tab.SETTINGS, Tab.HOST}};

	/** Open the menu on a given tab (e.g. the emotes key). */
	public static DeflinkScreen open(boolean falseSection, Tab t) {
		DeflinkScreen s = new DeflinkScreen();
		tab = t == Tab.LOOKS ? Tab.SETTINGS : t;
		return s;
	}

	private static final java.util.Map<Tab, View> VIEWS = new java.util.EnumMap<>(Tab.class);

	private static View view(Tab t) {
		return switch (t) {
			case HOME -> VIEWS.computeIfAbsent(t, k -> new HomeView());
			case PROJECTS -> VIEWS.computeIfAbsent(t, k -> new ProjectsView());
			case PLANS -> VIEWS.computeIfAbsent(t, k -> new PlansView());
			case ALBUM -> VIEWS.computeIfAbsent(t, k -> new AlbumView());
			case GAMES -> VIEWS.computeIfAbsent(t, k -> new GamesView());
			case NOTES -> VIEWS.computeIfAbsent(t, k -> new NotesView());
			case AWARDS -> VIEWS.computeIfAbsent(t, k -> new AwardsView());
			case PVP -> VIEWS.computeIfAbsent(t, k -> new FightsView());
			default -> null;
		};
	}

	static String tabName(Tab t) {
		return switch (t) {
			case HOME -> "Home"; case CHATS -> "Chats"; case TEAM -> "Team"; case PROJECTS -> "Projects"; case PLANS -> "Plans"; case GAMES -> "Games";
			case ALBUM -> "Album"; case NOTES -> "Voice notes"; case AWARDS -> "Awards"; case BROWSER -> "Browser"; case WARDROBE -> "Wardrobe"; case EMOTES -> "Emotes";
			case ALERTS -> "Alerts"; case SETTINGS, LOOKS -> "Settings"; case HOST -> inTeam() ? "Members" : "Join a team"; case CHESS -> "Chess"; case PVP -> "PvP";
		};
	}

	/** Things waiting on a tab (the little number on its icon). */
	private int badge(Tab t) {
		TeamStore ts = ts();
		return switch (t) {
			case CHATS -> { int n = 0; for (int v : ts.unread.values()) n += v; yield n; }
			case PLANS -> { int n = 0; long now = System.currentTimeMillis(); for (var d : dev.luca.deflink.team.Docs.of("poll")) { long at = dev.luca.deflink.team.Polls.at(d); if (dev.luca.deflink.team.Polls.myVote(d) < 0 && (at > 0 ? at > now : now - d.time() < 3L * 86_400_000)) n++; } yield n; }
			case NOTES -> { int n = 0; for (var d : dev.luca.deflink.team.Docs.of("note")) if (!dev.luca.deflink.team.VoiceNotes.heard(d)) n++; yield n; }
			case GAMES -> { var v = dev.luca.deflink.team.games.Games.view; yield v != null && v.on && v.seat >= 0 && v.turn == v.seat ? 1 : Chess.invites.size(); }
			case HOST -> ts.pendingList.size();
			default -> 0;
		};
	}

	/** Views: switch to a tab / a teammate. */
	void go(Tab t) { tab = t; reopen(); }
	void mate(String uuid) { selectedMate = uuid; tab = Tab.TEAM; reopen(); }
	void area(int x, int y, int w, int h, Runnable r) { areas.add(new Area(x, y, w, h, r, true)); }
	/** The mouse counts on the page (not while search results lie over it). */
	boolean hot(double mx, double my) { return search == null || search.getText().isBlank(); }
	void confirm(String q, String sub, Runnable yes) {
		client.setScreen(new net.minecraft.client.gui.screen.ConfirmScreen(ok -> { if (ok) yes.run(); client.setScreen(this); }, Text.literal(q), Text.literal(sub)));
	}

	public enum Page { LOOK, FRAMES, ABOVE, HUD, COMPASS, MARKS, WHEEL, SHIELD, SOUNDS, PRIVACY, KEYS }

	private static Tab tab = Tab.HOME;
	private static Page page = Page.LOOK;
	private static String selectedMate = null;
	private static String privacyMate = null;
	private static int chatScroll = 0;
	private static String requestItem = "minecraft:totem_of_undying";
	private static int requestCount = 2;
	private static final String[] REQUEST_ITEMS = {"minecraft:totem_of_undying", "minecraft:ender_pearl", "minecraft:golden_apple",
			"minecraft:end_crystal", "minecraft:tnt_minecart", "minecraft:experience_bottle", "minecraft:obsidian", "minecraft:arrow"};
	private static final int[] SWATCHES = {0xC83232, 0xE6822A, 0xF0D23C, 0x46AA50, 0x3C96DC, 0x4650C8, 0x9646C8, 0xE66EAA, 0xF0F0F0, 0x3C3C3C};
	private static final int TXT = 0xFFEBECF0, MUT = Theme.MUT, DIM = Theme.DIM;

	private static final Identifier DEEPSLATE = Identifier.ofVanilla("textures/block/deepslate_tiles.png");
	private static final Identifier COPPER = Identifier.ofVanilla("textures/block/cut_copper.png");
	private static long openedAt = 0;

	private final Screen parent;
	/** The part of the window the open tab draws in. */
	private int px, py, pw, ph;
	/** The whole window, and how wide the rail on the left is. */
	private int fx, fy, fw, fh, rail;
	private static final int HEAD = 30;
	private TextFieldWidget search;
	private int searchSel = 0;
	private TextFieldWidget input;
	private final List<Area> areas = new ArrayList<>();
	private final List<Runnable> drawLater = new ArrayList<>();

	/** quiet: draws its own highlight. */
	private record Area(int x, int y, int w, int h, Runnable action, boolean quiet) {
		Area(int x, int y, int w, int h, Runnable action) { this(x, y, w, h, action, false); }
	}

	public DeflinkScreen() { this(null); }

	public DeflinkScreen(Screen parent) {
		super(Text.literal("Deflink"));
		this.parent = parent;
		if (!(net.minecraft.client.MinecraftClient.getInstance().currentScreen instanceof DeflinkScreen)) {
			openedAt = System.currentTimeMillis();
			if (!inTeam() && tab.ordinal() < Tab.BROWSER.ordinal()) tab = Tab.HOST; // first thing to do: join or create a team
			else if (inTeam() && tab == Tab.HOST) tab = Tab.HOME;
		}
	}

	/** Screenshot test: act as if connected to a team. */
	public static boolean previewTeam = false;

	/** Screenshot test: scroll the open page. */
	static void scrollView(int by) { View v = view(tab); if (v != null) v.scroll = v.scrollTo = by; }

	/** Screenshot test: type this in the search box. */
	public static String previewSearch = null;

	/** Screenshot test: open the wardrobe on a slot. */
	public static void previewWardrobe(Catalog.Slot s) { wardSlot = s; wardSets = false; wardScroll = 0; }

	/** Screenshot test: show a given settings page. */
	public static void previewPage(Page p, boolean falseSide) { page = p; }

	/** In a team = connected, connecting with a code/address, or hosting. */
	private static boolean inTeam() { return previewTeam || TeamActions.inTeam(); }

	@Override
	public boolean shouldPause() { return false; }

	private Config cfg() { return Config.get(); }

	private TeamStore ts() { return TeamStore.get(); }

	void reopen() {
		if (client == null) return;
		// coming back from a yes/no or another screen: show the menu again (it rebuilds itself)
		if (client.currentScreen != this) {
			client.setScreen(this);
			return;
		}
		String q = search == null ? "" : search.getText();
		boolean focused = search != null && search.isFocused();
		clearAndInit();
		if (search != null && !q.isEmpty()) {
			search.setText(q);
			search.setFocused(focused);
			if (focused) setFocused(search);
		}
	}

	// ------------------------------------------------------------------ smooth changes between tabs

	private static Tab shownTab = null;
	private static Page shownPage = null;
	private static long switchedAt = 0;

	private static float ease(float t) {
		t = Math.max(0, Math.min(1, t));
		return 1 - (1 - t) * (1 - t) * (1 - t);
	}

	/** 0 right after switching tab, 1 when the new tab is fully in. */
	private static float switchProgress() { return Theme.moves() ? ease((System.currentTimeMillis() - switchedAt) / 110f) : 1; }

	// ================================================================== init

	@Override
	protected void init() {
		areas.clear();
		Theme.frame();
		// the window takes most of the screen
		// one window, the same size on every page, with the place around it to look at
		fw = Math.min(width - Math.max(20, width / 14), 800);
		fh = Math.min(height - (height < 300 ? 10 : height / 14), 460);
		fx = (width - fw) / 2;
		fy = (height - fh) / 2;
		rail = fw >= 560 ? 98 : 30;
		if (tab == Tab.LOOKS) tab = Tab.SETTINGS;
		// every page starts at the same place, right next to the list, and uses the whole sheet
		pw = fw - rail - 2;
		px = fx + rail + 2;
		py = fy;
		ph = fh;
		if (shownTab != tab || shownPage != page) {
			if (shownTab != tab && view(tab) != null) view(tab).opened();
			if (shownTab != null) {
				switchedAt = System.currentTimeMillis();
			}
			shownTab = tab;
			shownPage = page;
		}
		railItems.clear();
		int n = 0, gaps = RAIL.length - 1;
		for (Tab[] g : RAIL) n += g.length;
		int rh = Math.min(26, (fh - HEAD - 8 - gaps * 7) / n), ry = fy + HEAD + 5;
		for (Tab[] g : RAIL) {
			for (Tab t : g) {
				railItems.add(new int[]{t.ordinal(), ry, rh});
				areas.add(new Area(fx + 2, ry, rail - 2, rh, () -> { tab = t; reopen(); }, true));
				ry += rh;
			}
			ry += 7;
		}
		// search anything: tabs, settings pages, cosmetics, emotes
		int hx = fx + rail, hw = fw - rail, sw = Math.min(150, hw - 210);
		if (sw >= 80) {
			search = new TextFieldWidget(textRenderer, hx + hw - sw - 8, fy + 10, sw, 15, Text.literal("Search"));
			search.setPlaceholder(Text.literal("Search…  (Ctrl+F)"));
			search.setMaxLength(40);
			search.setDrawsBackground(false);
			search.setChangedListener(t -> searchSel = 0);
			addDrawableChild(search);
			if (previewSearch != null) search.setText(previewSearch);
		} else search = null;
		int top = py + 38;
		switch (tab) {
			case CHATS, TEAM, PROJECTS, PLANS, GAMES, ALBUM, NOTES, AWARDS, HOME -> {
				if (!inTeam()) { tab = Tab.HOST; reopen(); return; }
				if (tab == Tab.CHATS) initChats(top); else if (tab == Tab.TEAM) initTeam(top); else view(tab).place(this, px + 8, py + HEAD + 8, pw - 20, ph - HEAD - 16);
			}
			case PVP -> view(tab).place(this, px + 8, py + HEAD + 8, pw - 20, ph - HEAD - 16);
			case CHESS -> initChess(top);
			case HOST -> initHost(top);
			case ALERTS -> initAlerts(top);
			case SETTINGS, LOOKS -> initSettings(top);
			case WARDROBE -> initWardrobe(top);
			case EMOTES -> initEmotes(top);
			case BROWSER -> initBrowser(top);
		}
		baseAreas = areas.size();
	}

	/** Click areas made in init(); anything after these is redrawn (and re-added) every frame. */
	private int baseAreas = 0;
	private final List<int[]> railItems = new ArrayList<>();
	private int chatContent = 0, chatView = 0;

	// ------------------------------------------------------------------ chats

	private void initChats(int top) {
		TeamStore ts = ts();
		ts.unread.remove(ts.openChat);
		int lx = px + 8;
		List<String> chans = new ArrayList<>();
		chans.add("team");
		for (TeamStore.Member m : ts.members.values()) if (!m.uuid.equals(ts.myUuid())) chans.add(m.uuid);
		int y = top;
		for (String ch : chans) {
			int yy = y;
			areas.add(new Area(lx, yy, 104, 22, () -> { ts.openChat = ch; chatScroll = 0; reopen(); }));
			y += 24;
		}
		// team call controls at the bottom of the channel list
		int cb = py + ph - 30;
		if (!Voice.inCall) button(lx, cb, 104, "☎ Join call", () -> { Voice.joinCall(); reopen(); });
		else {
			button(lx, cb, 34, Voice.muted ? "§cMuted" : "Mute", () -> { Voice.toggleMute(); reopen(); });
			button(lx + 35, cb, 34, Voice.deafened ? "§cDeaf" : "Deaf", () -> { Voice.toggleDeafen(); reopen(); });
			button(lx + 70, cb, 34, "§cLeave", () -> { Voice.leaveCall(); reopen(); });
			button(lx, cb - 21, 104, cfg().openMic ? "Open mic: on" : "Push to talk", () -> { cfg().openMic = !cfg().openMic; Config.save(); reopen(); });
			button(lx, cb - 42, 104, "♪ Soundboard", () -> client.setScreen(new SoundboardScreen(this)));
		}
		int mx = px + 120, mw = pw - 128;
		input = new DField(textRenderer, mx, py + ph - 26, mw - 186, 18, Text.literal("Message"));
		input.setMaxLength(256);
		input.setPlaceholder(Text.literal("Message " + (ts.openChat.equals("team") ? "#team" : ts.nameOf(ts.openChat))));
		addDrawableChild(input);
		setInitialFocus(input);
		button(mx + mw - 182, py + ph - 27, 40, "Send", this::sendChat);
		button(mx + mw - 140, py + ph - 27, 34, "3D", () -> {
			dev.luca.deflink.chunk.ChunkShare.share(ts.openChat);
			ts.notice("Shared a 3D view of your chunk");
		});
		button(mx + mw - 104, py + ph - 27, 40, "Shot", () -> { close(); Images.requestShot(ts.openChat); });
		button(mx + mw - 62, py + ph - 27, 62, "Request", () -> { requestOpen = !requestOpen; reopen(); });
		if (requestOpen) {
			int ry = py + ph - 50;
			ItemStack st = itemOf(requestItem);
			button(mx, ry, 100, st.getName().getString(), () -> { requestItem = next(REQUEST_ITEMS, requestItem); reopen(); });
			button(mx + 104, ry, 20, "-", () -> { requestCount = Math.max(1, requestCount - 1); reopen(); });
			button(mx + 128, ry, 30, "x" + requestCount, () -> {});
			button(mx + 162, ry, 20, "+", () -> { requestCount = Math.min(64, requestCount + 1); reopen(); });
			button(mx + 186, ry, 70, "Ask team", () -> { Events.request(requestItem, requestCount); requestOpen = false; reopen(); });
			button(mx + 260, ry, Math.max(40, mw - 262), "Browse...", () -> client.setScreen(new ItemPickerScreen(this, (item, n) -> {
				requestItem = net.minecraft.registry.Registries.ITEM.getId(item).toString();
				requestCount = n;
				Events.request(requestItem, n);
				requestOpen = false;
			})));
		}
	}

	private static boolean requestOpen = false;

	private void sendChat() {
		if (input == null) return;
		String text = input.getText().trim();
		if (text.isEmpty()) return;
		if (!TeamClient.get().isOnline()) { ts().notice("Not connected to your team"); return; }
		ts().sendChat(ts().openChat, "text", text, null);
		input.setText("");
		chatScroll = 0;
	}

	@Override
	public boolean mouseDragged(Click click, double dx, double dy) {
		if (dragging) {
			spin -= (float) dx * 2.5f;
			lastDrag = System.currentTimeMillis();
			return true;
		}
		return super.mouseDragged(click, dx, dy);
	}

	@Override
	public boolean mouseReleased(Click click) {
		if (tab == Tab.BROWSER && browserFocused) {
			double[] pg = toPage(click.x(), click.y());
			if (pg != null) dev.luca.deflink.browser.Web.release(click, pg[0], pg[1]);
		}
		if (dragging && click.button() == 0) { dragging = false; lastDrag = System.currentTimeMillis(); }
		if (tab == Tab.CHESS && click.button() == 1 && rightFrom >= 0) {
			int s = squareAt(click.x(), click.y());
			if (s == rightFrom) { if (!chessMarks.remove(s)) chessMarks.add(s); }
			else if (s >= 0) {
				boolean removed = chessArrows.removeIf(a -> a[0] == rightFrom && a[1] == s);
				if (!removed) chessArrows.add(new int[]{rightFrom, s});
			}
			rightFrom = -1;
			return true;
		}
		return super.mouseReleased(click);
	}

	@Override
	public void mouseMoved(double mouseX, double mouseY) {
		if (tab == Tab.CHESS) hoverSq = squareAt(mouseX, mouseY);
		if (tab == Tab.BROWSER) {
			double[] pg = toPage(mouseX, mouseY);
			if (pg != null) dev.luca.deflink.browser.Web.move(pg[0], pg[1]);
		}
		super.mouseMoved(mouseX, mouseY);
	}

	@Override
	public boolean keyPressed(KeyInput key) {
		if (tab == Tab.BROWSER && urlField != null && urlField.isFocused() && (key.key() == GLFW.GLFW_KEY_ENTER || key.key() == GLFW.GLFW_KEY_KP_ENTER)) {
			browserGo();
			return true;
		}
		if (tab == Tab.BROWSER && browserFocused && !anyTextFocused()) {
			if (key.key() == GLFW.GLFW_KEY_ESCAPE) { browserFocused = false; dev.luca.deflink.browser.Web.focus(false); return true; }
			dev.luca.deflink.browser.Web.key(key, true);
			return true;
		}
		if (view(tab) != null && (search == null || !search.isFocused()) && view(tab).key(key)) return true;
		if (rebinding != null) {
			rebinding.setBoundKey(key.key() == GLFW.GLFW_KEY_ESCAPE ? net.minecraft.client.util.InputUtil.UNKNOWN_KEY
					: net.minecraft.client.util.InputUtil.Type.KEYSYM.createFromCode(key.key()));
			net.minecraft.client.option.KeyBinding.updateKeysByCode();
			client.options.write();
			rebinding = null;
			reopen();
			return true;
		}
		if (search != null) {
			boolean ctrl = (key.modifiers() & GLFW.GLFW_MOD_CONTROL) != 0;
			if (ctrl && key.key() == GLFW.GLFW_KEY_F) {
				setFocused(search);
				search.setFocused(true);
				return true;
			}
			if (search.isFocused()) {
				List<Hit> hits = searchHits();
				switch (key.key()) {
					case GLFW.GLFW_KEY_ESCAPE -> { search.setText(""); search.setFocused(false); setFocused(null); return true; }
					case GLFW.GLFW_KEY_DOWN -> { searchSel = Math.min(hits.size() - 1, searchSel + 1); return true; }
					case GLFW.GLFW_KEY_UP -> { searchSel = Math.max(0, searchSel - 1); return true; }
					case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
						if (!hits.isEmpty()) runHit(hits.get(Math.max(0, Math.min(searchSel, hits.size() - 1))));
						return true;
					}
					default -> {}
				}
			}
		}
		if (tab == Tab.CHESS && Chess.game != null && !anyTextFocused()) {
			switch (key.key()) {
				case GLFW.GLFW_KEY_LEFT -> { Chess.review(-1); return true; }
				case GLFW.GLFW_KEY_RIGHT -> { Chess.review(1); return true; }
				case GLFW.GLFW_KEY_UP -> { Chess.viewPly = 0; return true; }
				case GLFW.GLFW_KEY_DOWN -> { Chess.viewPly = -1; return true; }
				default -> {}
			}
		}
		if (input != null && input.isFocused() && (key.key() == GLFW.GLFW_KEY_ENTER || key.key() == GLFW.GLFW_KEY_KP_ENTER)) {
			sendChat();
			return true;
		}
		if (DeflinkClient.openKey.matchesKey(key) && (input == null || !input.isFocused()) && !anyTextFocused()) {
			close();
			return true;
		}
		return super.keyPressed(key);
	}

	@Override
	public boolean keyReleased(KeyInput key) {
		if (tab == Tab.BROWSER && browserFocused && !anyTextFocused()) { dev.luca.deflink.browser.Web.key(key, false); return true; }
		return super.keyReleased(key);
	}

	@Override
	public boolean charTyped(net.minecraft.client.input.CharInput chr) {
		if (tab == Tab.BROWSER && browserFocused && !anyTextFocused()) { dev.luca.deflink.browser.Web.chr(chr); return true; }
		return super.charTyped(chr);
	}

	private boolean anyTextFocused() {
		return getFocused() instanceof TextFieldWidget tf && tf.isFocused();
	}

	private void renderChats(DrawContext ctx, int mouseX, int mouseY) {
		TeamStore ts = ts();
		int lx = px + 8, top = py + 38;
		well(ctx, lx - 2, top - 2, lx + 106, py + ph - 8);
		int y = top;
		List<String> chans = new ArrayList<>();
		chans.add("team");
		for (TeamStore.Member m : ts.members.values()) if (!m.uuid.equals(ts.myUuid())) chans.add(m.uuid);
		for (String ch : chans) {
			boolean sel = ch.equals(ts.openChat);
			if (sel) { ctx.fill(lx, y, lx + 104, y + 22, dev.luca.deflink.ui.Theme.acc(0x40)); ctx.fill(lx, y, lx + 2, y + 22, ACC); }
			if (ch.equals("team")) {
				ctx.drawItem(new ItemStack(Items.TOTEM_OF_UNDYING), lx + 4, y + 3);
				ctx.drawText(textRenderer, "# team", lx + 24, y + 3, TXT, false);
			} else {
				TeamStore.Member m = ts.members.get(ch);
				TeamHud.head(ctx, ch, lx + 5, y + 4, 12);
				ctx.fill(lx + 14, y + 13, lx + 19, y + 18, 0xFF0E0E10);
				ctx.fill(lx + 15, y + 14, lx + 18, y + 17, m != null && m.online ? 0xFF55FF55 : 0xFF5A5A60);
				ctx.drawText(textRenderer, textRenderer.trimToWidth(m == null ? ch : m.name, 70), lx + 24, y + 3, TXT, false);
				if (Voice.speaking.containsKey(ch)) ctx.drawText(textRenderer, "talking", lx + 24, y + 12, 0xFF55FF55, false);
			}
			List<TeamStore.ChatMsg> l = ts.chats.get(ch);
			if (l != null && !l.isEmpty() && !Voice.speaking.containsKey(ch)) {
				TeamStore.ChatMsg last = l.get(l.size() - 1);
				ctx.drawText(textRenderer, textRenderer.trimToWidth(last.text, 74), lx + 24, y + 12, DIM, false);
			}
			int un = ts.unread.getOrDefault(ch, 0);
			if (un > 0) {
				ctx.fill(lx + 92, y + 3, lx + 102, y + 12, ACC);
				ctx.drawText(textRenderer, String.valueOf(Math.min(un, 9)), lx + 95, y + 4, 0xFF141416, false);
			}
			y += 24;
		}
		// who's in the call
		{
			int cy = py + ph - (Voice.inCall ? 54 : 33);
			List<String[]> inCall = new ArrayList<>();
			if (Voice.inCall) inCall.add(new String[]{ts.myUuid(), Voice.muted ? "1" : "0", Voice.deafened ? "1" : "0"});
			for (var e : Voice.callers.entrySet()) inCall.add(new String[]{e.getKey(), String.valueOf(e.getValue()[0]), String.valueOf(e.getValue()[1])});
			if (!inCall.isEmpty()) {
				cy -= 4 + inCall.size() * 13;
				ctx.fill(lx, cy - 1, lx + 104, cy, 0x30FFFFFF);
				ctx.drawText(textRenderer, "In call", lx + 2, cy - 10, DIM, false);
				for (String[] c : inCall) {
					boolean talk = Voice.speaking.containsKey(c[0]) || (c[0].equals(ts.myUuid()) && Voice.isTalking());
					if (talk) ctx.fill(lx + 2, cy + 1, lx + 14, cy + 13, 0xFF55FF55);
					TeamHud.head(ctx, c[0], lx + 3, cy + 2, 10);
					String nm = c[0].equals(ts.myUuid()) ? "You" : ts.nameOf(c[0]);
					ctx.drawText(textRenderer, textRenderer.trimToWidth(nm, 62), lx + 18, cy + 3, talk ? 0xFF55FF55 : TXT, false);
					String ic = c[2].equals("1") ? "D" : c[1].equals("1") ? "M" : "";
					if (!ic.isEmpty()) ctx.drawText(textRenderer, ic, lx + 96, cy + 3, 0xFFFF5555, false);
					cy += 13;
				}
			} else if (!Voice.inCall) {
				ctx.drawText(textRenderer, "No one in call", lx + 2, cy - 11, DIM, false);
			}
		}
		// messages
		int mx = px + 120, mw = pw - 128, mTop = top - 2, mBottom = py + ph - (requestOpen ? 54 : 32);
		well(ctx, mx - 2, mTop, mx + mw, mBottom);
		List<TeamStore.ChatMsg> msgs = ts.chats.getOrDefault(ts.openChat, List.of());
		ctx.enableScissor(mx, mTop + 1, mx + mw - 2, mBottom - 1);
		int total = 0;
		for (TeamStore.ChatMsg c : msgs) total += messageHeight(c, mw - 30) + 4;
		chatContent = total + 8;
		chatView = mBottom - mTop;
		chatScroll = Math.max(0, Math.min(chatScroll, Math.max(0, chatContent - chatView)));
		List<String> typers = ts.typingIn(ts.openChat);
		int yb = mBottom - 4 + chatScroll - (typers.isEmpty() ? 0 : 11);
		SimpleDateFormat fmt = HHMM;
		long now = System.currentTimeMillis();
		for (int i = msgs.size() - 1; i >= 0 && yb > mTop - 400; i--) {
			TeamStore.ChatMsg c = msgs.get(i);
			int h = messageHeight(c, mw - 30);
			int y0 = yb - h;
			// new messages slide up into place
			int dy = 0;
			if (c.arrived > 0 && now - c.arrived < 220) dy = (int) ((1 - (now - c.arrived) / 220f) * 8);
			if (c.mentionsMe) {
				ctx.fill(mx, y0 - 1 + dy, mx + mw - 3, y0 + h + 1 + dy, dev.luca.deflink.ui.Theme.acc(0x26));
				ctx.fill(mx, y0 - 1 + dy, mx + 2, y0 + h + 1 + dy, ACC);
			}
			drawMessage(ctx, c, mx + 4, y0 + dy, mw - 30, fmt, mouseX, mouseY);
			yb = y0 - 4;
		}
		ctx.disableScissor();
		if (!typers.isEmpty()) {
			String who = typers.size() == 1 ? typers.get(0) + " is typing" : typers.size() == 2 ? typers.get(0) + " and " + typers.get(1) + " are typing" : "Several people are typing";
			int dots = (int) (now / 350 % 4);
			ctx.drawText(textRenderer, who + ".".repeat(dots), mx + 6, mBottom - 12, DIM, false);
		}
		if (msgs.isEmpty()) ctx.drawCenteredTextWithShadow(textRenderer, TeamClient.get().isOnline() ? "No messages yet" : "Not connected. Open the Host tab.", mx + mw / 2, (mTop + mBottom) / 2, MUT);
		String talkKeyName = DeflinkClient.talkKey.getBoundKeyLocalizedText().getString();
		String hint = !Voice.inCall ? "Join the call to talk" : Voice.deafened ? "Deafened" : Voice.muted ? "Muted"
				: cfg().openMic ? "Open mic" : "Hold " + talkKeyName + " to talk";
		if (Voice.isTalking()) ctx.drawText(textRenderer, "● Talking", mx + 4, mTop + 4, 0xFF55FF55, true);
		else if (!Voice.error.isEmpty()) ctx.drawText(textRenderer, Voice.error, mx + 4, mTop + 4, 0xFFFF5555, true);
		else ctx.drawText(textRenderer, hint, mx + mw - 4 - textRenderer.getWidth(hint), mTop + 4, Voice.muted || Voice.deafened ? 0xFFFF7070 : DIM, false);
	}

	/** Wrapped text per message, kept between frames so long chats open and scroll instantly. */
	private record Wrapped(int width, String text, List<OrderedText> lines) {}
	private static final Map<TeamStore.ChatMsg, Wrapped> WRAP = new java.util.WeakHashMap<>();

	private List<OrderedText> lines(TeamStore.ChatMsg c, int w) {
		Wrapped cached = WRAP.get(c);
		if (cached != null && cached.width == w && cached.text == c.text) return cached.lines;
		List<OrderedText> l = textRenderer.wrapLines(Text.literal(c.text), w);
		WRAP.put(c, new Wrapped(w, c.text, l));
		return l;
	}

	private static final SimpleDateFormat HHMM = new SimpleDateFormat("HH:mm", Locale.ROOT);
	private static final Map<String, Identifier> CHUNK_THUMBS = new java.util.HashMap<>();

	/** A small picture of a shared chunk, made once per message. */
	private Identifier chunkThumb(TeamStore.ChatMsg c) {
		Identifier id = CHUNK_THUMBS.get(c.id);
		if (id != null || CHUNK_THUMBS.containsKey(c.id)) return id;
		var grid = dev.luca.deflink.chunk.ChunkShare.decode(c.raw);
		if (grid == null) { CHUNK_THUMBS.put(c.id, null); return null; }
		int w = 280, h = 160;
		int[] px = new dev.luca.deflink.chunk.ChunkView(grid).render(w, h, 35, -32, 1f, 0xFF1A1C22);
		net.minecraft.client.texture.NativeImage img = new net.minecraft.client.texture.NativeImage(w, h, false);
		for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) img.setColorArgb(x, y, px[y * w + x]);
		id = Identifier.of(dev.luca.deflink.DeflinkClient.MOD_ID, "chunkthumb/" + Integer.toHexString(c.id.hashCode()));
		client.getTextureManager().registerTexture(id, new net.minecraft.client.texture.NativeImageBackedTexture(() -> "deflink chunk thumb", img));
		CHUNK_THUMBS.put(c.id, id);
		return id;
	}

	private int messageHeight(TeamStore.ChatMsg c, int w) {
		int h = 10;
		if (c.kind.equals("image")) {
			Images.Loaded img = Images.get(dev.luca.deflink.net.Wire.str(c.raw, "img", ""));
			return h + (img == null ? 10 : Math.min(90, img.h() * 140 / Math.max(1, img.w()))) + 2;
		}
		if (c.kind.equals("request")) return h + 26;
		if (c.kind.equals("chunk")) return h + 82;
		if (c.kind.equals("invite")) return h + 12;
		String link = dev.luca.deflink.team.LinkPreview.find(c.text);
		int card = link != null && !dev.luca.deflink.team.LinkPreview.failed(link) ? 50 : 0;
		return h + lines(c, w).size() * 10 + card;
	}

	private void drawMessage(DrawContext ctx, TeamStore.ChatMsg c, int x, int y, int w, SimpleDateFormat fmt, int mouseX, int mouseY) {
		TeamHud.head(ctx, c.from, x, y, 10);
		int col = nameColor(c.from);
		ctx.drawText(textRenderer, c.name, x + 14, y, col, true);
		ctx.drawText(textRenderer, fmt.format(new Date(c.time)), x + 18 + textRenderer.getWidth(c.name), y, DIM, false);
		int by = y + 10;
		switch (c.kind) {
			case "image" -> {
				Images.Loaded img = Images.get(dev.luca.deflink.net.Wire.str(c.raw, "img", ""));
				if (img == null) ctx.drawText(textRenderer, "[screenshot not received]", x + 14, by, DIM, false);
				else {
					int tw = 140, th = Math.min(90, img.h() * 140 / Math.max(1, img.w()));
					ctx.fill(x + 13, by - 1, x + 15 + tw, by + th + 1, 0xFF000000);
					ctx.drawTexture(RenderPipelines.GUI_TEXTURED, img.id(), x + 14, by, 0f, 0f, tw, th, tw, th);
					String id = dev.luca.deflink.net.Wire.str(c.raw, "img", "");
					areas.add(new Area(x + 14, by, tw, th, () -> Util.getOperatingSystem().open(Config.dataDir().resolve("images").resolve(id + ".png"))));
				}
			}
			case "request" -> {
				ctx.fill(x + 14, by, x + w, by + 24, dev.luca.deflink.ui.Theme.acc(0x30));
				ctx.fill(x + 14, by, x + 16, by + 24, ACC);
				ItemStack st = itemOf(dev.luca.deflink.net.Wire.str(c.raw, "item", ""));
				ctx.drawItem(st, x + 19, by + 4);
				ctx.drawText(textRenderer, c.name + " needs " + dev.luca.deflink.net.Wire.num(c.raw, "count", 1) + " " + st.getName().getString(), x + 38, by + 3, TXT, false);
				TeamStore.Request r = findRequest(c.id);
				String sub = r == null || r.onWay.isEmpty() ? "" : String.join(", ", r.onWay) + " on the way";
				ctx.drawText(textRenderer, sub, x + 38, by + 13, 0xFF55FF55, false);
				if (r != null && !c.from.equals(ts().myUuid()) && !r.dismissed) {
					int bx = x + w - 46;
					fakeButton(ctx, bx, by + 4, 42, 16, "I have", mouseX, mouseY);
					areas.add(new Area(bx, by + 4, 42, 16, () -> { Events.onMyWay(r); reopen(); }));
				}
			}
			case "wheel" -> ctx.drawText(textRenderer, "» " + c.text, x + 14, by, ACC, false);
			case "invite" -> {
				String srv = dev.luca.deflink.net.Wire.str(c.raw, "srv", "");
				String lbl = "⇨ Join " + srv;
				int lw = textRenderer.getWidth(lbl) + 8;
				ctx.fill(x + 14, by - 1, x + 14 + lw, by + 10, 0xFF3A2A20);
				ctx.fill(x + 14, by + 9, x + 14 + lw, by + 10, ACC);
				ctx.drawText(textRenderer, lbl, x + 18, by, 0xFFFFE2CC, false);
				String nm = c.name;
				if (!c.from.equals(ts().myUuid())) areas.add(new Area(x + 14, by - 1, lw, 11, () -> Join.server(this, srv, nm)));
			}
			case "chunk" -> {
				int tw = 140, th = 80;
				Identifier thumb = chunkThumb(c);
				ctx.fill(x + 13, by - 1, x + 15 + tw, by + th + 1, 0xFF000000);
				if (thumb != null) ctx.drawTexture(RenderPipelines.GUI_TEXTURED, thumb, x + 14, by, 0f, 0f, tw, th, tw, th);
				else ctx.drawText(textRenderer, "[3D view can't be read]", x + 18, by + 30, DIM, false);
				ctx.fill(x + 14, by + th - 11, x + 14 + tw, by + th, 0xA0000000);
				ctx.drawText(textRenderer, "3D · " + dev.luca.deflink.net.Wire.str(c.raw, "at", "") + " · click", x + 17, by + th - 10, TXT, false);
				String nm = c.name;
				areas.add(new Area(x + 14, by, tw, th, () -> {
					var grid = dev.luca.deflink.chunk.ChunkShare.decode(c.raw);
					if (grid != null) client.setScreen(new dev.luca.deflink.chunk.ChunkViewScreen(this, grid, nm + "'s chunk"));
				}));
			}
			default -> {
				for (OrderedText line : lines(c, w)) {
					ctx.drawText(textRenderer, line, x + 14, by, TXT, false);
					by += 10;
				}
				String link = dev.luca.deflink.team.LinkPreview.find(c.text);
				if (link != null && !dev.luca.deflink.team.LinkPreview.failed(link)) linkCard(ctx, link, x + 14, by + 2, Math.min(230, w - 14), mouseX, mouseY);
			}
		}
	}

	/** A YouTube / Spotify card: picture, title, channel, and Open. */
	private void linkCard(DrawContext ctx, String url, int x, int y, int w, int mouseX, int mouseY) {
		var info = dev.luca.deflink.team.LinkPreview.get(url);
		int h = 44;
		boolean hover = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
		ctx.fill(x, y, x + w, y + h, hover ? 0xFF2C2C34 : 0xFF232329);
		boolean yt = info == null ? url.contains("you") : info.youtube();
		int brand = yt ? 0xFFFF3030 : 0xFF1ED760;
		ctx.fill(x, y, x + 2, y + h, brand);
		int tx = x + 6;
		if (info == null) {
			int dots = (int) (System.currentTimeMillis() / 300 % 4);
			ctx.drawText(textRenderer, "Loading" + ".".repeat(dots), x + 8, y + 18, DIM, false);
			return;
		}
		if (info.thumb() != null) {
			int th = 36, tw = yt ? 64 : 36;
			// crop to fit the box without stretching
			float srcAspect = info.w() / (float) info.h(), boxAspect = tw / (float) th;
			int sw = info.w(), sh = info.h(), sx = 0, sy = 0;
			if (srcAspect > boxAspect) { sw = Math.round(info.h() * boxAspect); sx = (info.w() - sw) / 2; }
			else { sh = Math.round(info.w() / boxAspect); sy = (info.h() - sh) / 2; }
			ctx.drawTexture(RenderPipelines.GUI_TEXTURED, info.thumb(), x + 6, y + 4, sx, sy, tw, th, sw, sh, info.w(), info.h());
			if (yt) {
				// play badge
				int cx = x + 6 + tw / 2, cy = y + 4 + th / 2;
				ctx.fill(cx - 8, cy - 6, cx + 8, cy + 6, 0xE0FF2020);
				ctx.drawText(textRenderer, "▶", cx - 3, cy - 4, 0xFFFFFFFF, false);
			}
			tx = x + 6 + tw + 6;
		}
		int tw2 = x + w - tx - 4;
		List<OrderedText> tl = textRenderer.wrapLines(Text.literal(info.title()), tw2);
		for (int i = 0; i < Math.min(2, tl.size()); i++) ctx.drawText(textRenderer, tl.get(i), tx, y + 4 + i * 10, TXT, false);
		ctx.drawText(textRenderer, textRenderer.trimToWidth((yt ? "YouTube · " : "Spotify · ") + info.author(), tw2), tx, y + 25, brand, false);
		String open = hover ? "Click to open" : "";
		ctx.drawText(textRenderer, open, tx, y + 35, DIM, false);
		areas.add(new Area(x, y, w, h, () -> Util.getOperatingSystem().open(url)));
	}

	private TeamStore.Request findRequest(String id) {
		for (TeamStore.Request r : ts().requests) if (r.id.equals(id)) return r;
		return null;
	}

	static int nameColor(String uuid) {
		int[] c = {0xFF55FFFF, 0xFFFF55FF, 0xFFFFAA00, 0xFFFFFF55, 0xFF55FF55, 0xFF5555FF, 0xFFFF5555};
		return c[Math.floorMod(uuid.hashCode(), c.length)];
	}

	// ------------------------------------------------------------------ team

	private void initTeam(int top) {
		TeamStore ts = ts();
		List<TeamStore.Member> list = mates();
		// team tools along the bottom of the list
		int tb = py + ph - 26, tw3 = 38;
		button(px + 8, tb, tw3, "Wayp.", () -> client.setScreen(new WaypointsScreen(this)));
		button(px + 8 + tw3 + 1, tb, tw3, "Chest", () -> client.setScreen(new StashScreen(this)));
		button(px + 8 + 2 * (tw3 + 1), tb, tw3, "Stats", () -> client.setScreen(new StatsScreen(this)));
		button(px + 8, tb - 21, 116, "Invite team here", () -> ts.inviteToServer());
		if (selectedMate == null && !list.isEmpty()) selectedMate = list.get(0).uuid;
		int y = top;
		for (TeamStore.Member m : list) {
			int yy = y;
			areas.add(new Area(px + 8, yy, 116, 28, () -> { selectedMate = m.uuid; reopen(); }));
			y += 30;
		}
		if (selectedMate != null && ts.members.containsKey(selectedMate)) {
			int dx = px + 134;
			MateState ms = ts.mates.get(selectedMate);
			int bx = px + pw - 8;
			String uuid = selectedMate;
			button(bx - 50, top, 50, "Chat", () -> { ts.openChat = uuid; tab = Tab.CHATS; reopen(); });
			button(bx - 104, top, 50, "Chess", () -> Chess.invite(uuid, cfg().chessMinutes));
			boolean anytime = ms != null && ms.watchAnytime;
			if (ts.members.get(uuid).online) button(bx - 104, top + 20, 104, anytime || Voice.inCall ? "Watch screen" : "Call + watch", () -> {
				if (!anytime) Voice.joinCall(); // otherwise watching happens in the call
				client.setScreen(new WatchScreen(this, uuid));
			});
			if (ms != null && !ms.server.isEmpty() && !ms.server.equals("Singleplayer")
					&& !ms.server.equalsIgnoreCase(dev.luca.deflink.team.StateSender.currentServer(client))) {
				button(bx - 158, top, 50, "Join", () -> Join.server(this, ms.server, ms.name));
			}
		}
	}

	private List<TeamStore.Member> mates() {
		List<TeamStore.Member> l = new ArrayList<>();
		for (TeamStore.Member m : ts().members.values()) if (!m.uuid.equals(ts().myUuid())) l.add(m);
		l.sort((a, b) -> Boolean.compare(b.online, a.online));
		return l;
	}

	private void renderTeam(DrawContext ctx) {
		TeamStore ts = ts();
		int top = py + 38;
		well(ctx, px + 6, top - 2, px + 126, py + ph - 51);
		int y = top;
		for (TeamStore.Member m : mates()) {
			MateState ms = ts.mates.get(m.uuid);
			boolean sel = m.uuid.equals(selectedMate);
			if (sel) { ctx.fill(px + 8, y, px + 124, y + 28, dev.luca.deflink.ui.Theme.acc(0x40)); ctx.fill(px + 8, y, px + 10, y + 28, ACC); }
			TeamHud.head(ctx, m.uuid, px + 13, y + 4, 14);
			if (!m.online) ctx.fill(px + 13, y + 4, px + 27, y + 18, 0x99141418);
			ctx.fill(px + 24, y + 15, px + 30, y + 21, 0xFF0E0E10);
			ctx.fill(px + 25, y + 16, px + 29, y + 20, m.online ? 0xFF55FF55 : 0xFF5A5A60);
			ctx.drawText(textRenderer, textRenderer.trimToWidth(m.name, 64), px + 33, y + 3, m.online ? TXT : MUT, false);
			if (m.online && ms != null && !ms.hidden.contains("health")) {
				var mtx = ctx.getMatrices();
				mtx.pushMatrix();
				mtx.translate(px + 33, y + 14);
				mtx.scale(0.66f, 0.66f);
				heartsRow(ctx, ms);
				mtx.popMatrix();
				if (ms.totems >= 0) {
					ctx.drawText(textRenderer, String.valueOf(ms.totems), px + 112, y + 10, ms.totems == 0 ? 0xFFFF5555 : TXT, true);
					var m2 = ctx.getMatrices();
					m2.pushMatrix();
					m2.translate(px + 101, y + 9);
					m2.scale(0.6f, 0.6f);
					ctx.drawItem(new ItemStack(Items.TOTEM_OF_UNDYING), 0, 0);
					m2.popMatrix();
				}
			} else if (!m.online) ctx.drawText(textRenderer, "offline", px + 33, y + 14, DIM, false);
			y += 30;
		}
		if (mates().isEmpty()) ctx.drawText(textRenderer, "No teammates yet", px + 12, top + 4, MUT, false);
		if (selectedMate == null || !ts.members.containsKey(selectedMate)) return;
		TeamStore.Member mem = ts.members.get(selectedMate);
		MateState ms = ts.mates.get(selectedMate);
		int dx = px + 134;
		TeamHud.head(ctx, selectedMate, dx, top, 24);
		ctx.drawText(textRenderer, mem.name, dx + 30, top + 2, ACC, true);
		String sub = ms == null ? (mem.online ? "online" : "offline") : (ms.server.isEmpty() ? "" : ms.server) + (ms.dim.isEmpty() ? "" : "  " + prettyDim(ms.dim));
		ctx.drawText(textRenderer, textRenderer.trimToWidth(sub, pw - 330), dx + 30, top + 13, MUT, false);
		int iy = top + 44; // below both rows of buttons (Chess/Chat, Call + watch)
		if (ms == null) { ctx.drawText(textRenderer, "No live info (not playing or not connected)", dx, iy, MUT, false); return; }
		// position / distance
		well(ctx, dx, iy, dx + 150, iy + 20);
		ctx.drawItem(new ItemStack(Items.COMPASS), dx + 2, iy + 2);
		if (ms.pos == null) ctx.drawText(textRenderer, "hidden", dx + 22, iy + 6, DIM, false);
		else if (!ms.showCoords) ctx.drawText(textRenderer, "coords hidden", dx + 22, iy + 6, DIM, false);
		else ctx.drawText(textRenderer, Math.round(ms.pos.x) + "  " + Math.round(ms.pos.y) + "  " + Math.round(ms.pos.z), dx + 22, iy + 6, TXT, false);
		well(ctx, dx + 154, iy, px + pw - 8, iy + 20);
		if (ms.pos != null && client.player != null) {
			Vec3d me = client.player.getEntityPos();
			ctx.drawText(textRenderer, Math.round(ms.pos.distanceTo(me)) + "m", dx + 159, iy + 6, TXT, false);
			ctx.drawText(textRenderer, Project.dir8(Project.bearing(me, ms.pos)), dx + 199, iy + 6, ACC, false);
		}
		int hy = iy + 25;
		if (!ms.hidden.contains("health")) heartsRow(ctx, ms, dx, hy);
		int ex = dx + 96;
		for (MateState.Effect e : ms.effects) {
			Identifier id = Identifier.tryParse(e.id);
			if (id == null || ex > px + pw - 20) continue;
			ctx.drawGuiTexture(RenderPipelines.GUI_TEXTURED, Identifier.of(id.getNamespace(), "mob_effect/" + id.getPath()), ex, hy - 2, 12, 12);
			ex += 14;
		}
		var st = ts.stats.get(selectedMate);
		if (st != null) {
			String s = "K " + dev.luca.deflink.net.Wire.num(st, "kills", 0) + "  D " + dev.luca.deflink.net.Wire.num(st, "deaths", 0) + "  Pops " + dev.luca.deflink.net.Wire.num(st, "pops", 0);
			ctx.drawText(textRenderer, s, px + pw - 10 - textRenderer.getWidth(s), hy, MUT, false);
		}
		// inventory: armor + offhand left, 3 rows main, then hotbar under
		int sy = hy + 14;
		for (int i = 0; i < 4; i++) {
			slot(ctx, dx, sy + i * 18);
			ItemStack a = ms.armor[i];
			if (!a.isEmpty()) { ctx.drawItem(a, dx + 1, sy + i * 18 + 1); ctx.drawStackOverlay(textRenderer, a, dx + 1, sy + i * 18 + 1); }
		}
		slot(ctx, dx + 20, sy + 54);
		if (!ms.offhand.isEmpty()) { ctx.drawItem(ms.offhand, dx + 21, sy + 55); ctx.drawStackOverlay(textRenderer, ms.offhand, dx + 21, sy + 55); }
		int gx = dx + 44;
		if (ms.inventory == null) {
			ctx.drawText(textRenderer, ms.hidden.contains("inventory") ? mem.name + " hides their inventory" : "Waiting for inventory...", gx, sy + 30, MUT, false);
		} else {
			for (int r = 0; r < 4; r++) {
				int yy = r < 3 ? sy + r * 18 : sy + 3 * 18 + 4;
				for (int c = 0; c < 9; c++) {
					int idx = r < 3 ? 9 + r * 9 + c : c;
					slot(ctx, gx + c * 18, yy);
					ItemStack s = ms.inventory.get(idx);
					if (!s.isEmpty()) { ctx.drawItem(s, gx + c * 18 + 1, yy + 1); ctx.drawStackOverlay(textRenderer, s, gx + c * 18 + 1, yy + 1); }
				}
			}
		}
		// with room to spare: what they carry, effects by name, and their week
		int ex2 = gx + 9 * 18 + 14, ew = px + pw - 8 - ex2, ey = hy + 14;
		if (ew > 90) {
			Theme.card(ctx, ex2, ey, ex2 + ew, ey + 78, 0);
			Object[][] cn = {{Items.TOTEM_OF_UNDYING, ms.totems}, {Items.ENDER_PEARL, ms.pearls}, {Items.GOLDEN_APPLE, ms.gapples}, {Items.END_CRYSTAL, ms.crystals}, {Items.TNT_MINECART, ms.carts}, {Items.COOKED_BEEF, ms.food}};
			for (int i = 0; i < cn.length; i++) {
				int v = (Integer) cn[i][1], ix = ex2 + 6 + i % 3 * ((ew - 8) / 3), iy2 = ey + 5 + i / 3 * 18;
				View.item(ctx, new ItemStack((net.minecraft.item.Item) cn[i][0]), ix, iy2, 14);
				ctx.drawText(textRenderer, v < 0 ? "?" : String.valueOf(v), ix + 17, iy2 + 4, v == 0 ? 0xFFFF7070 : TXT, true);
			}
			var aw = dev.luca.deflink.team.Awards.of(selectedMate);
			int ly = ey + 46;
			if (aw != null) { ctx.drawText(textRenderer, textRenderer.trimToWidth("✦ " + aw.title(), ew - 12), ex2 + 6, ly, dev.luca.deflink.team.Awards.color(aw.group()), false); ly += 11; }
			for (MateState.Effect e : ms.effects) {
				if (ly > ey + 66) break;
				Identifier id = Identifier.tryParse(e.id);
				if (id == null) continue;
				String en = Text.translatable("effect." + id.getNamespace() + "." + id.getPath()).getString() + (e.amp > 0 ? " " + (e.amp + 1) : "") + (e.dur > 0 ? "  " + e.dur / 1200 + ":" + String.format(Locale.ROOT, "%02d", e.dur / 20 % 60) : "");
				ctx.drawText(textRenderer, textRenderer.trimToWidth(en, ew - 12), ex2 + 6, ly, MUT, false);
				ly += 10;
			}
		}
		// their week so far
		int wy = sy + 78 + (ms.hidden.isEmpty() ? 4 : 16), ww = px + pw - 8 - dx;
		if (py + ph - wy > 60 && ww > 200) {
			ctx.drawText(textRenderer, mem.name + "'s week", dx, wy, ACC, false);
			wy += 12;
			var who = dev.luca.deflink.team.Docs.week().get("who");
			com.google.gson.JsonObject nums = who != null && who.isJsonObject() && who.getAsJsonObject().get(selectedMate) instanceof com.google.gson.JsonObject o ? o : new com.google.gson.JsonObject();
			int cols = ww >= 420 ? 4 : 3, cw = (ww - (cols - 1) * 4) / cols, k = 0;
			for (String[] r : dev.luca.deflink.team.Awards.RACES) {
				int bx = dx + k % cols * (cw + 4), by2 = wy + k / cols * 24;
				if (by2 + 21 > py + ph - 4) break;
				Theme.card(ctx, bx, by2, bx + cw, by2 + 21, 0);
				View.item(ctx, View.item(r[3]), bx + 4, by2 + 4, 13);
				String num = AwardsView.num(dev.luca.deflink.net.Wire.lng(nums, r[1], 0));
				ctx.drawText(textRenderer, num, bx + 21, by2 + 7, TXT, true);
				int nx = bx + 25 + textRenderer.getWidth(num);
				ctx.drawText(textRenderer, textRenderer.trimToWidth(r[2], bx + cw - 4 - nx), nx, by2 + 7, DIM, false);
				k++;
			}
		}
		if (!ms.hidden.isEmpty()) ctx.drawText(textRenderer, "Hides: " + String.join(", ", ms.hidden), dx, sy + 78, 0xFFFFAA00, false);
	}

	private static String prettyDim(String dim) {
		return switch (dim) {
			case "minecraft:overworld" -> "Overworld";
			case "minecraft:the_nether" -> "Nether";
			case "minecraft:the_end" -> "End";
			default -> dim;
		};
	}

	private void heartsRow(DrawContext ctx, MateState ms) { heartsRow(ctx, ms, 0, 0); }

	private void heartsRow(DrawContext ctx, MateState ms, int x, int y) {
		int total = Math.min(10, Math.max(1, (int) Math.ceil(Math.min(ms.maxHp, 20) / 2)));
		int ihp = (int) Math.ceil(ms.hp);
		for (int i = 0; i < total; i++) {
			int hx = x + i * 8;
			ctx.drawGuiTexture(RenderPipelines.GUI_TEXTURED, Identifier.ofVanilla("hud/heart/container"), hx, y, 9, 9);
			if (ihp >= (i + 1) * 2) ctx.drawGuiTexture(RenderPipelines.GUI_TEXTURED, Identifier.ofVanilla("hud/heart/full"), hx, y, 9, 9);
			else if (ihp == i * 2 + 1) ctx.drawGuiTexture(RenderPipelines.GUI_TEXTURED, Identifier.ofVanilla("hud/heart/half"), hx, y, 9, 9);
		}
	}

	// ------------------------------------------------------------------ chess

	private int boardX, boardY, sq;

	private void initChess(int top) {
		sq = Math.max(10, Math.min(44, Math.min((ph - 50) / 8, (pw - 180) / 8)));
		boardX = px + 10;
		boardY = top;
		int sx = boardX + sq * 8 + 12, sw = px + pw - 8 - sx;
		Chess.Game g = Chess.game;
		if (g != null && g.result == null) {
			button(sx, boardY + sq * 8 - 52, sw / 2 - 2, g.drawOffered ? "Accept draw" : "Draw", Chess::offerDraw);
			button(sx + sw / 2 + 2, boardY + sq * 8 - 52, sw / 2 - 2, "Resign", () -> { Chess.resign(); reopen(); });
		} else if (g != null) {
			// game over: the board and moves stay; only "again" buttons where Draw/Resign were (never over the move list)
			if ("bot".equals(g.opponent)) {
				int elo = g.botElo;
				String name = "Bot";
				for (Object[] b : Chess.BOTS) if ((Integer) b[0] == elo) name = (String) b[1];
				String n2 = name;
				button(sx, boardY + sq * 8 - 52, sw / 2 - 2, "Play again", () -> { Chess.newBot(elo, n2, cfg().chessMinutes); reopen(); });
			}
			button(sx + sw / 2 + 2, boardY + sq * 8 - 52, sw / 2 - 2, "New game", () -> { Chess.game = null; Chess.viewPly = -1; reopen(); });
		} else {
			button(px + pw - 98, py + ph - 26, 90, "‹ All games", () -> { tab = Tab.GAMES; reopen(); });
			int y = boardY + 40;
			// bots by strength, two per row
			int bw2 = (sw - 2) / 2;
			for (int i = 0; i < Chess.BOTS.length; i++) {
				Object[] b = Chess.BOTS[i];
				int elo = (Integer) b[0];
				String name = (String) b[1];
				button(sx + (i % 2) * (bw2 + 2), y + (i / 2) * 21, bw2, "   " + name + " " + elo,
						() -> { Chess.newBot(elo, name, cfg().chessMinutes); reopen(); });
			}
			botButtonsY = y;
			y += 3 * 21 + 2;
			button(sx, y, bw2, cfg().chessMinutes + " min", () -> {
				int[] opts = {1, 3, 5, 10, 15, 30};
				int i = 0;
				while (i < opts.length && opts[i] <= cfg().chessMinutes) i++;
				cfg().chessMinutes = opts[i % opts.length];
				Config.save();
				reopen();
			});
			button(sx + bw2 + 2, y, bw2, cfg().chessClassic ? "Pieces: Classic" : "Pieces: Pixel", () -> {
				cfg().chessClassic = !cfg().chessClassic;
				Config.save();
				reopen();
			});
			y += 23;
			// invites and teammates two to a row, so they all fit on small screens
			List<Object[]> chessBtns = new ArrayList<>();
			for (var e : new ArrayList<>(Chess.invites.entrySet())) {
				String u = e.getKey();
				chessBtns.add(new Object[]{"Accept " + ts().nameOf(u) + " (" + e.getValue() + "m)", (Runnable) () -> { Chess.accept(u); reopen(); }});
			}
			for (TeamStore.Member m : mates())
				if (m.online) chessBtns.add(new Object[]{"Invite " + m.name, (Runnable) () -> Chess.invite(m.uuid, cfg().chessMinutes)});
			for (int i = 0; i < chessBtns.size(); i++) {
				int col = i % 2;
				if (col == 0 && i > 0) y += 22;
				if (y > py + ph - 26) break;
				Object[] b = chessBtns.get(i);
				button(sx + col * (bw2 + 2), y, bw2, textRenderer.trimToWidth((String) b[0], bw2 - 8), (Runnable) b[1]);
			}
		}
		for (int r = 0; r < 8; r++) {
			for (int c = 0; c < 8; c++) {
				int rr = r, cc = c;
				areas.add(new Area(boardX + c * sq, boardY + r * sq, sq, sq, () -> {
					if (Chess.game == null) return;
					int realR = Chess.game.iAmWhite ? rr : 7 - rr, realC = Chess.game.iAmWhite ? cc : 7 - cc;
					Chess.click(realR * 8 + realC);
				}));
			}
		}
	}

	private static final String[][] PIECES = {
			{},
			{"....##....", "...####...", "...####...", "....##....", "...####...", "..######..", ".########."},
			{"...####...", "..######..", ".###.####.", "....#####.", "...######.", "..#######.", ".########."},
			{"....##....", "...####...", "..##.###..", "..######..", "...####...", "..######..", ".########."},
			{".#.##.##.#", ".########.", "..######..", "..######..", "..######..", ".########.", "##########"},
			{"#.#.##.#.#", "##########", ".########.", "..######..", "..######..", ".########.", "##########"},
			{"....##....", "...####...", "....##....", "..######..", "..######..", ".########.", "##########"}};

	private static int botButtonsY;
	private static final List<int[]> chessArrows = new ArrayList<>();
	private static final java.util.Set<Integer> chessMarks = new java.util.HashSet<>();
	private int rightFrom = -1, hoverSq = -1;

	/** Board square under the mouse (real board index), or -1. */
	private int squareAt(double mx, double my) {
		if (mx < boardX || my < boardY || mx >= boardX + sq * 8 || my >= boardY + sq * 8) return -1;
		int c = (int) ((mx - boardX) / sq), r = (int) ((my - boardY) / sq);
		boolean w = Chess.game == null || Chess.game.iAmWhite;
		return (w ? r : 7 - r) * 8 + (w ? c : 7 - c);
	}

	private int[] center(int real, boolean white) {
		int r = real / 8, c = real % 8;
		if (!white) { r = 7 - r; c = 7 - c; }
		return new int[]{boardX + c * sq + sq / 2, boardY + r * sq + sq / 2};
	}

	/**
	 * A thick, see-through arrow from one square to another (like chess.com). Knight moves get an
	 * L-shaped arrow. The shape is filled as one mask, so overlapping parts don't get darker.
	 */
	private void arrow(DrawContext ctx, int from, int to, boolean white) {
		int[] a = center(from, white), b = center(to, white);
		int fr = from / 8, fc = from % 8, tr = to / 8, tc = to % 8;
		int adr = Math.abs(tr - fr), adc = Math.abs(tc - fc);
		boolean knight = (adr == 1 && adc == 2) || (adr == 2 && adc == 1);
		// path points: start, (corner), end
		double[][] pts;
		if (knight) {
			double[] corner = adr == 2 ? new double[]{a[0], b[1]} : new double[]{b[0], a[1]};
			pts = new double[][]{{a[0], a[1]}, corner, {b[0], b[1]}};
		} else pts = new double[][]{{a[0], a[1]}, {b[0], b[1]}};
		double half = Math.max(2, sq * 0.11), head = sq * 0.48, headW = sq * 0.32;
		// shorten the start (begin at the edge of the piece) and the end (where the head starts)
		double[] p0 = pts[0], p1 = pts[1];
		double l0 = Math.hypot(p1[0] - p0[0], p1[1] - p0[1]);
		if (l0 < 1) return;
		double start = knight ? sq * 0.25 : Math.min(sq * 0.3, l0 * 0.3);
		pts[0] = new double[]{p0[0] + (p1[0] - p0[0]) / l0 * start, p0[1] + (p1[1] - p0[1]) / l0 * start};
		double[] e0 = pts[pts.length - 2], e1 = pts[pts.length - 1];
		double le = Math.hypot(e1[0] - e0[0], e1[1] - e0[1]);
		if (le < head + 1) return;
		double ux = (e1[0] - e0[0]) / le, uy = (e1[1] - e0[1]) / le;
		double[] tip = {e1[0] - ux * sq * 0.08, e1[1] - uy * sq * 0.08};
		double[] base = {tip[0] - ux * head, tip[1] - uy * head};
		double[][] segs = new double[pts.length - 1][];
		for (int i = 0; i < pts.length - 1; i++) {
			double[] q1 = i == pts.length - 2 ? base : pts[i + 1];
			segs[i] = new double[]{pts[i][0], pts[i][1], q1[0], q1[1]};
		}
		int minX = boardX, maxX = boardX + sq * 8, minY = boardY, maxY = boardY + sq * 8;
		int col = 0xC8F0A030;
		for (int y = minY; y < maxY; y++) {
			int run = -1;
			for (int x = minX; x <= maxX; x++) {
				boolean in = x < maxX && inArrow(x + 0.5, y + 0.5, segs, half, tip, base, ux, uy, headW, knight);
				if (in && run < 0) run = x;
				else if (!in && run >= 0) { ctx.fill(run, y, x, y + 1, col); run = -1; }
			}
		}
	}

	private static boolean inArrow(double x, double y, double[][] segs, double half, double[] tip, double[] base,
								   double ux, double uy, double headW, boolean roundJoin) {
		for (double[] sgm : segs) {
			double dx = sgm[2] - sgm[0], dy = sgm[3] - sgm[1], l = Math.hypot(dx, dy);
			if (l < 1e-6) continue;
			double vx = dx / l, vy = dy / l;
			double px0 = x - sgm[0], py0 = y - sgm[1];
			double t = px0 * vx + py0 * vy, d = Math.abs(-px0 * vy + py0 * vx);
			// square-ish join at the corner of knight arrows: extend each segment by half its width
			double ext = roundJoin ? half : 0;
			if (t >= -ext && t <= l + 0.5 && d <= half) return true;
		}
		// head triangle
		double px0 = x - base[0], py0 = y - base[1];
		double hl = Math.hypot(tip[0] - base[0], tip[1] - base[1]);
		double t = px0 * ux + py0 * uy, d = Math.abs(-px0 * uy + py0 * ux);
		return t >= 0 && t <= hl && d <= headW * (1 - t / hl);
	}

	private static String lastResultShown;
	private static long resultAt;

	/** "You won" / "You lost" / "Draw" from the game's result text. */
	private static int outcome(Chess.Game g) {
		if (g.result == null || g.result.startsWith("Draw")) return 0;
		boolean whiteWon = g.result.startsWith("White");
		return whiteWon == g.iAmWhite ? 1 : -1;
	}

	/** A big banner over the board when the game ends. */
	private void resultBanner(DrawContext ctx, Chess.Game g) {
		if (g.result == null) { lastResultShown = null; return; }
		if (!g.result.equals(lastResultShown)) {
			lastResultShown = g.result;
			resultAt = System.currentTimeMillis();
			int o = outcome(g);
			if (client != null && client.player != null)
				client.player.playSound(o > 0 ? net.minecraft.sound.SoundEvents.UI_TOAST_CHALLENGE_COMPLETE
						: o < 0 ? net.minecraft.sound.SoundEvents.ENTITY_VILLAGER_NO : net.minecraft.sound.SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 0.7f, 1f);
		}
		float t = Math.min(1f, (System.currentTimeMillis() - resultAt) / 350f);
		float e = 1 - (1 - t) * (1 - t);
		int o = outcome(g);
		String big = o > 0 ? "You won!" : o < 0 ? "You lost" : "Draw";
		int color = o > 0 ? 0xFF55E07A : o < 0 ? 0xFFE05555 : 0xFFE0C055;
		int bw = sq * 8;
		int cy = boardY + sq * 4;
		int h = Math.round(46 * e);
		ctx.fill(boardX, cy - h / 2, boardX + bw, cy + h / 2, 0xD0101014);
		ctx.fill(boardX, cy - h / 2, boardX + bw, cy - h / 2 + 2, color);
		ctx.fill(boardX, cy + h / 2 - 2, boardX + bw, cy + h / 2, color);
		if (t < 0.6f) return;
		var m = ctx.getMatrices();
		m.pushMatrix();
		m.translate(boardX + bw / 2f, cy - 13);
		m.scale(2f, 2f);
		ctx.drawText(textRenderer, big, -textRenderer.getWidth(big) / 2, 0, color, true);
		m.popMatrix();
		String why = g.result;
		ctx.drawText(textRenderer, why, boardX + (bw - textRenderer.getWidth(why)) / 2, cy + 9, MUT, false);
		// a little confetti for a win
		if (o > 0) {
			long now = System.currentTimeMillis();
			java.util.Random r = new java.util.Random(7);
			for (int i = 0; i < 40; i++) {
				float speed = 20 + r.nextInt(40);
				int x = boardX + r.nextInt(bw), y = boardY + (int) (((now - resultAt) / 1000f * speed + r.nextInt(sq * 8)) % (sq * 8));
				int c = net.minecraft.util.math.MathHelper.hsvToRgb(r.nextFloat(), 0.7f, 1f) | 0xFF000000;
				ctx.fill(x, y, x + 2, y + 3, c);
			}
		}
	}

	private void renderChess(DrawContext ctx) {
		Chess.tickClock();
		Chess.Game live = Chess.game;
		Chess.Game g = Chess.shown();
		Identifier light = Identifier.ofVanilla("textures/block/birch_planks.png");
		Identifier dark = Identifier.ofVanilla("textures/block/dark_oak_planks.png");
		ctx.fill(boardX - 3, boardY - 3, boardX + sq * 8 + 3, boardY + sq * 8 + 3, 0xFF000000);
		ctx.fill(boardX - 2, boardY - 2, boardX + sq * 8 + 2, boardY + sq * 8 + 2, 0xFF5A4028);
		List<Integer> legal = g != null && g == live && Chess.selected >= 0 && Chess.myTurn() ? Chess.legal(g) : List.of();
		int checkSq = g != null && g.result == null ? Chess.kingInCheck(g) : -1;
		long since = g == null ? 9999 : System.currentTimeMillis() - g.lastMoveAt;
		boolean sliding = g != null && g.lastTo >= 0 && since < 160;
		for (int r = 0; r < 8; r++) {
			for (int c = 0; c < 8; c++) {
				int x = boardX + c * sq, y = boardY + r * sq;
				ctx.drawTexture(RenderPipelines.GUI_TEXTURED, (r + c) % 2 == 0 ? light : dark, x, y, 0f, 0f, sq, sq, sq, sq);
				if (g == null) continue;
				int real = (g.iAmWhite ? r : 7 - r) * 8 + (g.iAmWhite ? c : 7 - c);
				if (real == g.lastFrom || real == g.lastTo) ctx.fill(x, y, x + sq, y + sq, dev.luca.deflink.ui.Theme.acc(0x50));
				if (real == checkSq) ctx.fill(x, y, x + sq, y + sq, 0x90FF3030);
				if (real == Chess.selected && g == live) ctx.fill(x, y, x + sq, y + sq, 0x7055FFFF);
				if (g == live && (real == live.preFrom || real == live.preTo)) ctx.fill(x, y, x + sq, y + sq, 0x80D04040);
				if (chessMarks.contains(real)) {
					ctx.fill(x, y, x + sq, y + 2, 0xD0E84040); ctx.fill(x, y + sq - 2, x + sq, y + sq, 0xD0E84040);
					ctx.fill(x, y, x + 2, y + sq, 0xD0E84040); ctx.fill(x + sq - 2, y, x + sq, y + sq, 0xD0E84040);
				}
				if (legal.contains(Chess.selected * 64 + real)) ctx.fill(x + sq / 2 - 2, y + sq / 2 - 2, x + sq / 2 + 2, y + sq / 2 + 2, 0xA0000000);
				int p = g.b[real];
				if (p != 0 && !(sliding && real == g.lastTo)) piece(ctx, Math.abs(p), p > 0, x, y);
			}
		}
		if (sliding) {
			// the last move glides from its old square to the new one
			float t = since / 160f;
			t = 1 - (1 - t) * (1 - t);
			int fr = g.lastFrom / 8, fc = g.lastFrom % 8, tr2 = g.lastTo / 8, tc = g.lastTo % 8;
			if (!g.iAmWhite) { fr = 7 - fr; fc = 7 - fc; tr2 = 7 - tr2; tc = 7 - tc; }
			int x = Math.round(boardX + (fc + (tc - fc) * t) * sq), y = Math.round(boardY + (fr + (tr2 - fr) * t) * sq);
			int p = g.b[g.lastTo];
			if (p != 0) piece(ctx, Math.abs(p), p > 0, x, y);
		}
		// arrows drawn with right-drag
		for (int[] a : chessArrows) arrow(ctx, a[0], a[1], g == null || g.iAmWhite);
		if (g != null && rightFrom >= 0 && hoverSq >= 0 && hoverSq != rightFrom) arrow(ctx, rightFrom, hoverSq, g.iAmWhite);
		if (live != null && g == live && Chess.viewPly < 0) resultBanner(ctx, live);
		if (live != null && g == live && Chess.promoMove >= 0) promotionPicker(ctx, live);
		int sx = boardX + sq * 8 + 12, sw = px + pw - 8 - sx;
		if (g == null) {
			ctx.drawText(textRenderer, "Chess", sx, boardY, ACC, true);
			ctx.drawText(textRenderer, sw > 250 ? "Pick a bot (by strength) or invite a teammate." : "Pick a bot or a teammate", sx, boardY + 14, MUT, false);
			ctx.drawText(textRenderer, textRenderer.trimToWidth("Right-drag = arrow · ← → = review", sw), sx, boardY + 26, DIM, false);
			for (int i = 0; i < Chess.BOTS.length; i++) {
				ItemStack icon = itemOf((String) Chess.BOTS[i][2]);
				int bw2 = (sw - 2) / 2;
				ctx.drawItem(icon, sx + (i % 2) * (bw2 + 2) + 3, botButtonsY + (i / 2) * 21 + 2);
			}
			return;
		}
		g = live;
		clock(ctx, sx, boardY, sw, g.opponentName, g.iAmWhite ? g.blackMs : g.whiteMs, g.result == null && g.whiteToMove != g.iAmWhite);
		material(ctx, Chess.shown(), !g.iAmWhite, sx, boardY, sw, g.opponentName);
		clock(ctx, sx, boardY + sq * 8 - 24, sw, "You", g.iAmWhite ? g.whiteMs : g.blackMs, g.result == null && g.whiteToMove == g.iAmWhite);
		material(ctx, Chess.shown(), g.iAmWhite, sx, boardY + sq * 8 - 24, sw, "You");
		well(ctx, sx, boardY + 28, sx + sw, boardY + sq * 8 - 58);
		int my = boardY + 32;
		int fit = Math.max(1, (sq * 8 - 106) / 10); // lines between the top of the box and the "Your move" line
		int firstMove = Math.max(0, ((g.moves.size() + 1) / 2 - fit) * 2);
		for (int i = firstMove; i < g.moves.size(); i += 2) {
			String line = (i / 2 + 1) + ". " + g.moves.get(i) + (i + 1 < g.moves.size() ? "  " + g.moves.get(i + 1) : "");
			ctx.drawText(textRenderer, line, sx + 4, my, TXT, false);
			my += 10;
		}
		if (Chess.viewPly >= 0) ctx.drawText(textRenderer, "Reviewing move " + Chess.viewPly + "  (→ to go back)", sx + 4, boardY + sq * 8 - 72, 0xFFFFD24A, false);
		else if (g.result != null) ctx.drawText(textRenderer, g.result, sx + 4, boardY + sq * 8 - 72, ACC, true);
		else if (Chess.myTurn()) ctx.drawText(textRenderer, "Your move", sx + 4, boardY + sq * 8 - 72, 0xFF55FF55, false);
		else if (g.preFrom >= 0) ctx.drawText(textRenderer, "Premove set (right-click to cancel)", sx + 4, boardY + sq * 8 - 72, 0xFFE07070, false);
	}

	/** "Promote to what?": four pieces over the board; clicking anywhere else cancels the move. */
	private void promotionPicker(DrawContext ctx, Chess.Game g) {
		int to = Chess.promoMove % 64;
		int col = g.iAmWhite ? to % 8 : 7 - to % 8;
		ctx.fill(boardX, boardY, boardX + sq * 8, boardY + sq * 8, 0xA0000000);
		areas.add(new Area(boardX, boardY, sq * 8, sq * 8, Chess::cancelPromotion));
		int cell = Math.max(sq, 24), n = 4, w = cell * n + 10, h = cell + 28;
		int x = Math.max(boardX + 2, Math.min(boardX + sq * 8 - w - 2, boardX + col * sq + sq / 2 - w / 2));
		int y = boardY + sq * 4 - h / 2;
		ctx.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF000000);
		ctx.fillGradient(x, y, x + w, y + h, 0xFF2A2A30, 0xFF1C1C1F);
		ctx.fill(x, y, x + w, y + 1, 0x40FFFFFF);
		ctx.drawCenteredTextWithShadow(textRenderer, "Promote to", x + w / 2, y + 6, ACC);
		int[] pieces = {5, 4, 3, 2};
		String[] names = {"Queen", "Rook", "Bishop", "Knight"};
		double mx = client.mouse.getScaledX(client.getWindow()), my = client.mouse.getScaledY(client.getWindow());
		for (int i = 0; i < n; i++) {
			int cx = x + 5 + i * cell, cy = y + 20;
			boolean hov = mx >= cx && mx < cx + cell && my >= cy && my < cy + cell;
			ctx.fill(cx + 1, cy, cx + cell - 1, cy + cell, hov ? 0xFF4A3A2E : 0xFF26262B);
			if (hov) {
				ctx.fill(cx + 1, cy + cell - 2, cx + cell - 1, cy + cell, ACC);
				ctx.drawCenteredTextWithShadow(textRenderer, names[i], x + w / 2, y + h + 4, TXT);
			}
			int sz = sq;
			piece(ctx, pieces[i], g.iAmWhite, cx + (cell - sz) / 2, cy + (cell - sz) / 2);
			int pc = pieces[i];
			areas.add(new Area(cx, cy, cell, cell, () -> Chess.promote(pc)));
		}
	}

	private static final int[] START_COUNT = {0, 8, 2, 2, 2, 1};
	private static final int[] POINTS = {0, 1, 3, 3, 5, 9, 0};

	/**
	 * Material counter inside a clock bar: the enemy pieces this side has taken (small, most valuable first)
	 * and "+N" when this side is ahead in points.
	 */
	private void material(DrawContext ctx, Chess.Game g, boolean white, int x, int y, int w, String name) {
		if (g == null) return;
		int[] mine = new int[7], theirs = new int[7];
		for (int p : g.b) {
			if (p == 0) continue;
			if ((p > 0) == white) mine[Math.abs(p)]++; else theirs[Math.abs(p)]++;
		}
		int myPoints = 0, theirPoints = 0;
		for (int t = 1; t <= 5; t++) { myPoints += mine[t] * POINTS[t]; theirPoints += theirs[t] * POINTS[t]; }
		// pieces of theirs that are gone = taken by this side (a promoted pawn counts as the new piece)
		int[] taken = new int[6];
		int extra = 0;
		for (int t = 2; t <= 5; t++) extra += Math.max(0, theirs[t] - START_COUNT[t]);
		for (int t = 1; t <= 5; t++) taken[t] = Math.max(0, START_COUNT[t] - theirs[t]);
		taken[1] = Math.max(0, taken[1] - extra);
		int cx = x + 5 + textRenderer.getWidth(name) + 6;
		int timeLeft = x + w - 4 - (textRenderer.getWidth("00:00") + 8) - 4;
		int adv = myPoints - theirPoints;
		String plus = adv > 0 ? "+" + adv : "";
		int room = timeLeft - cx - (plus.isEmpty() ? 0 : textRenderer.getWidth(plus) + 3);
		boolean cut = false;
		for (int t = 5; t >= 1; t--) {
			for (int k = 0; k < taken[t]; k++) {
				if (room < 11) { cut = true; break; }
				miniPiece(ctx, t, !white, cx, y + 8);
				cx += k + 1 < taken[t] ? 6 : 11; // same pieces overlap a little, like a stack
				room -= k + 1 < taken[t] ? 6 : 11;
			}
			if (cut) break;
		}
		if (cut) { ctx.drawText(textRenderer, "…", cx, y + 7, MUT, false); cx += 6; }
		if (!plus.isEmpty()) ctx.drawText(textRenderer, plus, cx + 2, y + 7, 0xFF8BD17C, false);
	}

	/** A tiny (one pixel per dot) version of a piece, for the material counter. */
	private void miniPiece(DrawContext ctx, int type, boolean white, int x, int y) {
		String[] rows = PIECES[type];
		// flat, one pixel per dot: cream for white pieces, grey for black ones (black would vanish on the dark bar)
		int col = white ? 0xFFECE6DA : 0xFF8E8796;
		for (int j = 0; j < rows.length; j++)
			for (int i = 0; i < 10; i++)
				if (rows[j].charAt(i) == '#') ctx.fill(x + i, y + j, x + i + 1, y + j + 1, col);
	}

	private void clock(DrawContext ctx, int x, int y, int w, String name, long ms, boolean active) {
		well(ctx, x, y, x + w, y + 22);
		ctx.drawText(textRenderer, name, x + 5, y + 7, TXT, false);
		long s = Math.max(0, ms / 1000);
		String t = (s / 60) + ":" + String.format(Locale.ROOT, "%02d", s % 60);
		int tw = textRenderer.getWidth(t) + 8;
		ctx.fill(x + w - tw - 4, y + 3, x + w - 4, y + 19, active ? ACC : 0xFF2C2C32);
		ctx.drawText(textRenderer, t, x + w - tw, y + 7, active ? 0xFF141416 : TXT, false);
	}

	private static final int[] PIECE_SIZES = {32, 40, 52, 64, 80, 104};

	private void piece(DrawContext ctx, int type, boolean white, int x, int y) { piece(ctx, type, white, x, y, sq); }

	void piece(DrawContext ctx, int type, boolean white, int x, int y, int sq) {
		if (cfg().chessClassic) {
			// detailed pieces, drawn from the size closest to the real pixels on screen (stays sharp)
			double gs = client.getWindow().getScaleFactor();
			int need = (int) Math.round(sq * gs), size = PIECE_SIZES[PIECE_SIZES.length - 1];
			for (int s : PIECE_SIZES) if (s >= need * 0.95) { size = s; break; }
			Identifier id = Identifier.of(DeflinkClient.MOD_ID, "textures/chess/" + (white ? "w" : "b") + "?pnbrqk".charAt(type) + "_" + size + ".png");
			var m = ctx.getMatrices();
			m.pushMatrix();
			m.translate(x, y);
			m.scale(sq / (float) size, sq / (float) size);
			ctx.drawTexture(RenderPipelines.GUI_TEXTURED, id, 0, 0, 0f, 0f, size, size, size, size);
			m.popMatrix();
			return;
		}
		String[] rows = PIECES[type];
		int scale = Math.max(1, sq / 13);
		int ox = x + (sq - 10 * scale) / 2, oy = y + (sq - 7 * scale) / 2;
		int col = white ? 0xFFECE6DA : 0xFF28262E, out = white ? 0xFF1E1814 : 0xFFBEB4C8;
		for (int j = 0; j < rows.length; j++)
			for (int i = 0; i < 10; i++)
				if (rows[j].charAt(i) == '#') ctx.fill(ox + i * scale - 1, oy + j * scale - 1, ox + i * scale + scale + 1, oy + j * scale + scale + 1, out);
		for (int j = 0; j < rows.length; j++)
			for (int i = 0; i < 10; i++)
				if (rows[j].charAt(i) == '#') ctx.fill(ox + i * scale, oy + j * scale, ox + i * scale + scale, oy + j * scale + scale, col);
	}

	// ------------------------------------------------------------------ host

	private TextFieldWidget addrField, codeField, portField, publicField, nameField;
	private static boolean advanced = false;
	private int hostMembersTop, pendingTop;

	/**
	 * The Join / Members tab. Kept as simple as possible:
	 * paste a code and press Join, or press Create team. Everything else is optional.
	 */
	private void initHost(int top) {
		Config c = cfg();
		TeamStore ts = ts();
		int x = px + 10, w = pw - 20;
		TeamClient.Status st = TeamClient.get().status();
		boolean hosting = HostServer.isRunning();

		if (!inTeam() && !advanced) {
			// ---------------- not in a team: join with a code, or create one
			int y = top + 34;
			codeField = field(x, y, 200, Link.isTeamCode(c.inviteCode) ? c.inviteCode : "", "DFL-XXXX-XXXX-XXXX");
			codeField.setMaxLength(24);
			button(x + 204, y - 1, 46, "Paste", () -> codeField.setText(Link.normalize(client.keyboard.getClipboard())));
			button(x + 254, y - 1, 70, "Join", () -> join(codeField.getText()));
			if (!TeamActions.seenCode.isEmpty() && !TeamActions.seenCode.equals(codeField.getText())) {
				String seen = TeamActions.seenCode;
				button(x + 328, y - 1, w - 328, "Use code from chat", () -> join(seen));
			}
			int y2 = y + 58;
			button(x, y2, 140, HostServer.hasSaved() ? "Create a new team" : "Create a team", this::createTeam);
			button(x + 144, y2, 140, "Find a team…", () -> client.setScreen(new TeamListScreen(this)));
			if (HostServer.hasSaved()) button(x, y2 + 23, 284, "Open my saved team again", () -> { String err = TeamActions.hostSaved(); if (err != null) ts.notice(err); reopen(); });
			button(x, py + ph - 24, 110, "Fix-it", () -> client.setScreen(new FixItScreen(this)));
			button(x + w - 150, py + ph - 24, 150, "Advanced (playit.gg)", () -> { advanced = true; reopen(); });
			return;
		}
		if (!inTeam()) {
			// ---------------- advanced: direct address (playit.gg)
			int y = top + 34;
			addrField = field(x, y, 190, c.teamAddress, "Address (host:port)");
			codeField = field(x + 194, y, 110, c.inviteCode, "Invite code");
			button(x + 308, y - 1, 70, "Connect", () -> {
				c.teamAddress = addrField.getText().trim();
				c.inviteCode = codeField.getText().trim();
				Config.save();
				TeamClient.get().start();
				reopen();
			});
			y += 56;
			portField = field(x, y, 60, String.valueOf(c.hostPort), "Port");
			publicField = field(x + 64, y, 200, c.publicAddress, "Your playit.gg address");
			button(x + 268, y - 1, 110, "Host with playit", () -> {
				saveHostFields();
				createTeam();
			});
			button(x + w - 150, py + ph - 24, 150, "Back to simple", () -> { advanced = false; reopen(); });
			return;
		}

		// ---------------- in a team
		int y = top + 4;
		if (st == TeamClient.Status.ONLINE || hosting) {
			button(x + w - 70, y - 2, 70, TeamActions.hostingOwn() ? "Stop hosting" : "Leave team", TeamActions.hostingOwn() ? this::stopHosting : this::leaveTeam);
			if (TeamActions.hostingOwn()) button(x + w - 70, py + ph - 24, 70, "Close team", this::disband);
		} else {
			button(x + w - 70, y - 2, 70, "Leave team", this::leaveTeam);
			if (st == TeamClient.Status.DENIED) button(x + w - 292, y - 2, 70, "Reconnect", () -> { TeamClient.get().start(); reopen(); });
		}
		button(x + w - 144, y - 2, 70, "Fix-it", () -> client.setScreen(new FixItScreen(this)));
		button(x + w - 218, y - 2, 70, "Team list", () -> client.setScreen(new TeamListScreen(this)));
		y += 34;
		button(x + w - 70, y - 2, 70, "Copy code", () -> {
			client.keyboard.setClipboard(TeamActions.currentCode()); // just the code, nothing else
			ts.notice("Code copied. They paste it in Deflink › Join.");
		});
		if (HostServer.isRunning()) {
			// a link instead of the code: whoever opens it ASKS to join, the host decides (the code is never shown)
			y += 24;
			boolean has = !c.inviteLinkId.isEmpty();
			linkRowY = y;
			button(x + w - 70, y - 2, 70, "Copy link", () -> {
				client.keyboard.setClipboard(dev.luca.deflink.net.TeamDirectory.myLink());
				ts.notice("Link copied. Whoever opens it asks to join; you get a popup.");
				reopen();
			});
			if (has) {
				button(x + w - 144, y - 2, 70, "New link", () -> { dev.luca.deflink.net.TeamDirectory.newLink(); ts.notice("New link made. The old one stopped working."); reopen(); });
				button(x + w - 218, y - 2, 70, "Turn off", () -> { dev.luca.deflink.net.TeamDirectory.stopLink(); reopen(); });
			}
		}
		if (ts.isAdmin() && TeamClient.get().isOnline()) {
			button(x + w - 218, y - 2 - (HostServer.isRunning() ? 24 : 0), 70, "New code", () -> client.setScreen(new net.minecraft.client.gui.screen.ConfirmScreen(yes -> {
				if (yes) ts.admin("newcode", null, null, null);
				reopen();
			}, Text.literal("Make a new team code?"),
					Text.literal("Teammates online now are moved over automatically. Anyone offline (or removed) needs the new code."))));
		}
		y += 28;
		if (!ts.isAdmin() && TeamClient.get().isOnline()) {
			toggle(x, y - 1, 200, "Stand in for the host", () -> c.backupHost, v -> { c.backupHost = v; Config.save(); });
			y += 26;
		}
		if (ts.isAdmin() && TeamClient.get().isOnline()) {
			nameField = field(x, y, 140, ts.teamName, "Team name");
			button(x + 144, y - 1, 56, "Look…", () -> client.setScreen(new TeamStyleScreen(this)));
			if (ts.isHost() && hosting && !ts.hostIsBackup) {
				toggle(x + 206, y - 1, 120, "List my team", () -> c.teamListed, v -> { c.teamListed = v; dev.luca.deflink.net.TeamDirectory.changed(); });
				toggle(x + 330, y - 1, w - 330, "Show server", () -> c.listShowServer, v -> { c.listShowServer = v; dev.luca.deflink.net.TeamDirectory.changed(); });
			}
			if (!ts.isHost()) toggle(x + 206, y - 1, w - 206, "Stand in for the host", () -> c.backupHost, v -> {
				c.backupHost = v;
				Config.save();
				if (!c.publicAddress.isBlank()) ts.admin("backup", null, "address", v ? c.publicAddress : "");
			});
			y += 26;
			pendingTop = y;
			for (var p : new ArrayList<>(ts.pendingList)) {
				String u = dev.luca.deflink.net.Wire.str(p, "uuid", "");
				button(x + w - 110, y, 52, "Accept", () -> ts.admin("approve", u, null, null));
				button(x + w - 54, y, 54, "Deny", () -> ts.admin("deny", u, null, null));
				y += 22;
			}
		}
		hostMembersTop = y + 14;
		int my = hostMembersTop;
		// everyone: open a teammate (live inventory, armor, position, chat, call, watch...)
		for (TeamStore.Member m : ts.byRank()) {
			if (my > py + ph - 24) break;
			if (!m.uuid.equals(ts.myUuid())) addDrawableChild(DButton.make(Text.literal("View"), b -> { selectedMate = m.uuid; tab = Tab.TEAM; reopen(); }).dimensions(x + 128, my, 36, 18).build());
			my += 20;
		}
		my = hostMembersTop;
		if (ts.isAdmin() && TeamClient.get().isOnline()) {
			for (TeamStore.Member m : ts.byRank()) {
				if (my > py + ph - 24) break;
				// the host sets who stands in first (moves people up or down the order)
				if (ts.isHost() && !ts.hostIsBackup && m.rank > 0) {
					if (m.rank > 1) addDrawableChild(DButton.make(Text.literal("▲"), b -> ts.admin("order", m.uuid, "dir", "up")).dimensions(x + w - 214, my, 20, 18).build());
					if (m.rank < ts.members.size() - 1) addDrawableChild(DButton.make(Text.literal("▼"), b -> ts.admin("order", m.uuid, "dir", "down")).dimensions(x + w - 192, my, 20, 18).build());
				}
				if (!m.role.equals("HOST") && !m.uuid.equals(ts.myUuid())) {
					if (ts.isHost()) button(x + w - 170, my, 100, "Role: " + cap(m.role), () -> ts.admin("role", m.uuid, "role", m.role.equals("ADMIN") ? "MEMBER" : "ADMIN"));
					if (ts.isHost() || m.role.equals("MEMBER")) button(x + w - 66, my, 66, "Remove", () -> ts.admin("remove", m.uuid, null, null));
				}
				my += 20;
			}
		}
	}

	private void join(String raw) {
		String err = TeamActions.join(raw);
		if (err == null) { tab = Tab.HOME; reopen(); return; }
		if (err != null) { ts().notice(err); return; }
		tab = Tab.HOST;
		reopen();
	}

	private void createTeam() {
		Runnable go = () -> { String err = TeamActions.create(); if (err != null) ts().notice(err); };
		// a team saved here is replaced for good: say so first
		if (HostServer.hasSaved()) confirm("Create a new team?", "Your old team on this PC is deleted completely: members, chat, waypoints, everything. Teammates are told it's closed.", go);
		else { go.run(); reopen(); }
	}

	private int linkRowY = -1;

	private void stopHosting() {
		confirm("Stop hosting?", "Teammates can't chat or see each other until you host again (or someone stands in). Your team, members and history stay saved on this PC.", TeamActions::pause);
	}

	private void disband() {
		confirm("Close the team for good?", "Everyone is out, and members, chat, waypoints and photos are deleted. This can't be undone.", TeamActions::disband);
	}

	private void leaveTeam() {
		advanced = false;
		Runnable go = () -> { TeamActions.leave(); if (client.currentScreen == this) reopen(); };
		if (TeamClient.get().isOnline()) confirm("Leave " + ts().teamName + "?", "You need the code to come back.", go);
		else go.run();
	}

	private void saveHostFields() {
		Config c = cfg();
		if (portField != null) try { c.hostPort = Integer.parseInt(portField.getText().trim()); } catch (Exception ignored) {}
		if (publicField != null) c.publicAddress = publicField.getText().trim();
		Config.save();
	}

	private void renderHost(DrawContext ctx) {
		TeamStore ts = ts();
		Config c = cfg();
		int x = px + 10, w = pw - 20, top = py + 38;
		TeamClient.Status st = TeamClient.get().status();
		boolean hosting = HostServer.isRunning();

		if (!inTeam() && !advanced) {
			ctx.drawText(textRenderer, "Join your team", x, top + 4, TXT, true);
			ctx.drawText(textRenderer, "Paste the team code a teammate sent you, then press Join.", x, top + 18, MUT, false);
			if (st == TeamClient.Status.DENIED) ctx.drawText(textRenderer, TeamClient.get().detail(), x, top + 52, 0xFFFF5555, false);
			ctx.fill(x, top + 70, x + w, top + 71, 0xFF303036);
			ctx.drawText(textRenderer, "No team yet?", x, top + 78, TXT, true);
			// beside the two buttons, wrapped to the space that's left (never under a button)
			int tx = x + 292, tw = Math.max(60, w - 292);
			int ty = top + 92;
			for (var line : textRenderer.wrapLines(Text.literal("Create: this PC becomes the host and you get a code to share. Find: ask to join a listed team."), tw)) {
				if (ty > top + 120) break;
				ctx.drawText(textRenderer, line, tx, ty, MUT, false);
				ty += 10;
			}
			ctx.drawText(textRenderer, "The host's Minecraft has to be open for the team to talk (teammates can stand in).", x, top + 146, DIM, false);
			return;
		}
		if (!inTeam()) {
			ctx.drawText(textRenderer, "Advanced: direct connection", x, top + 4, TXT, true);
			ctx.drawText(textRenderer, "Only if you use playit.gg or port forwarding. Team codes don't need this.", x, top + 18, MUT, false);
			ctx.drawText(textRenderer, "Host here: make a playit.gg TCP tunnel to the port, paste its address.", x, top + 78, MUT, false);
			return;
		}

		// status line
		int col = switch (st) { case ONLINE -> 0xFF55FF55; case WAITING_APPROVAL -> 0xFFFFFF55; case DENIED -> 0xFFFF5555; default -> MUT; };
		String head;
		if (hosting) {
			HostServer h = HostServer.running();
			head = (h.isBackupMode() ? "Standing in as host" : "You're hosting") + (ts.teamName.isEmpty() ? "" : " " + ts.teamName) + "  ·  " + h.onlineCount() + " online";
			col = 0xFF55FF55;
		} else if (st == TeamClient.Status.ONLINE) {
			head = "In " + ts.teamName + (ts.hostIsBackup ? " (an admin is standing in for the host)" : "") + "  ·  " + cap(ts.role);
		} else {
			head = TeamClient.get().detail();
		}
		ctx.drawText(textRenderer, textRenderer.trimToWidth(head, w - 152), x, top + 6, col, true);
		if (hosting) {
			HostServer h = HostServer.running();
			String reach = h.usesTeamCode() ? (h.brokersUp() > 0 ? "Teammates can reach you with the code" : "Connecting to the internet relay...")
					: "Direct connections on port " + h.port();
			ctx.drawText(textRenderer, reach, x, top + 18, h.brokersUp() > 0 || !h.usesTeamCode() ? MUT : 0xFFFFFF55, false);
		}

		// the code, big and copyable
		String code = ts.code.isEmpty() ? c.inviteCode : ts.code;
		ctx.drawText(textRenderer, "Team code", x, top + 34, MUT, false);
		ctx.drawText(textRenderer, code.isEmpty() ? "-" : code, x + 60, top + 34, ACC, true);
		if (hosting && linkRowY > 0) {
			boolean has = !c.inviteLinkId.isEmpty();
			ctx.drawText(textRenderer, "Invite link", x, linkRowY + 3, MUT, false);
			ctx.drawText(textRenderer, has ? "on · people ask, you decide" : "off", x + 60, linkRowY + 3, has ? 0xFF7CF06A : DIM, false);
		}

		if (ts.isAdmin() && TeamClient.get().isOnline()) {
			int py2 = pendingTop;
			for (var p : ts.pendingList) {
				ctx.drawText(textRenderer, dev.luca.deflink.net.Wire.str(p, "name", "?") + " wants to join", x, py2 + 6, 0xFFFFFF55, false);
				py2 += 22;
			}
		}
		if (!ts.members.isEmpty()) {
			ctx.drawText(textRenderer, "Members", x, hostMembersTop - 11, TXT, true);
			int my = hostMembersTop;
			ctx.drawText(textRenderer, textRenderer.trimToWidth("Stand-in order: if the host is away, the highest one online keeps the team going", pw - 90), x + 60, hostMembersTop - 11, DIM, false);
			for (TeamStore.Member m : ts.byRank()) {
				if (my > py + ph - 24) break;
				Theme.card(ctx, x - 3, my - 1, px + pw - 8, my + 18, 0);
				String rk = m.rank == 0 ? "★" : m.rank >= 99 ? "" : "#" + m.rank;
				ctx.drawText(textRenderer, rk, x, my + 4, m.rank == 0 ? ACC : MUT, false);
				TeamHud.head(ctx, m.uuid, x + 18, my + 2, 12);
				ctx.drawText(textRenderer, m.name, x + 34, my + 4, m.online ? TXT : MUT, false);
				ctx.fill(x + 118, my + 6, x + 122, my + 10, m.online ? 0xFF55FF55 : 0xFF5A5A60);
				if (m.role.equals("HOST") || m.uuid.equals(ts.myUuid()) || !ts.isAdmin()) ctx.drawText(textRenderer, cap(m.role), px + pw - 80, my + 4, ACC, false);
				my += 20;
			}
		}
	}

	// ------------------------------------------------------------------ alerts

	private void initAlerts(int top) {
		Config c = cfg();
		int x = px + 10, w = pw - 20, y = top;
		Object[][] rows = {
				{"Teammate low health", c.alertLowHp, "hp"}, {"Teammate popped a totem", c.alertTotemPop, null},
				{"Teammate out of totems", c.alertNoTotems, null}, {"Armor about to break", c.alertArmor, "armor"},
				{"Teammate died", c.alertDied, null}, {"Enemy ping", c.alertEnemyPing, null},
				{"Item request", c.alertRequest, null}, {"New message", c.alertMessage, null}};
		for (Object[] r : rows) {
			Config.Alert a = (Config.Alert) r[1];
			toggle(x, y, 160, (String) r[0], () -> a.on, v -> a.on = v);
			if ("hp".equals(r[2])) slider(x + 164, y, 110, 1, 19, a.threshold, v -> "Below " + Math.round(v) + " hp", v -> a.threshold = Math.round(v));
			if ("armor".equals(r[2])) slider(x + 164, y, 110, 0.05, 0.5, a.threshold, v -> "Below " + Math.round(v * 100) + "%", v -> a.threshold = (float) v);
			button(x + w - 128, y, 104, "Sound: " + Warnings.soundName(a.sound), () -> client.setScreen(new SoundPickerScreen(this, a.sound, id -> { a.sound = id; Config.save(); })));
			button(x + w - 20, y, 20, "▶", () -> Warnings.playId(a.sound));
			y += 21;
		}
		y += 6;
		slider(x, y, 160, 0.2, 2.0, c.alertVolume, v -> "Volume: " + Math.round(v * 100) + "%", v -> c.alertVolume = (float) v);
		button(x + 164, y, 200, "What you see above teammates...", () -> { tab = Tab.SETTINGS; page = Page.ABOVE; reopen(); });
	}


	// ------------------------------------------------------------------ browser

	private TextFieldWidget urlField;
	private static boolean browserFocused = false;
	private int[] view; // x, y, w, h of the page on screen

	private void initBrowser(int top) {
		Config c = cfg();
		int x = px + 8, w = pw - 16;
		urlField = null;
		view = null;
		if (!dev.luca.deflink.browser.Web.installed()) {
			int bw = 170;
			button(px + (pw - bw) / 2, py + ph / 2 + 18, bw, "Open the MCEF Modern page", () -> {
				try { Util.getOperatingSystem().open(java.net.URI.create(dev.luca.deflink.browser.Web.MCEF_PAGE)); } catch (Exception ignored) {}
			});
			return;
		}
		dev.luca.deflink.browser.Web.start();
		// address row: back, forward, reload, home, the address, go
		int bx = x;
		for (Object[] b : new Object[][]{{"◀", (Runnable) dev.luca.deflink.browser.Web::back}, {"▶", (Runnable) dev.luca.deflink.browser.Web::forward},
				{"⟳", (Runnable) dev.luca.deflink.browser.Web::reload}, {"⌂", (Runnable) () -> dev.luca.deflink.browser.Web.open(cfg().browserHome)}}) {
			Runnable r = (Runnable) b[1];
			addDrawableChild(DButton.make(Text.literal((String) b[0]), z -> r.run()).dimensions(bx, top, 20, 19).build());
			bx += 22;
		}
		urlField = new TextFieldWidget(textRenderer, bx + 4, top + 5, w - (bx - x) - 94, 12, Text.literal("Address"));
		urlField.setMaxLength(2048);
		urlField.setDrawsBackground(false);
		urlField.setText(dev.luca.deflink.browser.Web.url());
		urlField.setPlaceholder(Text.literal("Search or type an address"));
		addDrawableChild(urlField);
		button(x + w - 86, top, 26, "Go", this::browserGo);
		button(x + w - 58, top, 28, "✕", () -> { dev.luca.deflink.browser.Web.stop(); cfg().browserHud = false; cfg().browser3d = 0; Config.save(); reopen(); });
		button(x + w - 28, top, 28, "☆", () -> {
			String u = dev.luca.deflink.browser.Web.url();
			if (!u.isBlank() && !c.browserBookmarks.contains(u)) { c.browserBookmarks.add(u); if (c.browserBookmarks.size() > 8) c.browserBookmarks.remove(0); Config.save(); }
			reopen();
		});
		// bookmarks
		int y = top + 22;
		int n = Math.min(6, c.browserBookmarks.size());
		if (n > 0) {
			int bw = Math.min(110, (w - 2 * (n - 1)) / n);
			for (int i = 0; i < n; i++) {
				String u = c.browserBookmarks.get(i);
				String label = u.replaceFirst("(?i)^https?://(www\\.)?", "");
				if (label.endsWith("/")) label = label.substring(0, label.length() - 1);
				addDrawableChild(DButton.make(Text.literal(label), z -> dev.luca.deflink.browser.Web.open(u)).dimensions(x + i * (bw + 2), y, bw, 16).build());
			}
			y += 19;
		}
		// the page, as big as fits (16:9)
		int bottom = py + ph - 50;
		int vh = bottom - y - 4, vw = vh * 16 / 9;
		if (vw > w) { vw = w; vh = vw * 9 / 16; }
		view = new int[]{x + (w - vw) / 2, y + 2, vw, vh};
		// while playing
		int cw = (w - 8) / 5;
		toggle(x, bottom + 4, cw, "On screen", () -> c.browserHud, v -> c.browserHud = v);
		button(x + (cw + 2), bottom + 4, cw, "Move window…", () -> client.setScreen(new dev.luca.deflink.browser.BrowserHudEditor(this)));
		cycle(x + 2 * (cw + 2), bottom + 4, cw, "World", new Integer[]{0, 1, 2}, () -> c.browser3d, v -> {
			if (v == 2) dev.luca.deflink.browser.BrowserHud.pinHere(); else c.browser3d = v;
		}, v -> v == 0 ? "off" : v == 1 ? "follows" : "pinned");
		button(x + 3 * (cw + 2), bottom + 4, cw, "Pin here", dev.luca.deflink.browser.BrowserHud::pinHere);
		toggle(x + 4 * (cw + 2), bottom + 4, w - 4 * (cw + 2), "Video only", () -> c.browserVideoOnly, v -> { c.browserVideoOnly = v; dev.luca.deflink.browser.Web.videoOnly(v); });
		int t3 = (w - 4) / 3;
		toggle(x, bottom + 26, t3, "Team sees mine", () -> c.b3share, v -> { c.b3share = v; dev.luca.deflink.browser.SharedScreens.changed(); });
		toggle(x + t3 + 2, bottom + 26, t3, "Teammates' screens", () -> c.showTeamScreens, v -> c.showTeamScreens = v);
		toggle(x + 2 * (t3 + 2), bottom + 26, w - 2 * (t3 + 2), "Crosshair control", () -> c.b3crosshair, v -> c.b3crosshair = v);
	}

	private void browserGo() {
		if (urlField == null) return;
		dev.luca.deflink.browser.Web.open(urlField.getText());
		urlField.setFocused(false);
		setFocused(null);
		browserFocused = true;
		dev.luca.deflink.browser.Web.focus(true);
	}

	private void renderBrowser(DrawContext ctx, int mouseX, int mouseY, float delta) {
		if (!dev.luca.deflink.browser.Web.installed()) {
			int cx = px + pw / 2, cy = py + ph / 2;
			ctx.drawItem(new ItemStack(Items.FILLED_MAP), cx - 8, cy - 58);
			ctx.drawCenteredTextWithShadow(textRenderer, "A web browser inside Minecraft", cx, cy - 36, TXT);
			ctx.drawWrappedText(textRenderer, Text.literal("Watch videos, read the wiki or keep a page on your screen while you play. It needs the free mod MCEF Modern "
					+ "(put it in your mods folder next to Deflink and restart). The first start downloads the browser once."), px + 40, cy - 20, pw - 80, MUT, false);
			return;
		}
		if (urlField != null) {
			int ux0 = urlField.getX() - 4, uy0 = urlField.getY() - 5;
			ctx.fill(ux0, uy0, ux0 + urlField.getWidth() + 8, uy0 + 19, urlField.isFocused() ? 0xFF0C0C0E : 0xFF141416);
			ctx.fill(ux0, uy0 + 18, ux0 + urlField.getWidth() + 8, uy0 + 19, urlField.isFocused() ? ACC : 0x30FFFFFF);
			if (!urlField.isFocused()) {
				String u = dev.luca.deflink.browser.Web.url();
				if (!u.equals(urlField.getText())) urlField.setText(u);
			}
		}
		if (view == null) return;
		dev.luca.deflink.browser.Web.frame();
		int x = view[0], y = view[1], w = view[2], h = view[3];
		ctx.fill(x - 1, y - 1, x + w + 1, y + h + 1, browserFocused ? ACC : 0xFF000000);
		if (dev.luca.deflink.browser.Web.hasFrame()) {
			ctx.drawTexture(RenderPipelines.GUI_TEXTURED, dev.luca.deflink.browser.Web.TEX, x, y, 0f, 0f, w, h,
					dev.luca.deflink.browser.Web.W, dev.luca.deflink.browser.Web.H, dev.luca.deflink.browser.Web.W, dev.luca.deflink.browser.Web.H);
		} else {
			ctx.fill(x, y, x + w, y + h, 0xFF101012);
			String st = dev.luca.deflink.browser.Web.status();
			ctx.drawCenteredTextWithShadow(textRenderer, st, x + w / 2, y + h / 2 - 4, MUT);
			// a little loading bar
			long t = System.currentTimeMillis();
			int bw = 80, bx = x + (w - bw) / 2 + (int) ((t / 6) % (bw - 20)), by = y + h / 2 + 10;
			ctx.fill(x + (w - bw) / 2, by, x + (w + bw) / 2, by + 2, 0x30FFFFFF);
			ctx.fill(bx, by, bx + 20, by + 2, ACC);
		}
		if (!browserFocused && dev.luca.deflink.browser.Web.hasFrame() && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h) {
			ctx.drawText(textRenderer, "Click to use the page · Esc to leave it", x + 4, y + h - 11, 0xC0FFFFFF, true);
		}
	}

	private double[] toPage(double mx, double my) {
		if (view == null) return null;
		if (mx < view[0] || my < view[1] || mx >= view[0] + view[2] || my >= view[1] + view[3]) return null;
		return new double[]{(mx - view[0]) * dev.luca.deflink.browser.Web.W / view[2], (my - view[1]) * dev.luca.deflink.browser.Web.H / view[3]};
	}

	private boolean browserScroll(double mx, double my, double v) {
		double[] p = toPage(mx, my);
		if (p == null) return false;
		dev.luca.deflink.browser.Web.scroll(p[0], p[1], v * 3);
		return true;
	}

	// ------------------------------------------------------------------ settings

		private int settingsIntroY;

	private static net.minecraft.item.Item pageIcon(Page p) {
		return switch (p) {
			case LOOK -> Items.PAINTING; case FRAMES -> Items.PLAYER_HEAD; case ABOVE -> Items.NAME_TAG; case HUD -> Items.ITEM_FRAME; case COMPASS -> Items.COMPASS;
			case MARKS -> Items.TARGET; case WHEEL -> Items.CLOCK; case SHIELD -> Items.SHIELD; case SOUNDS -> Items.NOTE_BLOCK;
			case PRIVACY -> Items.ENDER_EYE; case KEYS -> Items.TRIPWIRE_HOOK;
		};
	}

	private static String pageIntro(Page p) {
		return switch (p) {
			case LOOK -> "Themes, animations and Lite mode for weaker PCs.";
			case FRAMES -> "Small cards with your teammates' health, armor and items.";
			case ABOVE -> "What shows above teammates' heads in the world.";
			case HUD -> "Move and size everything Deflink draws on screen.";
			case COMPASS -> "The compass next to your hotbar and what it shows.";
			case MARKS -> "Pings and marks you place for the team.";
			case WHEEL -> "Quick messages you send from the wheel.";
			case SHIELD -> "How your shield looks and its cooldown bar.";
			case SOUNDS -> "Sounds for pings, messages and alerts.";
			case PRIVACY -> "What your team can see about you.";
			case KEYS -> "Change any Deflink key. Click one, then press the new key. Esc clears it.";
		};
	}

	private void initSettings(int top) {
		keyRows.clear();
		Page[] all = Page.values();
		String[] allNames = {"Look & speed", "Team frames", "Above heads", "HUD layout", "Compass", "Marks, pings", "Chat wheel", "Shield", "Sounds", "Privacy", "Keybinds"};
		int rowH = Math.min(21, (ph - HEAD - 12) / all.length);
		int row = 0;
		for (int i = 0; i < all.length; i++) {
			Page p = all[i];
			ButtonWidget b = addDrawableChild(DButton.make(Text.literal(allNames[i]), x -> { page = p; reopen(); })
					.icon(new ItemStack(pageIcon(p))).dimensions(px + 8, top + row * rowH, 96, rowH - 2).build());
			b.active = p != page;
			row++;
		}
		settingsIntroY = top + row * rowH + 6;
		Config c = cfg();
		if (scrollPage != page) { scrollPage = page; settingsScroll = 0; }
		int firstKid = children().size();
		int x = px + 112, w = pw - 120, h2 = (w - 4) / 2, x2 = x + h2 + 4, y = top - settingsScroll;
		switch (page) {
			case LOOK -> {
				lookY = y;
				int cols = w >= 500 ? 6 : w >= 380 ? 5 : 4, tw = (w - 3 * (cols - 1)) / cols;
				for (int i = 0; i <= Theme.ALL.length; i++) {
					String id = i == 0 ? "auto" : Theme.ALL[i - 1].id();
					areas.add(new Area(x + i % cols * (tw + 3), y + 12 + i / cols * 49, tw, 46, () -> { c.theme = id; Config.save(); }, true));
				}
				y += 12 + (Theme.ALL.length + cols) / cols * 49 + 4;
				toggle(x, y, h2, "Live background", () -> c.liveScene, v -> c.liveScene = v);
				slider(x2, y, h2, 0.3, 0.95, c.panelDark, v -> "Window darkness: " + Math.round(v * 100) + "%", v -> c.panelDark = (float) v);
				y += 22;
				toggle(x, y, h2, "Accent in team colour", () -> c.themeTeamColor, v -> c.themeTeamColor = v);
				cycle(x2, y, h2, "Animations", new Integer[]{0, 1, 2}, () -> c.animations, v -> c.animations = v, v -> v == 0 ? "off" : v == 1 ? "some" : "all");
				y += 26;
				toggle(x, y, h2, "Lite mode", () -> c.lite, v -> { c.lite = v; reopen(); });
				toggle(x2, y, h2, "Awards above heads", () -> c.showAwards, v -> c.showAwards = v);
				y += 22;
				toggle(x, y, h2, "Voice notes in the world", () -> c.showNotes, v -> c.showNotes = v);
				toggle(x2, y, h2, "Litematica layers together", () -> c.followLayers, v -> c.followLayers = v);
				y += 22;
				toggle(x, y, h2, "Snow and bats on holidays", () -> c.seasons, v -> c.seasons = v);
				y += 22;
				lookNoteY = y + 2;
			}
			case FRAMES -> {
				toggle(x, y, h2, "Team frames", () -> c.framesEnabled, v -> c.framesEnabled = v);
				button(x2, y, h2, "Edit position...", () -> client.setScreen(new LayoutEditorScreen(this)));
				y += 22;
				cycle(x, y, h2, "Style", Config.FrameStyle.values(), () -> c.frameStyle, v -> c.frameStyle = v, DeflinkScreen::pretty);
				toggle(x2, y, h2, "Vertical", () -> c.framesVertical, v -> c.framesVertical = v);
				y += 22;
				slider(x, y, h2, 0, 0.9, c.framesBackground, v -> "Background: " + Math.round(v * 100) + "%", v -> c.framesBackground = (float) v);
				slider(x2, y, h2, 0.5, 2, c.framesPos.scale, v -> "Size: " + Math.round(v * 100) + "%", v -> c.framesPos.scale = (float) v);
				y += 22;
				cycle(x, y, h2, "Sort", Config.FrameSort.values(), () -> c.frameSort, v -> c.frameSort = v, DeflinkScreen::pretty);
				slider(x2, y, h2, 1, 12, c.framesMax, v -> "Max shown: " + Math.round(v), v -> c.framesMax = (int) Math.round(v));
				y += 26;
				String[] labels = {"Head", "Name", "Hearts", "Absorption", "Armor dot", "Totems", "Distance", "Arrow", "Hidden info"};
				BooleanSupplier[] g = {() -> c.frameHead, () -> c.frameName, () -> c.frameHearts, () -> c.frameAbsorption, () -> c.frameArmor,
						() -> c.frameTotems, () -> c.frameDistance, () -> c.frameArrow, () -> c.frameHidden};
				@SuppressWarnings("unchecked") Consumer<Boolean>[] s = new Consumer[]{v -> c.frameHead = (Boolean) v, v -> c.frameName = (Boolean) v,
						v -> c.frameHearts = (Boolean) v, v -> c.frameAbsorption = (Boolean) v, v -> c.frameArmor = (Boolean) v, v -> c.frameTotems = (Boolean) v,
						v -> c.frameDistance = (Boolean) v, v -> c.frameArrow = (Boolean) v, v -> c.frameHidden = (Boolean) v};
				int cw = (w - 4) / 3;
				for (int i = 0; i < labels.length; i++) toggle(x + (i % 3) * (cw + 2), y + (i / 3) * 21, cw, labels[i], g[i], s[i]);
				y += 66;
				slider(x, y, h2, 0, 120, c.deadKeepSeconds, v -> "Keep offline: " + Math.round(v) + "s", v -> c.deadKeepSeconds = (int) Math.round(v));
			}
			case ABOVE -> {
				// left half: options; right half: a live preview
				int lw = w - 128;
				int hw = (lw - 4) / 2, xx2 = x + hw + 4;
				cycle(x, y, lw, "Style", Config.CardStyle.values(), () -> c.cardStyle, v -> c.cardStyle = v, DeflinkScreen::pretty);
				y += 22;
				slider(x, y, hw, 0.5, 2.0, c.cardSize, v -> "Size: " + Math.round(v * 100) + "%", v -> c.cardSize = (float) v);
				slider(xx2, y, hw, 0, 0.9, c.cardBackground, v -> "Background: " + Math.round(v * 100) + "%", v -> c.cardBackground = (float) v);
				y += 22;
				slider(x, y, lw, 0, 200, c.cardMaxDistance, v -> v < 1 ? "Show at any distance" : "Hide beyond " + Math.round(v) + "m", v -> c.cardMaxDistance = (int) Math.round(v));
				y += 24;
				String[] labels = {"Hearts", "Armor", "Durability %", "Effects", "Totems", "TNT carts", "Pearls", "Gapples", "Crystals", "Distance", "Hidden info", "Held item", "Hotbar"};
				BooleanSupplier[] gets = {() -> c.cardHearts, () -> c.cardArmor, () -> c.cardDurability, () -> c.cardEffects, () -> c.cardTotems, () -> c.cardCarts,
						() -> c.cardPearls, () -> c.cardGapples, () -> c.cardCrystals, () -> c.cardDistance, () -> c.cardHidden, () -> c.cardHand, () -> c.cardHotbar};
				@SuppressWarnings("unchecked") Consumer<Boolean>[] sets = new Consumer[]{v -> c.cardHearts = (Boolean) v, v -> c.cardArmor = (Boolean) v,
						v -> c.cardDurability = (Boolean) v, v -> c.cardEffects = (Boolean) v, v -> c.cardTotems = (Boolean) v, v -> c.cardCarts = (Boolean) v,
						v -> c.cardPearls = (Boolean) v, v -> c.cardGapples = (Boolean) v, v -> c.cardCrystals = (Boolean) v, v -> c.cardDistance = (Boolean) v,
						v -> c.cardHidden = (Boolean) v, v -> c.cardHand = (Boolean) v, v -> c.cardHotbar = (Boolean) v};
				for (int i = 0; i < labels.length; i++) toggle(x + (i % 2) * (hw + 4), y + (i / 2) * 21, hw, labels[i], gets[i], sets[i]);
				y += ((labels.length + 1) / 2) * 21 + 2;
				toggle(x, y + 21, hw, "Health as a bar", () -> c.cardBar, v -> c.cardBar = v);
				toggle(x, y, hw, "Frames: armor %", () -> c.frameDurability, v -> c.frameDurability = v);
				toggle(xx2, y, hw, "My armor HUD", () -> c.armorHud, v -> c.armorHud = v);
			}
			case HUD -> {
				button(x, y, w, "Open layout editor (drag & resize)", () -> client.setScreen(new LayoutEditorScreen(this)));
				y += 24;
				cycle(x, y, h2, "Compass", Config.Position.values(), () -> c.position, v -> c.position = v, DeflinkScreen::pretty);
				toggle(x2, y, h2, "Hide with F3", () -> c.hideWithF3, v -> c.hideWithF3 = v);
				y += 22;
				toggle(x, y, h2, "Counters", () -> c.countersEnabled, v -> c.countersEnabled = v);
				toggle(x2, y, h2, "Hide everything", () -> c.panicHidden, v -> c.panicHidden = v);
				y += 22;
				toggle(x, y, h2, "Count totems", () -> c.countTotems, v -> c.countTotems = v);
				toggle(x2, y, h2, "Count TNT carts", () -> c.countCarts, v -> c.countCarts = v);
				y += 22;
				toggle(x, y, h2, "Kill feed", () -> c.killFeed, v -> c.killFeed = v);
				toggle(x2, y, h2, "Team waypoints", () -> c.showWaypoints, v -> c.showWaypoints = v);
				y += 22;
				toggle(x, y, h2, "Who's talking list", () -> c.voiceList, v -> c.voiceList = v);
				toggle(x2, y, h2, "My ping in the corner", () -> c.myPing, v -> c.myPing = v);
				y += 22;
				toggle(x, y, h2, "Pings: team and Tab", () -> c.showPings, v -> c.showPings = v);
				toggle(x2, y, h2, "Record PvP fights", () -> c.fightRecaps, v -> c.fightRecaps = v);
				y += 22;
				toggle(x, y, h2, "Say when a recap is ready", () -> c.fightToast, v -> c.fightToast = v);
				toggle(x2, y, h2, "Warn about noted players", () -> c.enemyWarn, v -> c.enemyWarn = v);
			}
			case COMPASS -> {
				toggle(x, y, h2, "Compass", () -> c.compassEnabled, v -> c.compassEnabled = v);
				cycle(x2, y, h2, "Needle swing", Config.Swing.values(), () -> c.swing, v -> c.swing = v, DeflinkScreen::pretty);
				y += 22;
				slider(x, y, h2, 0.5, 2, c.compassScale, v -> "Size: " + Math.round(v * 100) + "%", v -> c.compassScale = (float) v);
				slider(x2, y, h2, 0.2, 1, c.compassOpacity, v -> "Opacity: " + Math.round(v * 100) + "%", v -> c.compassOpacity = (float) v);
				y += 22;
				toggle(x, y, h2, "Direction (NE)", () -> c.showDirection, v -> c.showDirection = v);
				toggle(x2, y, h2, "Degrees", () -> c.showDegrees, v -> c.showDegrees = v);
				y += 22;
				toggle(x, y, h2, "X/Z hint", () -> c.showAxisHint, v -> c.showAxisHint = v);
				toggle(x2, y, h2, "Teammates on rim", () -> c.compassTeammates, v -> c.compassTeammates = v);
				y += 22;
				toggle(x, y, h2, "Pings on rim", () -> c.compassPings, v -> c.compassPings = v);
				toggle(x2, y, h2, "Deaths on rim", () -> c.compassDeaths, v -> c.compassDeaths = v);
				y += 26;
				ctx2Label = "World";
				toggle(x, y, h2, "Powder snow outline", () -> c.powderSnowOutline, v -> c.powderSnowOutline = v);
			}
			case MARKS -> {
				toggle(x, y, h2, "Marks", () -> c.marksEnabled, v -> c.marksEnabled = v);
				toggle(x2, y, h2, "Share marks with team", () -> c.shareMarks, v -> c.shareMarks = v);
				y += 22;
				cycle(x, y, h2, "Style", MarkStyle.values(), () -> c.defaultMarkStyle, v -> c.defaultMarkStyle = v, MarkStyle::displayName);
				cycle(x2, y, h2, "Animation", Config.MarkAnimation.values(), () -> c.markAnimation, v -> c.markAnimation = v, DeflinkScreen::pretty);
				y += 22;
				slider(x, y, h2, 0.5, 2.5, c.markSize, v -> "Mark size: " + Math.round(v * 100) + "%", v -> c.markSize = (float) v);
				toggle(x2, y, h2, "Through walls", () -> c.markThroughWalls, v -> c.markThroughWalls = v);
				y += 22;
				toggle(x, y, h2, "Show distance", () -> c.showMarkDistance, v -> c.showMarkDistance = v);
				slider(x2, y, h2, 3, 60, c.pingSeconds, v -> "Pings last " + Math.round(v) + "s", v -> c.pingSeconds = (int) Math.round(v));
				y += 22;
				toggle(x, y, h2, "Ping sounds", () -> c.pingSound, v -> c.pingSound = v);
				toggle(x2, y, h2, "Death beacons", () -> c.deathBeacon, v -> c.deathBeacon = v);
				y += 22;
				slider(x, y, h2, 30, 900, c.deathBeaconSeconds, v -> "Beacon lasts " + Math.round(v / 60) + " min", v -> c.deathBeaconSeconds = (int) Math.round(v));
				button(x2, y, h2, "Clear all marks", () -> { c.marks.clear(); Config.save(); });
			}
			case WHEEL -> {
				for (int i = 0; i < 8; i++) {
					int idx = i;
					TextFieldWidget f = field(x + (i % 2) * (h2 + 4), y + (i / 2) * 24 + 10, h2, c.wheel.get(i), "Message " + (i + 1));
					f.setChangedListener(s -> { if (!s.isBlank()) c.wheel.set(idx, s); });
				}
			}
			case SHIELD -> {
				toggle(x, y, h2, "Custom shield", () -> c.shieldEnabled, v -> c.shieldEnabled = v);
				slider(x2, y, h2, 0, 0.9, c.shieldTransparency, v -> "Transparency: " + Math.round(v * 100) + "%", v -> c.shieldTransparency = (float) v);
				y += 22;
				slider(x, y, h2, -1, 1, c.shieldOffsetX, v -> String.format(Locale.ROOT, "Offset X: %.2f", v), v -> c.shieldOffsetX = (float) v);
				slider(x2, y, h2, -1, 1, c.shieldOffsetY, v -> String.format(Locale.ROOT, "Offset Y: %.2f", v), v -> c.shieldOffsetY = (float) v);
				y += 22;
				slider(x, y, h2, -1, 1, c.shieldOffsetZ, v -> String.format(Locale.ROOT, "Offset Z: %.2f", v), v -> c.shieldOffsetZ = (float) v);
				slider(x2, y, h2, 0.3, 2, c.shieldScale, v -> "Size: " + Math.round(v * 100) + "%", v -> c.shieldScale = (float) v);
				y += 26;
				for (int i = 0; i < SWATCHES.length; i++) {
					int col = SWATCHES[i];
					areas.add(new Area(x + i * 18, y, 16, 16, () -> { c.shieldColor = col; c.shieldEnabled = true; Config.save(); }));
				}
				TextFieldWidget hex = field(x + 190, y, 70, String.format(Locale.ROOT, "#%06X", c.shieldColor & 0xFFFFFF), "Hex");
				hex.setChangedListener(s -> {
					String v = s.startsWith("#") ? s.substring(1) : s;
					if (v.length() == 6) try { c.shieldColor = Integer.parseInt(v, 16); } catch (NumberFormatException ignored) {}
				});
				shieldSwatchY = y;
			}
			case SOUNDS -> {
				CustomSounds.Slot[] slots = CustomSounds.Slot.values();
				for (CustomSounds.Slot slot : slots) {
					ButtonWidget play = button(x + w - 166, y, 20, "▶", () -> CustomSounds.preview(slot));
					play.active = slot.get(c) != null;
					button(x + w - 142, y, 80, "Upload...", () -> CustomSounds.pickFile(slot, msg -> { if (msg != null) ts().notice(msg); reopen(); }));
					button(x + w - 58, y, 58, "Reset", () -> { CustomSounds.reset(slot); reopen(); });
					y += 24;
				}
				slider(x, y, h2, 0, 2, c.customSoundVolume, v -> "Custom sounds: " + Math.round(v * 100) + "%", v -> c.customSoundVolume = (float) v);
				button(x2, y, h2, "Open sounds folder", () -> {
					try { Files.createDirectories(CustomSounds.soundsDir()); Util.getOperatingSystem().open(CustomSounds.soundsDir()); } catch (Exception ignored) {}
				});
				y += 22;
				slider(x, y, h2, 0, 2, c.micVolume, v -> "Mic: " + Math.round(v * 100) + "%", v -> c.micVolume = (float) v);
				slider(x2, y, h2, 0, 2, c.voiceVolume, v -> "Teammates' voice: " + Math.round(v * 100) + "%", v -> c.voiceVolume = (float) v);
			}
			case PRIVACY -> {
				String[] labels = {"Health", "Armor", "Effects", "Item counters", "Inventory", "Coordinates", "Distance", "Server", "Dimension", "Stats"};
				String[] keys = {"health", "armor", "effects", "counters", "inventory", "coords", "distance", "server", "dimension", "stats"};
				List<TeamStore.Member> list = mates();
				if (privacyMate != null && !ts().members.containsKey(privacyMate)) privacyMate = null;
				String who = privacyMate == null ? "Everyone" : ts().nameOf(privacyMate);
				button(x, y, w, "Rules for: " + who + "  (click to change)", () -> {
					int idx = -1;
					for (int i = 0; i < list.size(); i++) if (list.get(i).uuid.equals(privacyMate)) idx = i;
					privacyMate = idx + 1 >= list.size() ? null : list.get(idx + 1).uuid;
					reopen();
				});
				y += 24;
				for (int i = 0; i < labels.length; i++) {
					String k = keys[i];
					int xx = x + (i % 2) * (h2 + 4), yy = y + (i / 2) * 21;
					if (privacyMate == null) {
						toggle(xx, yy, h2, "Share " + labels[i], () -> shareGet(c, k), v -> shareSet(c, k, v));
					} else {
						String u = privacyMate;
						toggle(xx, yy, h2, "Share " + labels[i], () -> !c.hideFrom.getOrDefault(u, List.of()).contains(k), v -> {
							List<String> l = new ArrayList<>(c.hideFrom.getOrDefault(u, List.of()));
							if (v) l.remove(k); else if (!l.contains(k)) l.add(k);
							if (l.isEmpty()) c.hideFrom.remove(u); else c.hideFrom.put(u, l);
						});
					}
				}
				if (privacyMate == null) {
					int yy = y + 5 * 21 + 4;
					toggle(x, yy, h2, "Share chests (stash)", () -> c.shareStash, v -> c.shareStash = v);
					toggle(x2, yy, h2, "Team can watch anytime", () -> c.shareScreenNoAsk, v -> c.shareScreenNoAsk = v);
					toggle(x, yy + 21, h2, "Share Litematica", () -> c.shareLitematica, v -> c.shareLitematica = v);
					toggle(x2, yy + 21, h2, "Control without asking", () -> c.controlNoAsk, v -> c.controlNoAsk = v);
					toggle(x, yy + 42, h2, "10s wait between watch asks", () -> c.shareAskCooldown, v -> c.shareAskCooldown = v);
					toggle(x2, yy + 42, h2, "Direct screen share", () -> c.directLines, v -> { c.directLines = v; if (!v) dev.luca.deflink.stream.Lines.reset(); });
				}
			}
			case KEYS -> {
				// every Deflink key, changeable right here: click, then press a key (Esc = no key)
				for (net.minecraft.client.option.KeyBinding kb : DeflinkClient.allKeys()) {
					String name = Text.translatable(kb.getId()).getString();
					boolean waiting = kb == rebinding;
					String keyName = waiting ? "> press a key <" : kb.isUnbound() ? "(none)" : kb.getBoundKeyLocalizedText().getString();
					ButtonWidget b = button(x + w - 128, y, 100, keyName, () -> { rebinding = kb; reopen(); });
					b.active = !waiting;
					button(x + w - 26, y, 26, "↺", () -> {
						kb.setBoundKey(kb.getDefaultKey());
						net.minecraft.client.option.KeyBinding.updateKeysByCode();
						client.options.write();
						reopen();
					});
					keyRows.add(new Object[]{name, y});
					y += 20;
				}
			}
		}
		// small screens: what doesn't fit scrolls with the mouse wheel instead of spilling over other things
		int limit = py + ph - 4, maxBottom = 0;
		List<net.minecraft.client.gui.Element> kids = new ArrayList<>(children());
		for (int i = firstKid; i < kids.size(); i++) {
			if (!(kids.get(i) instanceof net.minecraft.client.gui.widget.ClickableWidget cw)) continue;
			maxBottom = Math.max(maxBottom, cw.getY() + cw.getHeight() + settingsScroll);
			if (cw.getY() < top || cw.getY() + cw.getHeight() > limit) { cw.visible = false; cw.active = false; }
		}
		settingsMaxScroll = Math.max(0, maxBottom - limit);
		if (settingsScroll > settingsMaxScroll) { settingsScroll = settingsMaxScroll; reopenSoon = true; }
		settingsArea = new int[]{x, top, w, limit - top};
	}

	private static int settingsScroll = 0;
	private static Page scrollPage = null;
	private int settingsMaxScroll = 0;
	private int[] settingsArea;
	private boolean reopenSoon;

	private int shieldSwatchY, lookY, lookNoteY;
	private static net.minecraft.client.option.KeyBinding rebinding;
	private final List<Object[]> keyRows = new ArrayList<>();

	private static boolean shareGet(Config c, String k) {
		return switch (k) {
			case "health" -> c.shareHealth; case "armor" -> c.shareArmor; case "effects" -> c.shareEffects; case "counters" -> c.shareCounters;
			case "inventory" -> c.shareInventory; case "coords" -> c.shareCoords; case "distance" -> c.shareDistance; case "server" -> c.shareServer;
			case "dimension" -> c.shareDimension; default -> c.shareStats;
		};
	}

	private static void shareSet(Config c, String k, boolean v) {
		switch (k) {
			case "health" -> c.shareHealth = v; case "armor" -> c.shareArmor = v; case "effects" -> c.shareEffects = v; case "counters" -> c.shareCounters = v;
			case "inventory" -> c.shareInventory = v; case "coords" -> c.shareCoords = v; case "distance" -> c.shareDistance = v; case "server" -> c.shareServer = v;
			case "dimension" -> c.shareDimension = v; default -> c.shareStats = v;
		}
	}

	private static MateState preview;

	private static MateState previewMate() {
		if (preview == null) {
			MateState m = new MateState("preview");
			m.name = "Steve";
			m.maxHp = 20;
			m.absorption = 4;
			m.armor[0] = new ItemStack(net.minecraft.item.Items.NETHERITE_HELMET);
			m.armor[1] = new ItemStack(net.minecraft.item.Items.DIAMOND_CHESTPLATE);
			m.armor[2] = new ItemStack(net.minecraft.item.Items.NETHERITE_LEGGINGS);
			m.armor[3] = new ItemStack(net.minecraft.item.Items.DIAMOND_BOOTS);
			m.armor[1].setDamage(m.armor[1].getMaxDamage() * 7 / 10);
			m.armor[3].setDamage(m.armor[3].getMaxDamage() / 4);
			m.totems = 3; m.pearls = 12; m.carts = 0; m.gapples = 20; m.crystals = 32;
			m.hotbar = new ArrayList<>(List.of(new ItemStack(net.minecraft.item.Items.NETHERITE_SWORD), new ItemStack(net.minecraft.item.Items.MACE),
					new ItemStack(net.minecraft.item.Items.ENDER_PEARL, 12), new ItemStack(net.minecraft.item.Items.GOLDEN_APPLE, 20),
					new ItemStack(net.minecraft.item.Items.TOTEM_OF_UNDYING), new ItemStack(net.minecraft.item.Items.WIND_CHARGE, 32),
					new ItemStack(net.minecraft.item.Items.COBWEB, 16), new ItemStack(net.minecraft.item.Items.WATER_BUCKET), new ItemStack(net.minecraft.item.Items.OAK_PLANKS, 64)));
			MateState.Effect e = new MateState.Effect();
			e.id = "minecraft:speed"; e.amp = 1; e.dur = 600;
			m.effects.add(e);
			preview = m;
		}
		return preview;
	}

	private void renderSettings(DrawContext ctx) {
		Config c = cfg();
		int x = px + 112, top = py + 38;
		if (reopenSoon) { reopenSoon = false; client.execute(this::reopen); }
		if (settingsMaxScroll > 0 && settingsArea != null) {
			// a thin scroll bar at the right edge of the settings
			int bx = settingsArea[0] + settingsArea[2] + 2, by = settingsArea[1], bh = settingsArea[3];
			int knob = Math.max(12, bh * bh / (bh + settingsMaxScroll));
			int ky = by + (bh - knob) * settingsScroll / settingsMaxScroll;
			ctx.fill(bx, by, bx + 2, by + bh, 0x30FFFFFF);
			ctx.fill(bx, ky, bx + 2, ky + knob, dev.luca.deflink.ui.Theme.acc(0xC0));
		}
		{
			// a short intro for the page, under the page list
			int iy = settingsIntroY;
			ctx.fill(px + 8, iy - 3, px + 104, iy - 2, 0x22FFFFFF);
			for (OrderedText line : textRenderer.wrapLines(Text.literal(pageIntro(page)), 94)) {
				if (iy > py + ph - 12) break;
				ctx.drawText(textRenderer, line, px + 9, iy, DIM, false);
				iy += 10;
			}
		}
		switch (page) {
			case WHEEL -> ctx.drawText(textRenderer, "Quick messages (hold V, release to send):", x, top, MUT, false);
			case SHIELD -> {
				for (int i = 0; i < SWATCHES.length; i++) {
					int sx = x + i * 18;
					if ((c.shieldColor & 0xFFFFFF) == SWATCHES[i]) ctx.fill(sx - 1, shieldSwatchY - 1, sx + 17, shieldSwatchY + 17, 0xFFFFFFFF);
					ctx.fill(sx, shieldSwatchY, sx + 16, shieldSwatchY + 16, 0xFF000000 | SWATCHES[i]);
				}
				float a = c.shieldEnabled ? 1f - Math.max(0f, Math.min(0.9f, c.shieldTransparency)) : 1f;
				ShieldPreview.draw(ctx, px + pw - 50, top + 150, c.shieldEnabled ? c.shieldColor : 0xFFFFFF, a);
			}
			case SOUNDS -> {
				int y = top;
				for (CustomSounds.Slot slot : CustomSounds.Slot.values()) {
					String f = slot.get(c);
					ctx.drawText(textRenderer, slot.label, x, y + 6, TXT, false);
					ctx.drawText(textRenderer, f == null ? "Default" : f, x + 80, y + 6, f == null ? DIM : 0xFF8CDC8C, false);
					y += 24;
				}
			}
			case PRIVACY -> {
				int ty = py + ph - 25;
				for (var l : textRenderer.wrapLines(Text.literal("Direct screen share is faster, but that teammate's PC sees your internet address."), px + pw - x - 8)) { ctx.drawText(textRenderer, l, x, ty, MUT, false); ty += 10; }
			}
			case LOOK -> {
				int w = pw - 120, cols = w >= 500 ? 6 : w >= 380 ? 5 : 4, tw = (w - 3 * (cols - 1)) / cols;
				double mxx = client.mouse.getScaledX(client.getWindow()), myy = client.mouse.getScaledY(client.getWindow());
				ctx.enableScissor(x - 2, top, x + w + 2, py + ph - 4);
				ctx.drawText(textRenderer, "Theme", x, lookY + 1, ACC, true);
				for (int i = 0; i <= Theme.ALL.length; i++) {
					boolean auto = i == 0;
					Theme.Look l = auto ? Theme.look() : Theme.ALL[i - 1];
					boolean on = c.theme.equals(auto ? "auto" : l.id());
					int bx = x + i % cols * (tw + 3), by = lookY + 12 + i / cols * 49;
					boolean hov = mxx >= bx && mxx < bx + tw && myy >= by && myy < by + 46;
					ctx.fill(bx, by, bx + tw, by + 46, on ? ACC : hov ? 0xFFB8BAC4 : 0xFF08080A);
					Scene.banner(ctx, l.id(), bx + 1, by + 1, tw - 2, 44, 0.45f);
					ctx.fillGradient(bx + 1, by + 24, bx + tw - 1, by + 45, 0x00000000, 0xE0000000);
					ctx.drawCenteredTextWithShadow(textRenderer, textRenderer.trimToWidth(auto ? "Where I am" : l.name(), tw - 4), bx + tw / 2, by + 35, on ? ACC : 0xFFFFFFFF);
				}
				ctx.disableScissor();
				if (lookNoteY < py + ph - 24) ctx.drawText(textRenderer, textRenderer.trimToWidth("Lite mode: no animations, no cosmetics, simpler HUD and lighter screen share.", w), x, lookNoteY, DIM, false);
			}
			case ABOVE -> {
				// live preview: a little scene with your own player and the card above their head, drawn exactly like in game
				int bx = px + pw - 132, by = top, bw = 124, bh = ph - 40;
				ctx.fill(bx, by, bx + bw, by + bh, 0xFF000000);
				for (int i = 1; i < bh - 1; i++) { // evening sky
					float f = i / (float) bh;
					int r = (int) (0x22 + 0x40 * f), g = (int) (0x2C + 0x38 * f), b2 = (int) (0x48 + 0x30 * f);
					ctx.fill(bx + 1, by + i, bx + bw - 1, by + i + 1, 0xFF000000 | r << 16 | g << 8 | b2);
				}
				int ground = by + bh - 22;
				ctx.fill(bx + 1, ground, bx + bw - 1, ground + 3, 0xFF5DA03A);
				ctx.fill(bx + 1, ground + 3, bx + bw - 1, by + bh - 1, 0xFF6B4A2E);
				ctx.drawText(textRenderer, "Preview", bx + 4, by + 4, 0xFFB8BAC0, true);
				MateState fake = previewMate();
				long t = System.currentTimeMillis();
				fake.hp = 8 + (float) (Math.sin(t / 900.0) * 6 + 6); // so you can see it change
				fake.selected = (int) (t / 1500 % 9);
				fake.hand = fake.hotbar.get(fake.selected);
				int size = Math.max(22, Math.min(40, (bh - 60) / 4));
				int headTop = ground - (int) (1.9f * size);
				boolean drewPlayer = false;
				if (client.player != null) {
					try {
						net.minecraft.client.render.entity.state.EntityRenderState st;
			Cosmetics.dolling = true;
			try { st = dev.luca.deflink.mixin.InventoryScreenInvoker.deflink$renderState(client.player); } finally { Cosmetics.dolling = false; }
			// the figure has its own emote and try-on look, apart from the real you in the world
			if (st instanceof net.minecraft.client.render.entity.state.PlayerEntityRenderState ps) {
				ps.id = Cosmetics.DOLL;
				ps.isInSneakingPose = false;
				ps.pose = net.minecraft.entity.EntityPose.STANDING;
			}
						if (st instanceof net.minecraft.client.render.entity.state.LivingEntityRenderState l) {
							l.bodyYaw = 200;
							l.relativeHeadYaw = 0;
							l.pitch = 0;
						}
						org.joml.Quaternionf rot = new org.joml.Quaternionf().rotateZ((float) Math.PI);
						org.joml.Quaternionf cam = new org.joml.Quaternionf().rotateX((float) Math.toRadians(6));
						rot.mul(cam);
						ctx.addEntity(st, size, new org.joml.Vector3f(0, st.height / 2f + 0.0625f, 0), rot, cam,
								bx + 1, headTop - 4, bx + bw - 1, ground + 2);
						drewPlayer = true;
					} catch (Throwable ignored) {}
				}
				if (!drewPlayer) { // no world yet: a simple Steve
					int fx = bx + bw / 2, u = Math.max(1, (ground - headTop) / 32), top0 = ground - 32 * u;
					ctx.fill(fx - 4 * u, top0, fx + 4 * u, top0 + 8 * u, 0xFFC8A07A);          // head
					ctx.fill(fx - 2 * u, top0 + 3 * u, fx - u, top0 + 4 * u, 0xFF3A2A60);       // eyes
					ctx.fill(fx + u, top0 + 3 * u, fx + 2 * u, top0 + 4 * u, 0xFF3A2A60);
					ctx.fill(fx - 8 * u, top0 + 8 * u, fx - 4 * u, top0 + 20 * u, 0xFFC8A07A); // arms
					ctx.fill(fx + 4 * u, top0 + 8 * u, fx + 8 * u, top0 + 20 * u, 0xFFC8A07A);
					ctx.fill(fx - 4 * u, top0 + 8 * u, fx + 4 * u, top0 + 20 * u, 0xFF3A8FB7);  // shirt
					ctx.fill(fx - 4 * u, top0 + 20 * u, fx + 4 * u, ground, 0xFF3A3A9A);         // legs
				}
				if (c.cardStyle != Config.CardStyle.OFF) TeamHud.card(ctx, textRenderer, fake, new double[]{bx + bw / 2.0, headTop - 4, 6}, c);
				else ctx.drawCenteredTextWithShadow(textRenderer, "Off", bx + bw / 2, by + bh / 2, MUT);
			}
			case KEYS -> {
				for (Object[] r : keyRows) if ((Integer) r[1] >= py + 34 && (Integer) r[1] + 18 < py + ph - 4) ctx.drawText(textRenderer, textRenderer.trimToWidth((String) r[0], px + pw - 146 - x), x, (Integer) r[1] + 5, TXT, false);
			}
			default -> {}
		}
	}


	// ================================================================== false: wardrobe & emotes

	private String ctx2Label = "";
	private static Catalog.Slot wardSlot = Catalog.Slot.WINGS;
	private static float spin = 200f;
	private static boolean dragging;
	private static long lastDrag;
	private static String wardStatus = "";
	private int itemsY;
	private final List<Object[]> iconSpots = new ArrayList<>(); // {ItemStack, x, y, wornFlag}

	private int[] previewBox() { return new int[]{px + 8, py + 40, px + 8 + pvw(), py + ph - 8}; }

	/** The figure gives way when the window is small. */
	private int pvw() { return pw < 500 ? 96 : 142; }

	/** Your own player, turning slowly (drag to turn), wearing your cosmetics. */
	private void preview(DrawContext ctx) {
		int[] b = previewBox();
		well(ctx, b[0], b[1], b[2], b[3]);
		if (client.player == null) {
			ctx.drawCenteredTextWithShadow(textRenderer, "Join a world", (b[0] + b[2]) / 2, (b[1] + b[3]) / 2 - 6, MUT);
			ctx.drawCenteredTextWithShadow(textRenderer, "to see yourself", (b[0] + b[2]) / 2, (b[1] + b[3]) / 2 + 5, MUT);
			return;
		}
		if (!dragging && System.currentTimeMillis() - lastDrag > 2500) spin += 0.4f;
		try {
			var st = dev.luca.deflink.mixin.InventoryScreenInvoker.deflink$renderState(client.player);
			if (st instanceof net.minecraft.client.render.entity.state.LivingEntityRenderState l) {
				l.bodyYaw = spin;
				l.relativeHeadYaw = 0;
				l.pitch = 0;
			}
			int size = Math.min(60, (b[3] - b[1]) / 3);
			org.joml.Quaternionf rot = new org.joml.Quaternionf().rotateZ((float) Math.PI);
			org.joml.Quaternionf cam = new org.joml.Quaternionf().rotateX((float) Math.toRadians(8));
			rot.mul(cam);
			String pet = Cosmetics.dollProfile().get(Catalog.Slot.PET);
			int shift = pet.isEmpty() ? 0 : 26; // make room for the pet
			ctx.addEntity(st, size, new org.joml.Vector3f(0, st.height / 2f + 0.0625f, 0), rot, cam, b[0] + 1, b[1] + 1, b[2] - 1 - shift, b[3] - 1);
			float[] ps = new float[2];
			var pst = pet.isEmpty() ? null : dev.luca.deflink.cosmetics.Pets.doll(pet, spin, ps);
			if (pst != null) {
				// the pet stands (or floats) at its owner's side
				boolean fly = dev.luca.deflink.cosmetics.Pets.kindOf(pet).fly();
				int feet = (b[1] + b[3]) / 2 + (int) (size * st.height / 2);
				int cy = feet - (int) (size * (fly ? 1.7f : ps[1] / 2));
				if (fly) cy += (int) (Math.sin(System.currentTimeMillis() / 420.0) * 3);
				int hw = 30, cx = b[2] - 23;
				ctx.addEntity(pst, size * ps[0] * 0.8f, new org.joml.Vector3f(0, ps[1] / 2 / ps[0], 0), rot, cam, cx - hw, cy - hw, cx + hw, cy + hw);
			}
		} catch (Throwable t) {
			ctx.drawCenteredTextWithShadow(textRenderer, "Preview unavailable", (b[0] + b[2]) / 2, (b[1] + b[3]) / 2, MUT);
		}
		ctx.drawCenteredTextWithShadow(textRenderer, "drag to turn", (b[0] + b[2]) / 2, b[3] - 12, DIM);
	}

	private static boolean wardSets = false;
	private final List<int[]> colorSpots = new ArrayList<>();

	private static dev.luca.deflink.cosmetics.CosmeticModel modelOf(Catalog.Slot slot, String id) {
		String n = dev.luca.deflink.cosmetics.CosmeticsFeature.model(slot, id);
		return n == null ? null : dev.luca.deflink.cosmetics.CosmeticModel.get(n);
	}
	private static int wardScroll = 0;
	private int[] wardRows;

	private static int wardScrollTo(Catalog.Entry e) {
		int i = 1;
		for (Catalog.Entry x : Catalog.ALL) {
			if (x.slot() != e.slot()) continue;
			if (x == e) break;
			i++;
		}
		return Math.max(0, i / 3 - 2);
	}

	static net.minecraft.item.Item slotIcon(Catalog.Slot s) {
		return switch (s) {
			case WINGS -> Items.ELYTRA; case BACK -> Items.BUNDLE; case TAIL -> Items.STRING; case HEAD -> Items.GOLDEN_HELMET;
			case HALO -> Items.GLOWSTONE_DUST; case FACE -> Items.CARVED_PUMPKIN; case CAPE -> Items.WHITE_BANNER;
			case AURA -> Items.BLAZE_POWDER; case TRAIL -> Items.FIREWORK_ROCKET; case BODY -> Items.GLOW_INK_SAC; case KILL -> Items.NETHERITE_SWORD; case PET -> Items.AXOLOTL_BUCKET;
		};
	}

	static String slotIntro(Catalog.Slot s) {
		return switch (s) {
			case WINGS -> "Animated wings on your back. They flap when you fly or glide.";
			case BACK -> "Things you carry on your back: bags, a jetpack, a guitar, a sword.";
			case TAIL -> "A tail that sways as you walk.";
			case HEAD -> "Hats, horns, ears and helmets.";
			case HALO -> "A glowing ring or crown floating above your head.";
			case FACE -> "Glasses, masks and other face items.";
			case CAPE -> "Capes, including your own picture or GIF.";
			case AURA -> "Particles that float around you.";
			case TRAIL -> "Particles left behind where you walk.";
			case BODY -> "Effects on your whole body: outline, afterimages, footprints.";
			case KILL -> "Plays where something you killed died. Others with Deflink see it.";
			case PET -> "A small friend that follows you around.";
		};
	}
	private TextFieldWidget setName;

	private void initWardrobe(int top) {
		int x0 = px + pvw() + 16, w = pw - pvw() - 24;
		Catalog.Slot[] slots = Catalog.Slot.values();
		// one row of icon buttons; the chosen category's name and a short intro sit under it
		int n = slots.length + 1, cw = (w - 2 * (n - 1)) / n;
		for (int i = 0; i < n; i++) {
			int bx = x0 + i * (cw + 2);
			if (i == slots.length) {
				ButtonWidget b = addDrawableChild(DButton.make(Text.literal(""), x -> { wardSets = true; reopen(); })
						.icon(new ItemStack(Items.ARMOR_STAND)).tooltip(net.minecraft.client.gui.tooltip.Tooltip.of(Text.literal("Sets")))
						.dimensions(bx, top, cw, 20).build());
				b.active = !wardSets;
				break;
			}
			Catalog.Slot sl = slots[i];
			ButtonWidget b = addDrawableChild(DButton.make(Text.literal(""), x -> { wardSlot = sl; wardSets = false; wardScroll = 0; reopen(); })
					.icon(new ItemStack(slotIcon(sl))).tooltip(net.minecraft.client.gui.tooltip.Tooltip.of(Text.literal(sl.label)))
					.dimensions(bx, top, cw, 20).build());
			b.active = wardSets || sl != wardSlot;
		}
		if (wardSets) { initSets(top + 44, x0, w); return; }
		int y = top + 44;
		iconSpots.clear();
		Profile mine = Cosmetics.mine();
		String worn = mine.get(wardSlot);
		tryOn.clear();
		List<Catalog.Entry> list = new ArrayList<>();
		for (Catalog.Entry e : Catalog.ALL) if (e.slot() == wardSlot) list.add(e);
		int cols = list.size() > 9 && w >= 300 ? 3 : 2;
		int bw = (w - 2 * (cols - 1)) / cols;
		// a scrolling grid: only the rows that fit are made, the mouse wheel moves it
		CosmeticModel tm = worn.isEmpty() ? null : modelOf(wardSlot, worn);
		boolean tintable = tm != null && tm.tints != null;
		int extra = (wardSlot == Catalog.Slot.CAPE || wardSlot == Catalog.Slot.KILL || wardSlot == Catalog.Slot.PET) ? 24 : 0;
		if (tintable) extra += 24;
		int maxY = py + ph - 44 - extra;
		int rowsFit = Math.max(1, (maxY - y) / 21);
		int total = list.size() + 1, rows = (total + cols - 1) / cols;
		wardScroll = Math.max(0, Math.min(wardScroll, rows - rowsFit));
		wardRows = new int[]{y, Math.min(rows, rowsFit) * 21, rows, rowsFit, x0, w};
		for (int idx = 0; idx < total; idx++) {
			int row = idx / cols - wardScroll;
			if (row < 0 || row >= rowsFit) continue;
			int bx = x0 + (idx % cols) * (bw + 2), by = y + row * 21;
			if (idx == 0) {
				button(bx, by, bw, worn.isEmpty() ? "None  ✔" : "None", () -> { Cosmetics.wear(wardSlot, ""); reopen(); });
				continue;
			}
			Catalog.Entry e = list.get(idx - 1);
			boolean on = e.id().equals(worn);
			Runnable act = e.id().equals("custom")
					? () -> { if (Config.get().capeHash.isEmpty()) chooseCape(); else { Cosmetics.wear(Catalog.Slot.CAPE, "custom"); reopen(); } }
					: () -> { Cosmetics.wear(wardSlot, e.id()); reopen(); };
			tryOn.add(new Object[]{addDrawableChild(DButton.make(Text.literal(e.name() + (on ? "  ✔" : "")), b -> act.run())
					.icon(new ItemStack(e.icon())).dimensions(bx, by, bw, 20).build()), e.id()});
		}
		y += Math.min(rows, rowsFit) * 21 + 4;
		colorSpots.clear();
		if (tintable) {
			// recolour what you're wearing: main and accent colour
			int cw2 = (w - 4) / 3;
			int[] cur = mine.colors(wardSlot);
			for (int k = 0; k < 2; k++) {
				final int which = k;
				int col = cur != null && cur[k] >= 0 ? cur[k] : tm.tints[k];
				int bx = x0 + k * (cw2 + 2);
				button(bx, y, cw2, (k == 0 ? "Main" : "Accent") + " colour", () -> client.setScreen(new ColorPickerScreen(this,
						(which == 0 ? "Main" : "Accent") + " colour", col, rgb -> Cosmetics.setColor(wardSlot, which, rgb))));
				colorSpots.add(new int[]{bx + 4, y + 5, col});
			}
			button(x0 + 2 * (cw2 + 2), y, w - 2 * (cw2 + 2), "Original colours", () -> {
				Cosmetics.setColor(wardSlot, 0, -1);
				Cosmetics.setColor(wardSlot, 1, -1);
				reopen();
			});
			y += 24;
		}
		bw = (w - 2) / 2;
		if (wardSlot == Catalog.Slot.CAPE) {
			button(x0, y, bw, "Choose picture...", this::chooseCape);
			itemsY = y + 24;
		} else if (wardSlot == Catalog.Slot.KILL) {
			Config kc = cfg();
			toggle(x0, y, bw, "On mob kills", () -> kc.killFxMobs, v -> kc.killFxMobs = v);
			toggle(x0 + bw + 2, y, bw, "Kill streaks", () -> kc.killStreaks, v -> kc.killStreaks = v);
			itemsY = y + 24;
		} else if (wardSlot == Catalog.Slot.PET) {
			Config pc = cfg();
			TextFieldWidget nf = field(x0, y + 1, bw, pc.petName, "Name your pet");
			nf.setMaxLength(16);
			nf.setChangedListener(v -> { pc.petName = v; petNameChanged = System.currentTimeMillis(); });
			itemsY = y + 24;
		} else itemsY = y;
		Config c = cfg();
		int by = py + ph - 28;
		toggle(x0, by, bw, "Others' cosmetics", () -> c.showCosmetics, v -> c.showCosmetics = v);
		toggle(x0 + bw + 2, by, bw, "Only teammates'", () -> c.cosmeticsTeamOnly, v -> c.cosmeticsTeamOnly = v);
	}

	private void initSets(int y, int x0, int w) {
		iconSpots.clear();
		Config c = cfg();
		setName = new DField(textRenderer, x0, y, w - 84, 18, Text.literal("Set name"));
		setName.setPlaceholder(Text.literal("Name this look (e.g. PvP)"));
		setName.setMaxLength(24);
		addDrawableChild(setName);
		button(x0 + w - 80, y - 1, 80, "Save current", () -> {
			String n = setName.getText().trim();
			if (n.isEmpty()) n = "Set " + (c.outfits.size() + 1);
			Cosmetics.saveSet(n);
			reopen();
		});
		y += 24;
		for (String name : new ArrayList<>(c.outfits.keySet())) {
			if (y > py + ph - 56) break;
			Map<String, String> items = c.outfits.get(name);
			button(x0, y, w - 50, name + "  (" + items.size() + " items)", () -> { Cosmetics.wearSet(name); reopen(); });
			button(x0 + w - 46, y, 46, "Delete", () -> { c.outfits.remove(name); Config.save(); reopen(); });
			y += 22;
		}
		int by = py + ph - 28, bw = (w - 2) / 2;
		toggle(x0, by, bw, "Hide in fights", () -> c.hideCosmeticsInFights, v -> c.hideCosmeticsInFights = v);
		toggle(x0 + bw + 2, by, bw, "Emote camera", () -> c.emoteCamera, v -> c.emoteCamera = v);
	}

	/** The item buttons on this page: what the mouse is over is tried on by the figure. */
	private final List<Object[]> tryOn = new ArrayList<>();

	private void renderWardrobe(DrawContext ctx, int mouseX, int mouseY) {
		String over = "";
		if (!wardSets) for (Object[] o : tryOn) if (((ButtonWidget) o[0]).isMouseOver(mouseX, mouseY)) over = (String) o[1];
		if (over.isEmpty() || over.equals("custom")) Cosmetics.doll(null, "", ""); else Cosmetics.doll(wardSlot, over, "");
		preview(ctx);
		{
			// category name + a short intro under the icon row
			int hx = px + pvw() + 16, hw = pw - pvw() - 24, hy = py + 38 + 23;
			String name = wardSets ? "Sets" : wardSlot.label;
			String intro = wardSets ? "Save everything you're wearing as a set, wear it in one click." : slotIntro(wardSlot);
			ctx.drawText(textRenderer, name, hx, hy, ACC, true);
			ctx.drawText(textRenderer, fits(hw - textRenderer.getWidth(name) - 8, intro, intro.contains(". ") ? intro.substring(0, intro.indexOf(". ") + 1) : intro), hx + textRenderer.getWidth(name) + 6, hy, MUT, false);
			ctx.fill(hx, hy + 11, hx + hw, hy + 12, 0x22FFFFFF);
		}
		if (wardSets) {
			int x0 = px + pvw() + 16;
			if (cfg().outfits.isEmpty()) ctx.drawText(textRenderer, "No sets yet: put things on, name it, Save.", x0, py + 104, MUT, false);
			ctx.drawText(textRenderer, "Click a set to wear it all at once.", x0, py + ph - 40, DIM, false);
			return;
		}
		for (Object[] o : iconSpots) {
			int x = (Integer) o[1], y = (Integer) o[2];
			ctx.drawItem((ItemStack) o[0], x, y);
		}
		if (wardRows != null && wardRows[2] > wardRows[3]) {
			// scroll bar on the right of the grid
			int bx = wardRows[4] + wardRows[5] + 2, by = wardRows[0], bh = wardRows[1] - 2;
			ctx.fill(bx, by, bx + 2, by + bh, 0x30FFFFFF);
			int th = Math.max(10, bh * wardRows[3] / wardRows[2]);
			int ty = by + (bh - th) * wardScroll / Math.max(1, wardRows[2] - wardRows[3]);
			ctx.fill(bx, ty, bx + 2, ty + th, ACC);
		}
		int x0 = px + pvw() + 16, w = pw - pvw() - 24;
		if (wardSlot == Catalog.Slot.CAPE) {
			ctx.drawText(textRenderer, "or drop a PNG / GIF on this window", x0 + (w - 2) / 2 + 6, itemsY - 18, MUT, false);
			if (!wardStatus.isEmpty()) ctx.drawText(textRenderer, textRenderer.trimToWidth(wardStatus, w), x0, itemsY, wardStatus.startsWith("Done") ? 0xFF7CE07C : 0xFFFF8080, false);
		}
		if (wardSlot == Catalog.Slot.PET) {
			ctx.drawText(textRenderer, fits(w / 2 - 8, "your team sees the name too", "your team sees it"), x0 + (w - 2) / 2 + 6, itemsY - 18, MUT, false);
			if (petNameChanged > 0 && System.currentTimeMillis() - petNameChanged > 800) { petNameChanged = 0; Cosmetics.changed(); }
		}
		String hint = switch (wardSlot) {
			case PET -> "Crouch and look at a pet to stroke it. It dances when you dance.";
			case WINGS -> "Wings flap and spread when you fly or fall.";
			case AURA -> "Particles around you (others see them too).";
			case TRAIL -> "Particles behind you when you move.";
			case HALO -> "Floats above your head (and your hat).";
			case KILL -> cfg().killFxMobs ? "Plays where players and mobs you kill die (others see it)." : "Plays where players you kill die (others see it).";
			default -> "Every Deflink player sees what you wear.";
		};
		ctx.drawText(textRenderer, fits(w, hint, hint.contains(". ") ? hint.substring(0, hint.indexOf(". ") + 1) : hint), x0, py + ph - 40, DIM, false);
	}

	/** Pick a picture file for the cape (the system file picker). */
	private void chooseCape() {
		// the file window waits for you, so it gets its own thread (else the game would freeze behind it)
		if (picking) return;
		picking = true;
		Thread t = new Thread(() -> { try { pickCape(); } finally { picking = false; } }, "Deflink file picker");
		t.setDaemon(true);
		t.start();
	}

	private static volatile boolean picking;

	private void pickCape() {
		try (org.lwjgl.system.MemoryStack stack = org.lwjgl.system.MemoryStack.stackPush()) {
			org.lwjgl.PointerBuffer filters = stack.mallocPointer(4);
			for (String f : new String[]{"*.png", "*.gif", "*.jpg", "*.jpeg"}) filters.put(stack.UTF8(f));
			filters.flip();
			String file = org.lwjgl.util.tinyfd.TinyFileDialogs.tinyfd_openFileDialog("Pick a cape picture", null, filters, "Pictures (PNG, GIF, JPG)", false);
			if (file != null) client.execute(() -> useCapeFile(java.nio.file.Path.of(file)));
		} catch (Throwable t) {
			wardStatus = "No file picker here: drop the picture on this window instead";
		}
	}

	private void useCapeFile(java.nio.file.Path f) {
		String err = CapeTextures.useFile(f);
		wardStatus = err == null ? "Done! Your cape is on (everyone with Deflink sees it)" : err;
		wardSlot = Catalog.Slot.CAPE;
		reopen();
	}

	@Override
	public void onFilesDropped(List<java.nio.file.Path> paths) {
		if (paths.isEmpty()) return;
		if (tab == Tab.WARDROBE) useCapeFile(paths.get(0));
		if (tab == Tab.PVP && view(tab) instanceof FightsView v) v.dropped(paths);
	}

	/** When the pet's name was last typed in (sent once you stop typing). */
	private static long petNameChanged;

	private static void leaveDoll() {
		if (petNameChanged > 0) { petNameChanged = 0; Cosmetics.changed(); }
		Cosmetics.doll(null, "", "");
	}

	private static int wheelSlot = -1, wheelPage = 0, emoteScroll = 0;
	private static String emoteGroup = "All";
	private static final String[] GROUPS = {"All", "Feelings", "Dances", "Moves", "Chill", "For two"};
	private int[] emoteRows;
	private int emoteWheelY;
	private final List<Object[]> emoteButtons = new ArrayList<>();

	/** The longest of these that fits (longest first), so nothing is cut off in the middle of a word. */
	private String fits(int width, String... texts) {
		for (String t : texts) if (textRenderer.getWidth(t) <= width) return t;
		String t = texts[texts.length - 1];
		while (textRenderer.getWidth(t) > width && t.lastIndexOf(' ') > 0) t = t.substring(0, t.lastIndexOf(' '));
		return t;
	}

	private void initEmotes(int top) {
		int x0 = px + pvw() + 16, w = pw - pvw() - 24;
		iconSpots.clear();
		emoteButtons.clear();
		Config c = cfg();
		// groups
		int words = 0, gx = x0;
		for (String g : GROUPS) words += textRenderer.getWidth(g);
		float pad = (w - 2 * (GROUPS.length - 1) - words) / (float) GROUPS.length;
		for (int i = 0; i < GROUPS.length; i++) {
			String g = GROUPS[i];
			int gw = i == GROUPS.length - 1 ? x0 + w - gx : Math.round(textRenderer.getWidth(g) + pad);
			ButtonWidget b = ibutton(gx, top + 13, gw, 16, null, g, () -> { emoteGroup = g; emoteScroll = 0; reopen(); });
			b.active = !g.equals(emoteGroup);
			gx += gw + 2;
		}
		List<Catalog.Emote> list = new ArrayList<>();
		for (Catalog.Emote e : Catalog.EMOTES) if (emoteGroup.equals("All") || Catalog.group(e.id()).equals(emoteGroup)) list.add(e);
		if (emoteGroup.equals("All") || emoteGroup.equals("For two")) list.addAll(java.util.Arrays.asList(Catalog.DUO));
		// the wheel sits at the bottom, the list fills what is left and scrolls
		int cols = w < 330 ? 3 : 4, bw = (w - 6 - 2 * (cols - 1)) / cols, rh = 20;
		emoteWheelY = py + ph - 62;
		int y = top + 34, fit = Math.max(2, (emoteWheelY - 5 - y) / rh), rows = (list.size() + cols - 1) / cols;
		emoteScroll = Math.max(0, Math.min(emoteScroll, rows - fit));
		emoteRows = new int[]{y, Math.min(rows, fit) * rh, rows, fit, x0, w - 6};
		for (int i = 0; i < list.size(); i++) {
			int row = i / cols - emoteScroll;
			if (row < 0 || row >= fit) continue;
			Catalog.Emote e = list.get(i);
			var duo = dev.luca.deflink.team.DuoEmotes.find(e.id());
			emoteButtons.add(new Object[]{ibutton(x0 + (i % cols) * (bw + 2), y + row * rh, bw, rh - 1, bw < 74 ? null : e.icon(), e.name(), () -> {
				if (wheelSlot >= 0) { c.emoteWheel.set(wheelSlot, e.id()); wheelSlot = -1; Config.save(); reopen(); }
				else if (duo != null) dev.luca.deflink.team.DuoEmotes.ask(duo);
				else Cosmetics.playEmote(e.id());
			}), e.id()});
		}
		// the wheel's slots, a page of eight at a time
		int sw = (w - 6) / 4;
		for (int i = 0; i < 2; i++) {
			int pg = i;
			ButtonWidget b = ibutton(x0 + w - 104 + i * 53, emoteWheelY - 3, 51, 14, null, "Page " + (i + 1), () -> { wheelPage = pg; wheelSlot = -1; reopen(); });
			b.active = wheelPage != i;
		}
		for (int i = 0; i < 8; i++) {
			int idx = wheelPage * 8 + i;
			Catalog.Emote e = Catalog.emote(c.emoteWheel.get(idx));
			ButtonWidget b = button(x0 + (i % 4) * (sw + 2), emoteWheelY + 14 + (i / 4) * 20, sw, e == null ? "-" : e.name(), () -> { wheelSlot = wheelSlot == idx ? -1 : idx; reopen(); });
			b.active = wheelSlot != idx;
			if (e != null) emoteButtons.add(new Object[]{b, e.id()});
		}
	}

	private void renderEmotes(DrawContext ctx, int mouseX, int mouseY) {
		String over = "";
		for (Object[] o : emoteButtons) if (((ButtonWidget) o[0]).isMouseOver(mouseX, mouseY)) over = (String) o[1];
		Cosmetics.doll(null, "", over);
		preview(ctx);
		int x0 = px + pvw() + 16, w = pw - pvw() - 24;
		ctx.drawText(textRenderer, "Emotes", x0, py + 39, ACC, true);
		ctx.drawText(textRenderer, fits(w - 44, "Point at one to see it, click to do it. Everyone with Deflink sees you.", "Point at one to see it, click to do it.", "Click one to do it."), x0 + 44, py + 39, MUT, false);
		String key = dev.luca.deflink.DeflinkClient.emoteKey.getBoundKeyLocalizedText().getString();
		ctx.drawText(textRenderer, wheelSlot >= 0 ? fits(w - 110, "Now click an emote for this slot", "Now pick an emote") : fits(w - 110, "Wheel (hold " + key + "): click a slot to change it", "Your wheel (hold " + key + ")", "Your wheel"), x0, emoteWheelY, wheelSlot >= 0 ? ACC : MUT, false);
		if (emoteRows != null && emoteRows[2] > emoteRows[3]) {
			int bx = x0 + w - 3, by = emoteRows[0], bh = emoteRows[1] - 2;
			ctx.fill(bx, by, bx + 2, by + bh, 0x30FFFFFF);
			int th = Math.max(10, bh * emoteRows[3] / emoteRows[2]);
			int ty = by + (bh - th) * emoteScroll / Math.max(1, emoteRows[2] - emoteRows[3]);
			ctx.fill(bx, ty, bx + 2, ty + th, ACC);
		}
	}

	private static net.minecraft.item.Item tabIcon(Tab t) {
		return switch (t) {
			case HOME -> Items.CAMPFIRE; case CHATS -> Items.WRITABLE_BOOK; case TEAM -> Items.SHIELD; case PROJECTS -> Items.BEACON; case PLANS -> Items.CLOCK;
			case GAMES -> Items.EMERALD; case ALBUM -> Items.PAINTING; case NOTES -> Items.GOAT_HORN; case AWARDS -> Items.NETHER_STAR; case PVP -> Items.IRON_SWORD; case BROWSER -> Items.FILLED_MAP;
			case WARDROBE -> Items.LEATHER_CHESTPLATE; case EMOTES -> Items.JUKEBOX; case ALERTS -> Items.BELL; case SETTINGS, LOOKS -> Items.COMPARATOR;
			case HOST -> Items.NAME_TAG; case CHESS -> Items.CHISELED_BOOKSHELF;
		};
	}

	// ================================================================== search

	private record Hit(String label, String where, net.minecraft.item.Item icon, Runnable go) {}

	private List<Hit> searchHits() {
		List<Hit> out = new ArrayList<>();
		if (search == null) return out;
		String q = search.getText().trim().toLowerCase(Locale.ROOT);
		if (q.isEmpty()) return out;
		List<Hit> all = new ArrayList<>();
		for (Tab tt : Tab.values()) if (tt != Tab.LOOKS) all.add(new Hit(tabName(tt), "Tab", tabIcon(tt), () -> tab = tt));
		String[] pageNames = {"Look & speed", "Team frames", "Above heads", "HUD layout", "Compass", "Marks, pings", "Chat wheel", "Shield", "Sounds", "Privacy", "Keybinds"};
		for (Object[] pv : new Object[][]{{"Training room (PvP bot)", 4, Items.IRON_SWORD}, {"PvP progress", 5, Items.SPYGLASS}, {"Rare PvP highlights", 3, Items.NETHER_STAR}, {"Player notes", 2, Items.WRITABLE_BOOK}, {"Hit sounds and combo counter", 6, Items.NOTE_BLOCK}, {"Fight music", 6, Items.JUKEBOX}, {"Import a fight, 3D replay", 0, Items.ENDER_EYE}})
			all.add(new Hit((String) pv[0], "PvP", (net.minecraft.item.Item) pv[2], () -> { tab = Tab.PVP; FightsView.open((Integer) pv[1]); }));
		for (Page pg : Page.values()) {
			all.add(new Hit(pageNames[pg.ordinal()], "Settings · " + pageIntro(pg), pageIcon(pg), () -> { tab = Tab.SETTINGS; page = pg; }));
		}
		for (Catalog.Entry e : Catalog.ALL) {
			all.add(new Hit(e.name(), "Wardrobe · " + e.slot().label, e.icon(), () -> { tab = Tab.WARDROBE; wardSlot = e.slot(); wardSets = false; wardScroll = wardScrollTo(e); }));
		}
		for (Catalog.Emote em : Catalog.EMOTES) {
			all.add(new Hit(em.name(), "Emote", em.icon(), () -> { tab = Tab.EMOTES; }));
		}
		// best matches first: name starts with it, then a word starts with it, then anywhere
		for (int pass = 0; pass < 3 && out.size() < 8; pass++) {
			for (Hit h : all) {
				String l = h.label.toLowerCase(Locale.ROOT);
				boolean ok = pass == 0 ? l.startsWith(q) : pass == 1 ? !l.startsWith(q) && (" " + l).contains(" " + q)
						: !(" " + l).contains(" " + q) && (l.contains(q) || h.where.toLowerCase(Locale.ROOT).contains(q));
				if (ok && !out.contains(h)) out.add(h);
				if (out.size() >= 8) break;
			}
		}
		return out;
	}

	private void runHit(Hit h) {
		h.go.run();
		search.setText("");
		search.setFocused(false);
		setFocused(null);
		reopen();
	}

	private int[] searchBox() { return search == null ? null : new int[]{search.getX() - 15, fy + 27, Math.max(220, search.getWidth() + 18)}; }

	private void renderSearch(DrawContext ctx, int mouseX, int mouseY) {
		List<Hit> hits = searchHits();
		if (search == null || search.getText().isBlank()) return;
		ctx.createNewRootLayer();
		int[] b = searchBox();
		int x = Math.min(b[0], fx + fw - b[2] - 4), y = b[1], w = b[2];
		int h = Math.max(1, hits.size()) * 22 + 4;
		for (int i = 1; i <= 4; i++) ctx.fill(x - i, y - i + 2, x + w + i, y + h + i + 2, (int) (50 * (1 - i / 5f)) << 24);
		ctx.fill(x, y, x + w, y + h, 0xF6000000 | Theme.BOTTOM & 0xFFFFFF);
		ctx.fill(x, y, x + w, y + 1, dev.luca.deflink.ui.Theme.acc(0x60));
		if (hits.isEmpty()) {
			ctx.drawText(textRenderer, "Nothing found", x + 8, y + 8, DIM, false);
			return;
		}
		searchSel = Math.max(0, Math.min(searchSel, hits.size() - 1));
		for (int i = 0; i < hits.size(); i++) {
			Hit hh = hits.get(i);
			int ry = y + 2 + i * 22;
			boolean hov = mouseX >= x && mouseX < x + w && mouseY >= ry && mouseY < ry + 22;
			if (hov) searchSel = i;
			if (i == searchSel) {
				ctx.fill(x + 2, ry, x + w - 2, ry + 22, dev.luca.deflink.ui.Theme.acc(0x30));
				ctx.fill(x + 2, ry, x + 3, ry + 22, ACC);
			}
			ctx.drawItem(new ItemStack(hh.icon), x + 6, ry + 3);
			ctx.drawText(textRenderer, textRenderer.trimToWidth(hh.label, w - 34), x + 26, ry + 2, TXT, false);
			ctx.drawText(textRenderer, textRenderer.trimToWidth(hh.where, w - 34), x + 26, ry + 12, DIM, false);
		}
	}

	private boolean searchClick(double mx, double my) {
		if (search == null || search.getText().isBlank()) return false;
		List<Hit> hits = searchHits();
		int[] b = searchBox();
		int x = Math.min(b[0], fx + fw - b[2] - 4), y = b[1], w = b[2];
		for (int i = 0; i < hits.size(); i++) {
			int ry = y + 2 + i * 22;
			if (mx >= x && mx < x + w && my >= ry && my < ry + 22) { runHit(hits.get(i)); return true; }
		}
		if (mx >= x && mx < x + w && my >= y && my < y + hits.size() * 22 + 4) return true;
		return false;
	}

	// ================================================================== render

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		Theme.frame();
		Theme.shadow(ctx, fx, fy, fx + fw, fy + fh);
		Theme.body(ctx, fx, fy, fx + fw, fy + fh, true);
		renderRail(ctx, mouseX, mouseY);
		renderHead(ctx, mouseX, mouseY);
		// click areas drawn last frame (chat pictures, request buttons) are rebuilt now
		if (areas.size() > baseAreas) areas.subList(baseAreas, areas.size()).clear();
		float sp = switchProgress();
		switch (tab) {
			case CHATS -> renderChats(ctx, mouseX, mouseY);
			case TEAM -> renderTeam(ctx);
			case CHESS -> renderChess(ctx);
			case HOST -> renderHost(ctx);
			case ALERTS -> ctx.drawText(textRenderer, "", 0, 0, 0, false);
			case SETTINGS, LOOKS -> renderSettings(ctx);
			case WARDROBE -> renderWardrobe(ctx, mouseX, mouseY);
			case EMOTES -> renderEmotes(ctx, mouseX, mouseY);
			case BROWSER -> renderBrowser(ctx, mouseX, mouseY, delta);
			default -> { if (view(tab) != null) view(tab).render(ctx, mouseX, mouseY); }
		}
		// a soft highlight on whatever clickable row the mouse is over
		for (int i = areas.size() - 1; i >= 0; i--) {
			Area a = areas.get(i);
			if (a.quiet || a.h > 44 || a.y < py + 30) continue;
			if (mouseX >= a.x && mouseX < a.x + a.w && mouseY >= a.y && mouseY < a.y + a.h) {
				ctx.fill(a.x, a.y, a.x + a.w, a.y + a.h, 0x16FFFFFF);
				ctx.fill(a.x, a.y, a.x + 1, a.y + a.h, dev.luca.deflink.ui.Theme.acc(0x90));
				break;
			}
		}
		super.render(ctx, mouseX, mouseY, delta);
		if (tab == Tab.WARDROBE) for (int[] cs : colorSpots) {
			ctx.fill(cs[0], cs[1], cs[0] + 10, cs[1] + 10, 0xFF000000);
			ctx.fill(cs[0] + 1, cs[1] + 1, cs[0] + 9, cs[1] + 9, 0xFF000000 | cs[2]);
		}
		if (sp < 1) {
			// a short, still fade: nothing slides around
			ctx.createNewRootLayer();
			int al = (int) ((1 - sp) * 150);
			ctx.fill(fx + rail + 1, fy + HEAD, fx + fw - 1, fy + fh - 1, al << 24 | Theme.BOTTOM & 0xFFFFFF);
		}
		renderSearch(ctx, mouseX, mouseY);
		if (!ts().notice.isEmpty() && System.currentTimeMillis() - ts().noticeTime < 5000) {
			// a pill at the bottom of the window
			String nt = textRenderer.trimToWidth(ts().notice, fw - 60);
			long age = System.currentTimeMillis() - ts().noticeTime;
			float up = Math.min(Theme.in(ts().noticeTime, 200), Theme.moves() ? Math.min(1, (5000 - age) / 250f) : 1);
			int nw = textRenderer.getWidth(nt) + 20, nx = fx + rail + (fw - rail - nw) / 2, ny = fy + fh - Math.round(24 * up);
			ctx.createNewRootLayer();
			ctx.enableScissor(fx, fy, fx + fw, fy + fh);
			ctx.fill(nx + 1, ny, nx + nw - 1, ny + 18, 0xF0000000);
			ctx.fill(nx, ny + 1, nx + nw, ny + 17, 0xF0000000);
			ctx.fill(nx + 1, ny + 1, nx + nw - 1, ny + 17, 0xFF000000 | Theme.mix(Theme.BTN2, Theme.ACC, 0.18f));
			ctx.fill(nx + 2, ny + 16, nx + 2 + (int) ((nw - 4) * Math.max(0, 1 - age / 5000f)), ny + 17, ACC);
			ctx.drawText(textRenderer, nt, nx + 10, ny + 5, 0xFFFFFFFF, false);
			ctx.disableScissor();
		}
	}


	/** Icons down the left side: a glowing marker glides to the open tab. */
	private void renderRail(DrawContext ctx, int mx, int my) {
		int x1 = fx + rail;
		// the list lies a step deeper than the page; the open tab is part of the page, so the two read as one sheet
		int oy = -1, oh = 0;
		for (int[] r : railItems) if (Tab.values()[r[0]] == (tab == Tab.CHESS ? Tab.GAMES : tab)) { oy = r[1]; oh = r[2]; }
		int deep = 0x66000000, edge = 0x40FFFFFF;
		if (oy < 0) { ctx.fill(fx + 1, fy + 1, x1, fy + fh - 1, deep); ctx.fill(x1, fy + 1, x1 + 1, fy + fh - 1, edge); }
		else {
			ctx.fill(fx + 1, fy + 1, x1, oy, deep);
			ctx.fill(fx + 1, oy + oh, x1, fy + fh - 1, deep);
			ctx.fill(x1, fy + 1, x1 + 1, oy, edge);
			ctx.fill(x1, oy + oh, x1 + 1, fy + fh - 1, edge);
			ctx.fill(fx + 1, oy - 1, x1 + 1, oy, edge);
			ctx.fill(fx + 1, oy + oh, x1 + 1, oy + oh + 1, edge);
			ctx.fillGradient(fx + 1, oy, x1, oy + oh, Theme.acc(0x34), Theme.acc(0x24));
			ctx.fill(fx + 1, oy, fx + 4, oy + oh, ACC);
		}
		boolean wide = rail > 40;
		// the name on top
		if (wide) {
			var m = ctx.getMatrices();
			m.pushMatrix();
			m.translate(fx + 11, fy + 9);
			m.scale(1.5f, 1.5f);
			ctx.drawText(textRenderer, "Deflink", 0, 0, ACC, true);
			m.popMatrix();
		} else View.item(ctx, new ItemStack(Items.SPYGLASS), fx + 7, fy + 7, 16);
		Tab cur = tab == Tab.CHESS ? Tab.GAMES : tab;
		boolean tip = false;
		for (int[] r : railItems) {
			Tab t = Tab.values()[r[0]];
			int y = r[1], h = r[2], is = Math.min(16, h - 2);
			boolean hov = mx >= fx && mx < x1 && my >= y && my < y + h, on = t == cur;
			float f = RAIL_HOVER.merge(t, 0f, Float::sum);
			f += ((hov ? 1 : 0) - f) * (Theme.moves() ? 0.25f : 1);
			RAIL_HOVER.put(t, f);
			if (!on && f > 0.02f) ctx.fill(fx + 3, y, x1, y + h, (int) (f * 26) << 24 | 0xFFFFFF);
			float ic = is;
			int ix = wide ? fx + 9 : fx + (rail - is) / 2 + 1;
			View.item(ctx, new ItemStack(tabIcon(t)), ix - (ic - is) / 2, y + (h - ic) / 2f, ic);
			if (wide) ctx.drawText(textRenderer, t == Tab.NOTES ? "Notes" : t == Tab.HOST && !inTeam() ? "Join" : tabName(t), fx + 30, y + (h - 8) / 2, on ? 0xFFFFFFFF : hov ? TXT : 0xFFB4B6BE, on);
			int n = badge(t);
			if (n > 0) {
				String s2 = n > 99 ? "99" : String.valueOf(n);
				int bw = textRenderer.getWidth(s2) + 5, bx = wide ? x1 - bw - 5 : x1 - bw - 1, by = wide ? y + (h - 10) / 2 : y;
				ctx.fill(bx + 1, by, bx + bw - 1, by + 10, 0xFFE24A4A);
				ctx.fill(bx, by + 1, bx + bw, by + 9, 0xFFE24A4A);
				ctx.drawText(textRenderer, s2, bx + 3, by + 1, 0xFFFFFFFF, false);
			}
			if (hov && !wide) ctx.drawTooltip(textRenderer, Text.literal(tabName(t)), mx + 4, my);
		}
	}

	private static final java.util.Map<Tab, Float> RAIL_HOVER = new java.util.EnumMap<>(Tab.class);

	/** Page title, team, connection and search. */
	private void renderHead(DrawContext ctx, int mx, int my) {
		int hx = fx + rail + 3, x1 = fx + fw - 1;
		ctx.fill(hx + 5, fy + HEAD, x1 - 7, fy + HEAD + 1, 0x30FFFFFF);
		View.item(ctx, new ItemStack(tabIcon(tab)), hx + 8, fy + 7, 16);
		var m = ctx.getMatrices();
		m.pushMatrix();
		m.translate(hx + 30, fy + 10);
		m.scale(1.25f, 1.25f);
		String title = tabName(tab);
		ctx.drawText(textRenderer, title, 0, 0, 0xFFFFFFFF, true);
		m.popMatrix();
		int nx = hx + 30 + Math.round(textRenderer.getWidth(title) * 1.25f) + 12, end = search == null ? x1 - 8 : search.getX() - 22;
		// a dot for the connection, with the team's name
		TeamClient tc = TeamClient.get();
		boolean on = tc.isOnline() || previewTeam;
		if (inTeam() && end - nx > 40) {
			int dot = on ? 0xFF55E07A : tc.status() == TeamClient.Status.DENIED ? 0xFFFF5555 : 0xFFFFD24A;
			float pulse = on || !Theme.moves() ? 0 : (float) (Math.sin(System.currentTimeMillis() / 220.0) * 0.5 + 0.5);
			dev.luca.deflink.hud.Circles.disc(ctx, nx + 3, fy + 15, 3 + pulse, dot);
			String tn = on ? (ts().teamName.isEmpty() ? "Connected" : ts().teamName) + (tc.latencyMs() > 0 ? "  " + tc.latencyMs() + " ms" : "") : tc.detail();
			ctx.drawText(textRenderer, textRenderer.trimToWidth(tn, end - nx - 12), nx + 10, fy + 11, on ? 0xFF000000 | ts().teamColor : 0xFFFFD24A, false);
		}
		if (search != null) {
			// the search field: a dark pill with a little magnifier
			int sx0 = search.getX() - 15, sx1 = search.getX() + search.getWidth() + 3;
			boolean sf = search.isFocused();
			ctx.fill(sx0 + 1, fy + 7, sx1 - 1, fy + 24, sf ? 0xFF0C0C0E : 0xB0060608);
			ctx.fill(sx0, fy + 8, sx1, fy + 23, sf ? 0xFF0C0C0E : 0xB0060608);
			ctx.fill(sx0 + 1, fy + 23, sx1 - 1, fy + 24, sf ? ACC : 0x40FFFFFF);
			int mx0 = sx0 + 4, my0 = fy + 12;
			ctx.fill(mx0, my0, mx0 + 5, my0 + 1, MUT); ctx.fill(mx0, my0 + 4, mx0 + 5, my0 + 5, MUT);
			ctx.fill(mx0, my0, mx0 + 1, my0 + 5, MUT); ctx.fill(mx0 + 4, my0, mx0 + 5, my0 + 5, MUT);
			ctx.fill(mx0 + 5, my0 + 5, mx0 + 7, my0 + 7, MUT);
		}
	}

	@Override
	public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
		Theme.frame();
		if (cfg().liveScene) Theme.scene(ctx, width, height);
		else if (client.world == null) super.renderBackground(ctx, mouseX, mouseY, delta);
		else ctx.fill(0, 0, width, height, 0x80000000);
	}

	@Override
	public boolean mouseClicked(Click click, boolean doubled) {
		if (rebinding != null && click.button() > 1) {
			rebinding.setBoundKey(net.minecraft.client.util.InputUtil.Type.MOUSE.createFromCode(click.button()));
			net.minecraft.client.option.KeyBinding.updateKeysByCode();
			client.options.write();
			rebinding = null;
			reopen();
			return true;
		}
		if (click.button() == 0 && searchClick(click.x(), click.y())) return true;
		if (tab == Tab.BROWSER) {
			double[] pg = toPage(click.x(), click.y());
			if (pg != null) {
				if (getFocused() != null) { getFocused().setFocused(false); setFocused(null); }
				browserFocused = true;
				dev.luca.deflink.browser.Web.focus(true);
				dev.luca.deflink.browser.Web.click(click, pg[0], pg[1], doubled);
				return true;
			}
			if (browserFocused) { browserFocused = false; dev.luca.deflink.browser.Web.focus(false); }
		}
		if (super.mouseClicked(click, doubled)) return true;
		if (view(tab) != null && view(tab).click(click.x(), click.y(), click.button())) return true;
		if ((tab == Tab.WARDROBE || tab == Tab.EMOTES) && click.button() == 0) {
			int[] b = previewBox();
			if (click.x() >= b[0] && click.x() < b[2] && click.y() >= b[1] && click.y() < b[3]) { dragging = true; return true; }
		}
		if (tab == Tab.CHESS) {
			int s = squareAt(click.x(), click.y());
			if (click.button() == 1) {
				Chess.cancelPremove();
				rightFrom = s;
				return s >= 0;
			}
			if (click.button() == 0 && s >= 0) { chessArrows.clear(); chessMarks.clear(); }
		}
		if (click.button() != 0) return false;
		for (int i = areas.size() - 1; i >= 0; i--) {
			Area a = areas.get(i);
			if (click.x() >= a.x && click.x() < a.x + a.w && click.y() >= a.y && click.y() < a.y + a.h) {
				a.action.run();
				return true;
			}
		}
		// beside the window: the creatures like to be clicked
		boolean inside = click.x() >= fx && click.x() < fx + fw && click.y() >= fy && click.y() < fy + fh;
		return !inside && cfg().liveScene && Scene.poke(click.x(), click.y());
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double h, double v) {
		if (tab == Tab.WARDROBE && !wardSets && wardRows != null && wardRows[2] > wardRows[3]
				&& mouseX >= wardRows[4] && mouseX < wardRows[4] + wardRows[5] && mouseY >= wardRows[0] && mouseY < wardRows[0] + wardRows[1]) {
			int before = wardScroll;
			wardScroll = Math.max(0, Math.min(wardRows[2] - wardRows[3], wardScroll - (int) Math.signum(v)));
			if (wardScroll != before) reopen();
			return true;
		}
		if (tab == Tab.EMOTES && emoteRows != null && emoteRows[2] > emoteRows[3] && mouseX >= emoteRows[4] && mouseY >= emoteRows[0] && mouseY < emoteRows[0] + emoteRows[1]) {
			int before = emoteScroll;
			emoteScroll = Math.max(0, Math.min(emoteRows[2] - emoteRows[3], emoteScroll - (int) Math.signum(v)));
			if (emoteScroll != before) reopen();
			return true;
		}
		if (tab == Tab.BROWSER && browserScroll(mouseX, mouseY, v)) return true;
		if (view(tab) != null && view(tab).scrolled(mouseX, mouseY, v)) return true;
		if ((tab == Tab.SETTINGS || tab == Tab.LOOKS) && settingsMaxScroll > 0 && settingsArea != null && mouseX >= settingsArea[0] - 4) {
			int before = settingsScroll;
			settingsScroll = Math.max(0, Math.min(settingsMaxScroll, settingsScroll - (int) (v * 21)));
			if (settingsScroll != before) reopen();
			return true;
		}
		if (tab == Tab.CHATS) {
			int max = Math.max(0, chatContent - chatView);
			chatScroll = Math.max(0, Math.min(max, chatScroll + (int) (v * 20)));
			// scrolled to the very top: fetch older messages from the host
			if (v > 0 && chatScroll >= max) ts().loadOlder(ts().openChat);
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, h, v);
	}


	private String lastTyped = "";

	@Override
	public void tick() {
		super.tick();
		// let the others see "... is typing" while we write
		if (tab == Tab.CHATS && input != null && input.isFocused()) {
			String t = input.getText();
			if (!t.isBlank() && !t.equals(lastTyped)) ts().sendTyping(ts().openChat);
			lastTyped = t;
		}
	}

	@Override
	public void removed() {
		leaveDoll();
		Config.save();
		super.removed();
	}

	@Override
	public void close() {
		Config.save();
		client.setScreen(parent);
	}

	// ================================================================== helpers

	private void well(DrawContext ctx, int a, int b, int c, int d) { Theme.well(ctx, a, b, c, d); }

	private void slot(DrawContext ctx, int x, int y) {
		ctx.drawGuiTexture(RenderPipelines.GUI_TEXTURED, Identifier.ofVanilla("container/slot"), x, y, 18, 18);
		ctx.fill(x + 1, y + 1, x + 17, y + 17, 0x60101014);
	}

	private void fakeButton(DrawContext ctx, int x, int y, int w, int h, String label, int mx, int my) {
		boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
		ctx.drawGuiTexture(RenderPipelines.GUI_TEXTURED, Identifier.ofVanilla(hov ? "widget/button_highlighted" : "widget/button"), x, y, w, h);
		ctx.drawCenteredTextWithShadow(textRenderer, label, x + w / 2, y + (h - 8) / 2, hov ? 0xFFFFFFA0 : 0xFFFFFFFF);
	}

	private static ItemStack itemOf(String id) {
		Identifier ident = Identifier.tryParse(id);
		if (ident == null || !net.minecraft.registry.Registries.ITEM.containsId(ident)) return ItemStack.EMPTY;
		return new ItemStack(net.minecraft.registry.Registries.ITEM.get(ident));
	}

	private static String next(String[] arr, String cur) {
		for (int i = 0; i < arr.length; i++) if (arr[i].equals(cur)) return arr[(i + 1) % arr.length];
		return arr[0];
	}

	private static String cap(String s) {
		if (s == null || s.isEmpty()) return "";
		String l = s.toLowerCase(Locale.ROOT);
		return Character.toUpperCase(l.charAt(0)) + l.substring(1);
	}

	private static String pretty(Enum<?> e) {
		return cap(e.name().replace('_', ' '));
	}

	private ButtonWidget ibutton(int x, int y, int w, int h, net.minecraft.item.Item icon, String label, Runnable action) {
		return addDrawableChild(DButton.make(Text.literal(label), b -> action.run()).icon(icon == null ? ItemStack.EMPTY : new ItemStack(icon)).dimensions(x, y, w, h).build());
	}

	private ButtonWidget button(int x, int y, int w, String label, Runnable action) {
		return addDrawableChild(DButton.make(Text.literal(label), b -> action.run()).dimensions(x, y, w, 19).build());
	}

	TextFieldWidget field(int x, int y, int w, String value, String placeholder) {
		TextFieldWidget f = new DField(textRenderer, x, y, w, 17, Text.literal(placeholder));
		f.setMaxLength(128);
		f.setText(value == null ? "" : value);
		f.setPlaceholder(Text.literal(placeholder));
		addDrawableChild(f);
		return f;
	}

	private void toggle(int x, int y, int w, String label, BooleanSupplier get, Consumer<Boolean> set) {
		Supplier<Text> msg = () -> Text.literal(label + ": " + (get.getAsBoolean() ? "ON" : "OFF"));
		addDrawableChild(DButton.make(msg.get(), b -> {
			set.accept(!get.getAsBoolean());
			b.setMessage(msg.get());
			Config.save();
		}).dimensions(x, y, w, 19).build());
	}

	private <E> void cycle(int x, int y, int w, String label, E[] values, Supplier<E> get, Consumer<E> set, Function<E, String> name) {
		Supplier<Text> msg = () -> Text.literal(label + ": " + name.apply(get.get()));
		addDrawableChild(DButton.make(msg.get(), b -> {
			int i = 0;
			for (int k = 0; k < values.length; k++) if (values[k] == get.get()) i = k;
			set.accept(values[(i + 1) % values.length]);
			b.setMessage(msg.get());
			Config.save();
		}).dimensions(x, y, w, 19).build());
	}

	private void slider(int x, int y, int w, double min, double max, double cur, DoubleFunction<String> label, DoubleConsumer set) {
		addDrawableChild(new Slider(x, y, w, min, max, cur, label, set));
	}

	private static class Slider extends SliderWidget {
		private final double min, max;
		private final DoubleFunction<String> label;
		private final DoubleConsumer set;

		Slider(int x, int y, int w, double min, double max, double cur, DoubleFunction<String> label, DoubleConsumer set) {
			super(x, y, w, 19, Text.empty(), (Math.max(min, Math.min(max, cur)) - min) / (max - min));
			this.min = min; this.max = max; this.label = label; this.set = set;
			updateMessage();
		}

		private double real() { return min + (max - min) * value; }

		private float hover;

		@Override
		public void renderWidget(DrawContext ctx, int mouseX, int mouseY, float delta) {
			int x = getX(), y = getY(), w = getWidth(), h = getHeight();
			hover += ((isSelected() ? 1 : 0) - hover) * (Theme.moves() ? 0.25f : 1);
			Theme.well(ctx, x, y, x + w, y + h);
			int k = x + (int) ((w - 7) * value);
			ctx.fillGradient(x + 1, y + 2, k + 2, y + h - 2, Theme.acc(0x70), Theme.acc(0x40));
			Theme.button(ctx, k, y, 7, h, hover, true, 0, true);
			var tr = net.minecraft.client.MinecraftClient.getInstance().textRenderer;
			String s = getMessage().getString();
			if (tr.getWidth(s) > w - 8) s = tr.trimToWidth(s, w - 12) + "…";
			ctx.drawText(tr, s, x + (w - tr.getWidth(s)) / 2, y + (h - 8) / 2, Theme.mix(0xFFDFE0E5, 0xFFFFFFFF, hover), true);
		}

		@Override
		protected void updateMessage() { if (label != null) setMessage(Text.literal(label.apply(real()))); }

		@Override
		protected void applyValue() { set.accept(real()); }
	}
}
