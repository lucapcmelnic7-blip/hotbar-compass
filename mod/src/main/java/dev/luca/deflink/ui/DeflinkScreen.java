package dev.luca.deflink.ui;

import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.DeflinkConfig;
import dev.luca.deflink.data.Ago;
import dev.luca.deflink.data.ChatMessage;
import dev.luca.deflink.data.Friend;
import dev.luca.deflink.data.Store;
import dev.luca.deflink.net.RelayConnection;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.OrderedText;
import net.minecraft.text.StringVisitable;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * The whole Deflink menu: a dark floating panel (v3 design) with Chats, Friends and Settings.
 * Drawn by hand; clicks are matched against the areas drawn in the last frame.
 */
public class DeflinkScreen extends Screen {
	public enum Tab { CHATS, FRIENDS, SETTINGS }

	private static final int HEADER = 24, FOOTER = 14, SIDE = 150, ROW = 26, MAX_TEXT = 256;
	private static final String[] WHO = {"everyone", "friends", "nobody"};

	// Remembered between openings.
	private static Tab lastTab = Tab.FRIENDS;
	private static String lastChat;
	private static String lastFriend;

	private Tab tab;
	private String chatWith;
	private String friendSel;

	private int px, py, pw, ph;
	private TextFieldWidget input, addField, relayField;
	private String inputText = "", addText = "", relayText;
	private int chatScroll, sideScroll, contentHeight;
	private int seenVersion = -1;

	private record Hit(int x1, int y1, int x2, int y2, Runnable action) {}
	private final List<Hit> hits = new ArrayList<>();
	private final Map<ChatMessage, Long> appeared = new IdentityHashMap<>();
	private int[] speckles;

	public DeflinkScreen() {
		this(null);
	}

	/** Opens straight into a chat with this player (or the remembered tab when null). */
	public DeflinkScreen(String chatUuid) {
		super(Text.literal("Deflink"));
		if (chatUuid != null) {
			tab = Tab.CHATS;
			chatWith = chatUuid;
		} else {
			tab = Store.get().totalUnread() > 0 ? Tab.CHATS : lastTab;
			chatWith = lastChat;
		}
		friendSel = lastFriend;
		if (tab == Tab.CHATS && chatWith == null) {
			List<String> c = Store.get().conversations();
			if (!c.isEmpty()) chatWith = c.get(0);
		}
	}

	// ------------------------------------------------------------------ layout

	@Override
	protected void init() {
		pw = Math.min(540, width - 16);
		ph = Math.min(310, height - 16);
		px = (width - pw) / 2;
		py = (height - ph) / 2;
		seenVersion = Store.get().version;
		if (speckles == null) makeSpeckles();

		input = addField = relayField = null;
		if (tab == Tab.CHATS && chatWith != null) {
			Store.get().openChat(chatWith);
			for (ChatMessage m : Store.get().chat(chatWith)) appeared.putIfAbsent(m, 0L);
			int ix = px + SIDE + 10, iy = py + ph - FOOTER - 20;
			input = field(ix + 4, iy + 5, pw - SIDE - 10 - 60, MAX_TEXT, "Message " + Store.get().nameOf(chatWith) + "...", inputText);
			setInitialFocus(input);
		} else if (tab == Tab.FRIENDS) {
			addField = field(px + 12, py + HEADER + 10, SIDE - 40, 16, "Add by username...", addText);
		} else if (tab == Tab.SETTINGS) {
			int half = (pw - 30) / 2;
			relayField = field(px + 20 + half + 14, py + HEADER + 40, half - 18, 200, "", relayText != null ? relayText : DeflinkConfig.get().relayUrl);
		}
	}

	private TextFieldWidget field(int x, int y, int w, int max, String placeholder, String text) {
		TextFieldWidget f = new TextFieldWidget(textRenderer, x, y, w, 10, Text.literal(placeholder));
		f.setMaxLength(max);
		f.setDrawsBackground(false);
		f.setPlaceholder(Text.literal(placeholder));
		f.setText(text);
		return addDrawableChild(f);
	}

	private void rebuild() {
		if (input != null) inputText = input.getText();
		if (addField != null) addText = addField.getText();
		if (relayField != null) relayText = relayField.getText();
		clearAndInit();
	}

	private void switchTab(Tab t) {
		click();
		tab = t;
		lastTab = t;
		if (t == Tab.CHATS && chatWith == null) {
			List<String> c = Store.get().conversations();
			if (!c.isEmpty()) chatWith = c.get(0);
		}
		rebuild();
	}

	public void openChat(String uuid) {
		tab = Tab.CHATS;
		lastTab = Tab.CHATS;
		chatWith = uuid;
		lastChat = uuid;
		chatScroll = 0;
		inputText = "";
		rebuild();
	}

	@Override
	public void tick() {
		super.tick();
		if (Store.get().version != seenVersion) rebuild();
	}

	@Override
	public void removed() {
		Store.get().openChat = null;
		super.removed();
	}

	@Override
	public boolean shouldPause() {
		return false;
	}

	// ------------------------------------------------------------------ drawing

	@Override
	public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
		super.renderBackground(ctx, mouseX, mouseY, delta);
		hits.clear();
		drawPanel(ctx);
		drawHeader(ctx, mouseX, mouseY);
		switch (tab) {
			case CHATS -> { drawChatList(ctx, mouseX, mouseY); drawChat(ctx, mouseX, mouseY); }
			case FRIENDS -> { drawFriendList(ctx, mouseX, mouseY); drawProfile(ctx, mouseX, mouseY); }
			case SETTINGS -> drawSettings(ctx, mouseX, mouseY);
		}
		drawFooter(ctx);
	}

	private void makeSpeckles() {
		Random r = new Random(7);
		speckles = new int[600];
		for (int i = 0; i < speckles.length; i += 3) {
			speckles[i] = r.nextInt(2000);
			speckles[i + 1] = r.nextInt(2000);
			speckles[i + 2] = r.nextInt(3);
		}
	}

	private void drawPanel(DrawContext ctx) {
		ctx.fill(px - 1, py - 1, px + pw + 1, py + ph + 1, 0xFF2A2C33);
		ctx.fill(px, py, px + pw, py + ph, 0xF5121317);
		// stone texture: a few lighter pixels, fixed so it doesn't flicker
		for (int i = 0; i < speckles.length; i += 3) {
			int x = px + speckles[i] % pw, y = py + speckles[i + 1] % ph;
			int c = speckles[i + 2] == 0 ? 0x10FFFFFF : 0x0AFFFFFF;
			ctx.fill(x, y, x + (speckles[i + 2] == 2 ? 2 : 1), y + (speckles[i + 2] == 2 ? 2 : 1), c);
		}
		ctx.fill(px, py, px + pw, py + 1, 0x14FFFFFF); // top highlight
		ctx.fill(px, py + HEADER, px + pw, py + HEADER + 1, 0xFF22242A);
		ctx.fill(px, py + ph - FOOTER, px + pw, py + ph - FOOTER + 1, 0xFF22242A);
		if (tab != Tab.SETTINGS) {
			ctx.fill(px, py + HEADER + 1, px + SIDE, py + ph - FOOTER, 0x2E000000);
			ctx.fill(px + SIDE, py + HEADER + 1, px + SIDE + 1, py + ph - FOOTER, 0xFF22242A);
		}
	}

	private void drawHeader(DrawContext ctx, int mx, int my) {
		Icons.draw(ctx, Icons.BOOK, px + 8, py + 7, 1);
		ctx.drawTextWithShadow(textRenderer, "Deflink", px + 20, py + 8, Colors.ACCENT);

		int x = px + 76;
		int unread = Store.get().totalUnread();
		x = tabLabel(ctx, Tab.CHATS, Icons.BOOK, unread > 0 ? "Chats " + unread : "Chats", x, mx, my);
		x = tabLabel(ctx, Tab.FRIENDS, Icons.HEAD, "Friends", x, mx, my);
		tabLabel(ctx, Tab.SETTINGS, Icons.TORCH, "Settings", x, mx, my);

		// close
		int cx = px + pw - 18, cy = py + 6;
		boolean hov = in(mx, my, cx, cy, cx + 12, cy + 12);
		ctx.drawTextWithShadow(textRenderer, "x", cx + 3, cy + 2, hov ? 0xFFFFFFFF : Colors.MUTED);
		hit(cx, cy, cx + 12, cy + 12, this::close);
	}

	private int tabLabel(DrawContext ctx, Tab t, Icons.Icon icon, String label, int x, int mx, int my) {
		int w = 14 + textRenderer.getWidth(label) + 10;
		boolean on = tab == t, hov = in(mx, my, x, py + 3, x + w, py + HEADER - 2);
		if (on) ctx.fill(x, py + 4, x + w, py + HEADER - 3, 0x2255FFFF);
		else if (hov) ctx.fill(x, py + 4, x + w, py + HEADER - 3, 0x14FFFFFF);
		if (on) ctx.fill(x, py + HEADER - 3, x + w, py + HEADER - 1, Colors.ACCENT);
		Icons.draw(ctx, icon, x + 5, py + 8, 1);
		ctx.drawTextWithShadow(textRenderer, label, x + 16, py + 8, on ? 0xFFFFFFFF : Colors.MUTED);
		hit(x, py + 3, x + w, py + HEADER - 2, () -> switchTab(t));
		return x + w + 4;
	}

	private void drawFooter(DrawContext ctx) {
		RelayConnection rc = RelayConnection.get();
		int dot = switch (rc.status()) {
			case ONLINE -> Colors.ONLINE;
			case CONNECTING, LOGGING_IN -> Colors.YELLOW;
			default -> Colors.ERROR;
		};
		int y = py + ph - FOOTER + 3;
		ctx.fill(px + 8, y + 2, px + 12, y + 6, dot);
		Store st = Store.get();
		String left = rc.isOnline() ? "Connected as " + st.myName : rc.statusDetail();
		ctx.drawTextWithShadow(textRenderer, fit(left, pw / 2), px + 16, y, Colors.MUTED);
		String keys = "J or Esc to close";
		if (!st.notice.isEmpty() && System.currentTimeMillis() - st.noticeAt < 8000) {
			ctx.drawTextWithShadow(textRenderer, fit(st.notice, pw / 2 - 20), px + pw - 8 - textRenderer.getWidth(fit(st.notice, pw / 2 - 20)), y, Colors.YELLOW);
		} else {
			ctx.drawTextWithShadow(textRenderer, keys, px + pw - 8 - textRenderer.getWidth(keys), y, 0xFF5C616B);
		}
	}

	// ---------- chats

	private void drawChatList(DrawContext ctx, int mx, int my) {
		Store st = Store.get();
		List<String> convs = st.conversations();
		int top = py + HEADER + 4, bottom = py + ph - FOOTER - 2;
		if (convs.isEmpty()) {
			drawWrapped(ctx, "No chats yet. Open Friends and press Chat on someone.", px + 10, top + 10, SIDE - 20, Colors.MUTED);
			return;
		}
		int maxScroll = Math.max(0, convs.size() * ROW - (bottom - top));
		sideScroll = Math.min(sideScroll, maxScroll);
		ctx.enableScissor(px, top, px + SIDE, bottom);
		int y = top - sideScroll;
		for (String u : convs) {
			if (y + ROW > top && y < bottom) {
				Friend f = st.friends.get(u);
				List<ChatMessage> c = st.chat(u);
				ChatMessage last = c.isEmpty() ? null : c.get(c.size() - 1);
				boolean sel = u.equals(chatWith);
				String preview = last == null ? "" : (last.mine ? "You: " : "") + last.text;
				personRow(ctx, mx, my, y, u, f, sel, preview, st.unread(u), () -> openChat(u));
			}
			y += ROW;
		}
		ctx.disableScissor();
	}

	/** A sidebar row: skin head, online square, unread count like an item stack, name and a second line. */
	private void personRow(DrawContext ctx, int mx, int my, int y, String uuid, Friend f, boolean selected, String sub, int unread, Runnable onClick) {
		Store st = Store.get();
		boolean hov = in(mx, my, px + 2, y, px + SIDE - 2, y + ROW - 2);
		if (selected) {
			ctx.fill(px + 2, y, px + SIDE - 2, y + ROW - 2, 0x1655FFFF);
			ctx.fill(px + 2, y, px + 4, y + ROW - 2, Colors.ACCENT);
		} else if (hov) {
			ctx.fill(px + 2, y, px + SIDE - 2, y + ROW - 2, 0x0DFFFFFF);
		}
		boolean online = f != null && f.online;
		int hx = px + 9, hy = y + 4;
		if (f != null && !online) {
			Icons.head(ctx, uuid, hx, hy, 16);
			ctx.fill(hx, hy, hx + 16, hy + 16, 0x99121317); // greyed out
		} else {
			Icons.head(ctx, uuid, hx, hy, 16);
		}
		if (online) {
			float pulse = (float) (0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 400.0));
			int a = (int) (0x40 + 0x50 * pulse);
			ctx.fill(hx - 2, hy - 2, hx + 3, hy + 3, (a << 24) | 0x55FF55);
			ctx.fill(hx - 1, hy - 1, hx + 2, hy + 2, Colors.ONLINE);
		}
		if (unread > 0) {
			String n = unread > 99 ? "99" : String.valueOf(unread);
			ctx.drawTextWithShadow(textRenderer, n, hx + 17 - textRenderer.getWidth(n), hy + 9, 0xFFFFFFFF);
		}
		int nameColor = f == null || online ? Colors.forPlayer(uuid) : Colors.MUTED;
		ctx.drawTextWithShadow(textRenderer, fit(st.nameOf(uuid), SIDE - 40), px + 30, y + 4, nameColor);
		ctx.drawTextWithShadow(textRenderer, fit(sub, SIDE - 40), px + 30, y + 14, unread > 0 ? Colors.TEXT : Colors.MUTED);
		hit(px + 2, y, px + SIDE - 2, y + ROW - 2, onClick);
	}

	private void drawChat(DrawContext ctx, int mx, int my) {
		Store st = Store.get();
		int x0 = px + SIDE + 1, x1 = px + pw, top = py + HEADER + 1, bottom = py + ph - FOOTER;
		if (chatWith == null) {
			Icons.draw(ctx, Icons.BOOK, (x0 + x1) / 2 - 12, (top + bottom) / 2 - 30, 3);
			center(ctx, "Pick a chat, or start one from Friends.", (x0 + x1) / 2, (top + bottom) / 2 + 2, Colors.MUTED);
			return;
		}
		Friend f = st.friends.get(chatWith);
		String name = st.nameOf(chatWith);
		int nameColor = Colors.forPlayer(chatWith);

		// header
		ctx.fill(x0, top, x1, top + 26, 0x1F000000);
		ctx.fill(x0, top + 26, x1, top + 27, 0xFF22242A);
		Icons.head(ctx, chatWith, x0 + 10, top + 5, 16);
		ctx.drawTextWithShadow(textRenderer, name, x0 + 32, top + 4, nameColor);
		ctx.drawTextWithShadow(textRenderer, fit(f != null ? f.statusLine() : "Not on your friends list", x1 - x0 - 150), x0 + 32, top + 14, Colors.MUTED);
		int bx = x1 - 8;
		bx = pillRight(ctx, mx, my, "Report", bx, top + 6, 0xFFFF8A8A, this::confirmReport);
		bx = pillRight(ctx, mx, my, "Block", bx, top + 6, Colors.TEXT, this::confirmBlock);
		if (f == null) bx = pillRight(ctx, mx, my, "Add friend", bx, top + 6, Colors.ACCENT, () -> st.addFriend(name));
		if (f != null && f.joinable()) pillRight(ctx, mx, my, "Join", bx, top + 6, Colors.ONLINE, () -> Join.server(this, f));

		// messages
		int mTop = top + 28, mBottom = bottom - 26;
		List<ChatMessage> msgs = st.chat(chatWith);
		int textW = x1 - x0 - 44;
		record Block(ChatMessage m, List<OrderedText> lines, String foot, int footColor) {}
		List<Block> blocks = new ArrayList<>();
		for (ChatMessage m : msgs) {
			String foot = null;
			int fc = Colors.MUTED;
			if (m.mine) {
				switch (m.state) {
					case SENDING -> foot = "sending...";
					case WAITING -> foot = "delivers when " + name + " is online";
					case FAILED -> { foot = "not sent: " + (m.error == null ? "error" : m.error) + "  [click to retry]"; fc = Colors.ERROR; }
					default -> {}
				}
			}
			blocks.add(new Block(m, textRenderer.wrapLines(StringVisitable.plain(m.text), textW), foot, fc));
		}
		int total = 0;
		for (Block b : blocks) total += 11 + b.lines.size() * 10 + (b.foot != null ? 10 : 0) + 7;
		contentHeight = total;
		chatScroll = Math.max(0, Math.min(chatScroll, Math.max(0, total - (mBottom - mTop))));

		long now = System.currentTimeMillis();
		ctx.enableScissor(x0, mTop, x1, mBottom);
		int y = mBottom - 4 + chatScroll;
		for (int i = blocks.size() - 1; i >= 0; i--) {
			Block b = blocks.get(i);
			int h = 11 + b.lines.size() * 10 + (b.foot != null ? 10 : 0);
			y -= h + 7;
			if (y > mBottom) continue;
			if (y + h < mTop) break;
			long t0 = appeared.computeIfAbsent(b.m, k -> now);
			float anim = t0 == 0 ? 1f : Math.min(1f, (now - t0) / 220f);
			int dy = (int) ((1 - anim) * 8);
			int alpha = (int) (anim * 255);
			int yy = y + dy;
			boolean mine = b.m.mine;
			String who = mine ? "You" : name;
			if (mine) Icons.head(ctx, st.myUuid, x0 + 10, yy, 16);
			else Icons.head(ctx, chatWith, x0 + 10, yy, 16);
			int tx = x0 + 32;
			ctx.drawTextWithShadow(textRenderer, who, tx, yy, withAlpha(mine ? Colors.ME : nameColor, alpha));
			ctx.drawTextWithShadow(textRenderer, Ago.clock(b.m.ts), tx + textRenderer.getWidth(who) + 6, yy, withAlpha(0xFF6E737C, alpha));
			yy += 11;
			for (OrderedText line : b.lines) {
				ctx.drawTextWithShadow(textRenderer, line, tx, yy, withAlpha(Colors.TEXT, alpha));
				yy += 10;
			}
			if (b.foot != null) {
				ctx.drawTextWithShadow(textRenderer, b.foot, tx, yy, withAlpha(b.footColor, alpha));
				if (b.m.state == ChatMessage.State.FAILED) {
					ChatMessage failed = b.m;
					hit(tx, yy, tx + textRenderer.getWidth(b.foot), yy + 9, () -> st.retry(chatWith, failed));
				}
			}
		}
		ctx.disableScissor();
		if (msgs.isEmpty()) {
			Icons.head(ctx, chatWith, (x0 + x1) / 2 - 16, (mTop + mBottom) / 2 - 30, 32);
			center(ctx, "Say hi to " + name + "!", (x0 + x1) / 2, (mTop + mBottom) / 2 + 8, Colors.MUTED);
		}

		// input bar
		int ix = x0 + 9, iy = bottom - 20, iw = x1 - x0 - 18 - 22;
		boolean focused = input != null && input.isFocused();
		ctx.fill(ix, iy, ix + iw, iy + 18, focused ? 0xFF55FFFF : 0xFF2C2F37);
		ctx.fill(ix + 1, iy + 1, ix + iw - 1, iy + 17, 0xFF0F1013);
		if (input != null) {
			String count = input.getText().length() + "/" + MAX_TEXT;
			ctx.drawTextWithShadow(textRenderer, count, ix + iw - 4 - textRenderer.getWidth(count), iy + 5, 0xFF5C616B);
		}
		int sx = ix + iw + 4;
		boolean shov = in(mx, my, sx, iy, sx + 18, iy + 18);
		ctx.fill(sx, iy, sx + 18, iy + 18, shov ? 0xFFAAFFFF : Colors.ACCENT);
		Icons.draw(ctx, Icons.SEND, sx + 5, iy + 5, 1);
		hit(sx, iy, sx + 18, iy + 18, this::sendTyped);
	}

	private void sendTyped() {
		if (input == null || chatWith == null) return;
		String text = input.getText().trim();
		if (text.isEmpty()) return;
		Store.get().sendMessage(chatWith, text);
		input.setText("");
		inputText = "";
		chatScroll = 0;
	}

	// ---------- friends

	private void drawFriendList(DrawContext ctx, int mx, int my) {
		Store st = Store.get();
		// add-friend box
		int ax = px + 8, ay = py + HEADER + 6, aw = SIDE - 36;
		boolean focused = addField != null && addField.isFocused();
		ctx.fill(ax, ay, ax + aw, ay + 16, focused ? 0xFF55FFFF : 0xFF2C2F37);
		ctx.fill(ax + 1, ay + 1, ax + aw - 1, ay + 15, 0xFF0F1013);
		int bx = ax + aw + 4;
		boolean hov = in(mx, my, bx, ay, bx + 16, ay + 16);
		ctx.fill(bx, ay, bx + 16, ay + 16, hov ? 0xFFAAFFFF : Colors.ACCENT);
		ctx.drawText(textRenderer, "+", bx + 5, ay + 4, 0xFF0B0C10, false);
		hit(bx, ay, bx + 16, ay + 16, this::sendFriendRequest);

		int top = ay + 22, bottom = py + ph - FOOTER - 2;
		List<Object> entries = new ArrayList<>();
		if (!st.incoming.isEmpty()) { entries.add("REQUESTS (" + st.incoming.size() + ")"); entries.addAll(st.incoming); }
		List<Friend> friends = st.sortedFriends();
		long on = friends.stream().filter(f -> f.online).count();
		entries.add("ONLINE (" + on + ")");
		for (Friend f : friends) if (f.online) entries.add(f);
		if (friends.size() > on) {
			entries.add("OFFLINE (" + (friends.size() - on) + ")");
			for (Friend f : friends) if (!f.online) entries.add(f);
		}
		if (!st.outgoing.isEmpty()) { entries.add("SENT"); for (Store.Person p : st.outgoing) entries.add(new Sent(p)); }

		int height = 0;
		for (Object e : entries) height += e instanceof String ? 14 : ROW;
		sideScroll = Math.min(sideScroll, Math.max(0, height - (bottom - top)));
		ctx.enableScissor(px, top, px + SIDE, bottom);
		int y = top - sideScroll;
		for (Object e : entries) {
			if (e instanceof String s) {
				ctx.drawTextWithShadow(textRenderer, s, px + 10, y + 3, 0xFF6E737C);
				y += 14;
				continue;
			}
			if (y + ROW > top && y < bottom) {
				if (e instanceof Store.Person p) {
					personRow(ctx, mx, my, y, p.uuid(), null, p.uuid().equals(friendSel), "wants to be friends", 0, () -> selectFriend(p.uuid()));
				} else if (e instanceof Friend f) {
					personRow(ctx, mx, my, y, f.uuid, f, f.uuid.equals(friendSel), f.statusLine(), st.unread(f.uuid), () -> selectFriend(f.uuid));
				} else if (e instanceof Sent s) {
					personRow(ctx, mx, my, y, s.p.uuid(), null, false, "request sent", 0, () -> selectFriend(s.p.uuid()));
				}
			}
			y += ROW;
		}
		ctx.disableScissor();
		if (friends.isEmpty() && st.incoming.isEmpty()) {
			drawWrapped(ctx, "Type a friend's Minecraft name above and press +. They need Deflink too.", px + 10, top + 30, SIDE - 20, Colors.MUTED);
		}
	}

	private record Sent(Store.Person p) {}

	private void selectFriend(String uuid) {
		click();
		friendSel = uuid;
		lastFriend = uuid;
	}

	private void sendFriendRequest() {
		if (addField == null) return;
		String name = addField.getText().trim();
		if (name.isEmpty()) return;
		click();
		Store.get().addFriend(name);
		addField.setText("");
		addText = "";
	}

	private void drawProfile(DrawContext ctx, int mx, int my) {
		Store st = Store.get();
		int x0 = px + SIDE + 1, x1 = px + pw, top = py + HEADER + 1, bottom = py + ph - FOOTER;
		int cx = (x0 + x1) / 2;
		if (friendSel == null) {
			Icons.draw(ctx, Icons.HEAD, cx - 16, (top + bottom) / 2 - 36, 4);
			center(ctx, "Pick a friend to see their profile.", cx, (top + bottom) / 2 + 6, Colors.MUTED);
			return;
		}
		Friend f = st.friends.get(friendSel);
		boolean request = st.incoming.stream().anyMatch(p -> p.uuid().equals(friendSel));
		boolean sent = st.outgoing.stream().anyMatch(p -> p.uuid().equals(friendSel));
		String name = request || sent ? personName(friendSel) : st.nameOf(friendSel);

		// banner strip in the player's colour, then the big head overlapping it
		int color = Colors.forPlayer(friendSel);
		ctx.fill(x0, top, x1, top + 44, (color & 0x00FFFFFF) | 0x26000000);
		for (int i = 0; i < 40; i++) {
			int sx = x0 + (i * 37) % (x1 - x0), sy = top + (i * 13) % 40;
			ctx.fill(sx, sy, sx + 2, sy + 2, (color & 0x00FFFFFF) | 0x22000000);
		}
		int hx = x0 + 18, hy = top + 22;
		ctx.fill(hx - 3, hy - 3, hx + 51, hy + 51, 0xFF121317);
		Icons.head(ctx, friendSel, hx, hy, 48);
		ctx.drawTextWithShadow(textRenderer, name, hx + 60, top + 50, color);
		String status = f != null ? f.statusLine() : request ? "Wants to be your friend" : sent ? "Friend request sent" : "";
		ctx.drawTextWithShadow(textRenderer, fit(status, x1 - hx - 70), hx + 60, top + 61, Colors.MUTED);
		if (f != null && f.online) {
			int sx = hx + 60 + textRenderer.getWidth(fit(status, x1 - hx - 70)) + 4;
			signal(ctx, sx, top + 61);
		}

		int by = top + 86, bx = x0 + 18;
		if (request) {
			bx = pill(ctx, mx, my, "Accept", bx, by, Colors.ONLINE, true, () -> st.request("friend_accept", friendSel));
			pill(ctx, mx, my, "Decline", bx, by, Colors.TEXT, false, () -> st.request("friend_decline", friendSel));
		} else if (sent) {
			pill(ctx, mx, my, "Cancel request", bx, by, Colors.TEXT, false, () -> st.request("friend_cancel", friendSel));
		} else if (f != null) {
			String u = f.uuid;
			bx = pill(ctx, mx, my, "Chat", bx, by, Colors.ACCENT, true, () -> openChat(u));
			if (f.joinable()) bx = pill(ctx, mx, my, "Join " + fit(f.server, 90), bx, by, Colors.ONLINE, true, () -> Join.server(this, f));
			bx = pill(ctx, mx, my, "Remove", bx, by, Colors.TEXT, false, () -> confirm("Remove " + f.name + " from your friends?",
					"You can add them again later.", () -> st.request("friend_remove", u)));
			pill(ctx, mx, my, "Block", bx, by, 0xFFFF8A8A, false, () -> confirm("Block " + f.name + "?",
					"They can't message you or send requests, and they're removed from your friends. They aren't told.",
					() -> st.request("block", u)));

			// small facts box
			int fy = by + 30;
			ctx.fill(x0 + 18, fy, x1 - 18, fy + 40, 0x33000000);
			ctx.fill(x0 + 18, fy, x1 - 18, fy + 1, 0x14FFFFFF);
			List<ChatMessage> c = st.chat(u);
			ctx.drawTextWithShadow(textRenderer, "Messages", x0 + 28, fy + 8, Colors.MUTED);
			ctx.drawTextWithShadow(textRenderer, String.valueOf(c.size()), x0 + 28, fy + 22, 0xFFFFFFFF);
			int mid = (x0 + x1) / 2;
			ctx.drawTextWithShadow(textRenderer, "Last talked", mid, fy + 8, Colors.MUTED);
			ctx.drawTextWithShadow(textRenderer, c.isEmpty() ? "never" : Ago.of(c.get(c.size() - 1).ts), mid, fy + 22, 0xFFFFFFFF);
			ctx.drawTextWithShadow(textRenderer, "Chess, calls and profiles are coming in the next updates.", x0 + 18, fy + 52, 0xFF5C616B);
		}
	}

	private String personName(String uuid) {
		for (Store.Person p : Store.get().incoming) if (p.uuid().equals(uuid)) return p.name();
		for (Store.Person p : Store.get().outgoing) if (p.uuid().equals(uuid)) return p.name();
		return Store.get().nameOf(uuid);
	}

	/** Ping bars like the server list. */
	private void signal(DrawContext ctx, int x, int y) {
		for (int i = 0; i < 4; i++) {
			int h = 2 + i * 2;
			ctx.fill(x + i * 3, y + 8 - h, x + i * 3 + 2, y + 8, Colors.ONLINE);
		}
	}

	// ---------- settings

	private void drawSettings(DrawContext ctx, int mx, int my) {
		Store st = Store.get();
		DeflinkConfig cfg = DeflinkConfig.get();
		int half = (pw - 30) / 2;
		int lx = px + 14, rx = px + 20 + half;
		int y = py + HEADER + 12;

		heading(ctx, Icons.SHIELD, "Privacy", lx, y);
		y += 18;
		ctx.drawTextWithShadow(textRenderer, "Who can message me", lx, y, Colors.TEXT);
		y += 12;
		int sw = (half - 4) / 3;
		for (int i = 0; i < WHO.length; i++) {
			String w = WHO[i];
			boolean on = w.equals(st.whoCanMessage);
			int x = lx + i * (sw + 2);
			boolean hov = in(mx, my, x, y, x + sw, y + 16);
			ctx.fill(x, y, x + sw, y + 16, on ? 0xFF2B6E6E : hov ? 0xFF262A31 : 0xFF1B1D22);
			String label = Character.toUpperCase(w.charAt(0)) + w.substring(1);
			center(ctx, label, x + sw / 2, y + 4, on ? 0xFFFFFFFF : Colors.MUTED);
			if (RelayConnection.get().isOnline()) hit(x, y, x + sw, y + 16, () -> { click(); st.setWhoCanMessage(w); });
		}
		y += 24;
		y = toggle(ctx, mx, my, "Show my server to friends", "They see it next to your name, and can join you.", cfg.shareServer, lx, y, half, () -> {
			cfg.shareServer = !cfg.shareServer;
			DeflinkConfig.save();
			DeflinkClient.resendPresence();
		});
		y = toggle(ctx, mx, my, "Popups and sounds", "For messages, requests and friends coming online.", cfg.toasts, lx, y, half, () -> {
			cfg.toasts = !cfg.toasts;
			DeflinkConfig.save();
		});

		y += 6;
		ctx.drawTextWithShadow(textRenderer, "Blocked players (" + st.blocked.size() + ")", lx, y, Colors.TEXT);
		y += 12;
		if (st.blocked.isEmpty()) ctx.drawTextWithShadow(textRenderer, "Nobody blocked.", lx, y + 2, Colors.MUTED);
		for (Store.Person p : st.blocked) {
			if (y > py + ph - FOOTER - 20) break;
			ctx.drawTextWithShadow(textRenderer, p.name(), lx, y + 4, Colors.MUTED);
			pillRight(ctx, mx, my, "Unblock", lx + half, y, Colors.TEXT, () -> st.request("unblock", p.uuid()));
			y += 18;
		}

		// right column
		int ry = py + HEADER + 12;
		heading(ctx, Icons.EYE, "Relay server", rx, ry);
		ry += 18;
		ctx.drawTextWithShadow(textRenderer, "Address", rx, ry, Colors.TEXT);
		ry += 10;
		boolean focused = relayField != null && relayField.isFocused();
		ctx.fill(rx, ry, rx + half - 6, ry + 18, focused ? 0xFF55FFFF : 0xFF2C2F37);
		ctx.fill(rx + 1, ry + 1, rx + half - 7, ry + 17, 0xFF0F1013);
		ry += 24;
		pill(ctx, mx, my, "Save and reconnect", rx, ry, Colors.ACCENT, true, () -> {
			if (relayField == null) return;
			cfg.relayUrl = relayField.getText().trim();
			DeflinkConfig.save();
			relayText = null;
			RelayConnection.get().reconnect();
		});
		ry += 30;
		drawWrapped(ctx, "Your chat history is saved on your PC (config/deflink). The relay deletes messages as soon as they're delivered.", rx, ry, half - 10, Colors.MUTED);
	}

	private void heading(DrawContext ctx, Icons.Icon icon, String text, int x, int y) {
		Icons.draw(ctx, icon, x, y, 1);
		ctx.drawTextWithShadow(textRenderer, text, x + 12, y, 0xFFFFFFFF);
	}

	private int toggle(DrawContext ctx, int mx, int my, String label, String help, boolean on, int x, int y, int w, Runnable flip) {
		ctx.drawTextWithShadow(textRenderer, label, x, y, Colors.TEXT);
		ctx.drawTextWithShadow(textRenderer, fit(help, w - 34), x, y + 10, Colors.MUTED);
		int tx = x + w - 26, ty = y + 3;
		ctx.fill(tx, ty, tx + 22, ty + 12, on ? 0xFF2B9E9E : 0xFF3A3F4A);
		int kx = on ? tx + 11 : tx + 1;
		ctx.fill(kx, ty + 1, kx + 10, ty + 11, 0xFFFFFFFF);
		hit(x, y, x + w, y + 20, () -> { click(); flip.run(); });
		return y + 26;
	}

	// ------------------------------------------------------------------ widgets drawn by hand

	/** A button whose left edge is x. Returns the x for the next button. */
	private int pill(DrawContext ctx, int mx, int my, String label, int x, int y, int color, boolean filled, Runnable action) {
		int w = textRenderer.getWidth(label) + 16;
		boolean hov = in(mx, my, x, y, x + w, y + 18);
		int rgb = color & 0x00FFFFFF;
		ctx.fill(x, y, x + w, y + 18, filled ? (rgb | 0xAA000000) : (hov ? 0xFF3A3E48 : 0xFF2C2F37));
		ctx.fill(x + 1, y + 1, x + w - 1, y + 17, 0xFF17191E);
		if (filled) ctx.fill(x + 1, y + 1, x + w - 1, y + 17, rgb | (hov ? 0x55000000 : 0x30000000));
		else if (hov) ctx.fill(x + 1, y + 1, x + w - 1, y + 17, 0x10FFFFFF);
		ctx.fill(x + 1, y + 1, x + w - 1, y + 2, 0x18FFFFFF);
		ctx.drawTextWithShadow(textRenderer, label, x + 8, y + 5, filled ? 0xFFFFFFFF : color);
		hit(x, y, x + w, y + 18, () -> { click(); action.run(); });
		return x + w + 4;
	}

	/** A small button whose right edge is right. Returns the x for the next button, to its left. */
	private int pillRight(DrawContext ctx, int mx, int my, String label, int right, int y, int color, Runnable action) {
		int w = textRenderer.getWidth(label) + 12;
		int x = right - w;
		boolean hov = in(mx, my, x, y, right, y + 15);
		ctx.fill(x, y, right, y + 15, hov ? 0xFF3A3E48 : 0xFF2C2F37);
		ctx.fill(x + 1, y + 1, right - 1, y + 14, hov ? 0xFF22252C : 0xFF17191E);
		ctx.drawTextWithShadow(textRenderer, label, x + 6, y + 4, color);
		hit(x, y, right, y + 15, () -> { click(); action.run(); });
		return x - 4;
	}

	private void hit(int x1, int y1, int x2, int y2, Runnable action) {
		hits.add(new Hit(x1, y1, x2, y2, action));
	}

	private static boolean in(int mx, int my, int x1, int y1, int x2, int y2) {
		return mx >= x1 && mx < x2 && my >= y1 && my < y2;
	}

	private void center(DrawContext ctx, String s, int cx, int y, int color) {
		ctx.drawTextWithShadow(textRenderer, s, cx - textRenderer.getWidth(s) / 2, y, color);
	}

	private void drawWrapped(DrawContext ctx, String s, int x, int y, int w, int color) {
		for (OrderedText line : textRenderer.wrapLines(StringVisitable.plain(s), w)) {
			ctx.drawTextWithShadow(textRenderer, line, x, y, color);
			y += 10;
		}
	}

	private String fit(String s, int maxWidth) {
		if (s == null) return "";
		if (textRenderer.getWidth(s) <= maxWidth) return s;
		return textRenderer.trimToWidth(s, Math.max(0, maxWidth - textRenderer.getWidth("..."))) + "...";
	}

	private static int withAlpha(int argb, int alpha) {
		return (Math.max(4, Math.min(255, alpha)) << 24) | (argb & 0x00FFFFFF);
	}

	private void click() {
		MinecraftClient.getInstance().getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK.value(), 1.0f, 0.25f));
	}

	private void confirm(String title, String message, Runnable yes) {
		MinecraftClient mc = MinecraftClient.getInstance();
		mc.setScreen(new ConfirmScreen(ok -> {
			if (ok) yes.run();
			mc.setScreen(this);
		}, Text.literal(title), Text.literal(message)));
	}

	private void confirmBlock() {
		String u = chatWith, name = Store.get().nameOf(u);
		confirm("Block " + name + "?", "They can't message you or send requests, and they're removed from your friends. They aren't told.",
				() -> Store.get().request("block", u));
	}

	private void confirmReport() {
		String u = chatWith, name = Store.get().nameOf(u);
		confirm("Report " + name + "?", "Your last 20 messages with them are sent so a moderator can see what happened.",
				() -> Store.get().report(u, "Reported from chat"));
	}

	// ------------------------------------------------------------------ input

	@Override
	public boolean mouseClicked(Click click, boolean doubled) {
		double x = click.x(), y = click.y();
		for (int i = hits.size() - 1; i >= 0; i--) {
			Hit h = hits.get(i);
			if (x >= h.x1 && x < h.x2 && y >= h.y1 && y < h.y2) {
				h.action.run();
				return true;
			}
		}
		return super.mouseClicked(click, doubled);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		if (tab != Tab.SETTINGS && mouseX < px + SIDE) {
			sideScroll = Math.max(0, sideScroll - (int) (verticalAmount * 16));
		} else if (tab == Tab.CHATS) {
			chatScroll = Math.max(0, chatScroll + (int) (verticalAmount * 20));
		}
		return true;
	}

	@Override
	public boolean keyPressed(KeyInput key) {
		int k = key.key();
		if (k == GLFW.GLFW_KEY_ENTER || k == GLFW.GLFW_KEY_KP_ENTER) {
			if (input != null && input.isFocused()) { sendTyped(); return true; }
			if (addField != null && addField.isFocused()) { sendFriendRequest(); return true; }
		}
		boolean typing = (input != null && input.isFocused()) || (addField != null && addField.isFocused()) || (relayField != null && relayField.isFocused());
		if (!typing && DeflinkClient.isOpenKey(key)) {
			close();
			return true;
		}
		return super.keyPressed(key);
	}

	/** Screens like the confirm dialog come back here. */
	public static Screen create() {
		return new DeflinkScreen();
	}
}
