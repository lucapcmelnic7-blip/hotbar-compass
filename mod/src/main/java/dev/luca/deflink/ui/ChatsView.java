package dev.luca.deflink.ui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.cosmetics.Reactions;
import dev.luca.deflink.net.Wire;
import dev.luca.deflink.team.Boards;
import dev.luca.deflink.team.Docs;
import dev.luca.deflink.team.Events;
import dev.luca.deflink.team.Images;
import dev.luca.deflink.team.LinkPreview;
import dev.luca.deflink.team.Polls;
import dev.luca.deflink.team.Recorder;
import dev.luca.deflink.team.Stickers;
import dev.luca.deflink.team.TeamStore;
import dev.luca.deflink.team.TeamStore.ChatMsg;
import dev.luca.deflink.team.Voice;
import dev.luca.deflink.team.VoiceNotes;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The chat: conversations on the left, one of them on the right, and everything one can do with a message. */
final class ChatsView extends View {
	private static final int LEFT = 106, IN = 14, GUTTER = 44;

	private enum Pop { NONE, ITEMS, STICKERS, PINS, PLANS }
	private record Item(String icon, String label, int color, Runnable run) {}

	private TextFieldWidget input;
	private boolean draftsNew;
	private DeflinkScreen screen;
	private String ch = "";
	/** Right side. */
	private int cx, cw, top, bottom;

	/** Distance from the newest message. */
	private float off, offTo;
	private String newest = "", jump, flash;
	private long flashAt;
	/** Messages after this are new since I opened the conversation. */
	private long newAfter = Long.MAX_VALUE;
	private float listScroll;

	private ChatMsg replyTo, editing;
	private Recorder rec;

	private Pop pop = Pop.NONE;
	private int bx, by, bw, bh, popContent;
	private float popScroll;
	private List<Item> items = List.of();
	private ChatMsg popMsg;
	/** What clicking a sticker does: 0 send it, 1 put it in the text, 2 react with it. */
	private int stickerMode;
	private String tip;

	// ------------------------------------------------------------------ opening

	@Override
	void init() {
		cx = x + LEFT + 8;
		cw = w - LEFT - 8;
		if (s != screen) { screen = s; ch = ""; pop = Pop.NONE; }
		if (wantPlans) { wantPlans = false; pop = Pop.PLANS; popScroll = 0; }
		input = s.field(cx + 21, y + h - 19, cw - 21 - 42 - 44, "", "Message");
		input.setMaxLength(500);
		if (!ch.equals(ts().openChat)) enter(ts().openChat);
		input.setPlaceholder(Text.literal(tr.trimToWidth("Message " + (ch.equals("team") ? "# team" : ts().nameOf(ch)), cw - 125)));
		input.setText(editing != null ? editing.text : Config.get().drafts.getOrDefault(ch, ""));
		input.setChangedListener(t -> { if (editing != null) return; if (t.isEmpty()) Config.get().drafts.remove(ch); else Config.get().drafts.put(ch, t); draftsNew = true; });
		s.focusOn(input);
	}

	private void enter(String c) {
		ch = c;
		off = offTo = 0;
		newest = "";
		jump = flash = null;
		replyTo = editing = null;
		newAfter = ts().unread.getOrDefault(c, 0) > 0 ? ts().mySeen.getOrDefault(c, Long.MAX_VALUE) : Long.MAX_VALUE;
	}

	private void show(String c) {
		if (rec != null && rec.on()) rec.cancel();
		pop = Pop.NONE;
		ts().openChat = c;
		s.reopen();
	}

	/** Leaving the page: a half-made recording isn't sent. */
	void left() { if (draftsNew) { draftsNew = false; Config.save(); } if (rec != null && rec.on()) rec.cancel(); }

	private boolean wantPlans;
	void openPlans() { ts().openChat = "team"; wantPlans = true; }

	/** Text I'm writing, for "... is typing". */
	String typed() { return input != null && input.isFocused() && editing == null ? input.getText() : ""; }

	// ------------------------------------------------------------------ sending

	private void send() {
		if (rec != null && rec.on()) { rec.finish(); return; }
		String t = input.getText().trim();
		if (t.isEmpty()) return;
		String sum = Calc.answer(t);
		if (sum != null) t = t.substring(1).trim() + " = " + sum;
		if (editing != null) {
			if (!t.equals(editing.text)) ts().chatOp("edit", editing.id, "text", t);
			stopEdit();
			return;
		}
		if (!dev.luca.deflink.net.TeamClient.get().isOnline()) { ts().notice("Not connected to your team"); return; }
		post("text", t, null);
		input.setText("");
	}

	/** Sends into the open conversation, as an answer if one is being answered. */
	private void post(String kind, String text, JsonObject extra) {
		if (replyTo != null) {
			if (extra == null) extra = new JsonObject();
			JsonObject re = new JsonObject();
			re.addProperty("id", replyTo.id);
			extra.add("re", re);
			replyTo = null;
		}
		ts().sendChat(ch, kind, text, extra);
		offTo = 0;
	}

	private void startEdit(ChatMsg c) {
		editing = c;
		replyTo = null;
		input.setText(c.text);
		s.focusOn(input);
	}

	private void stopEdit() {
		editing = null;
		input.setText(Config.get().drafts.getOrDefault(ch, ""));
	}

	private void reply(ChatMsg c) {
		if (editing != null) stopEdit();
		replyTo = c;
		s.focusOn(input);
	}

	private void record() {
		if (!ts().hostKnows26()) return;
		VoiceNotes.stopPlaying();
		String to = ch;
		rec = Recorder.start(180, (data, secs, wave) -> {
			if (data == null) { ts().notice("No microphone found"); return; }
			if (secs < 0.6f) { ts().notice("Too short, not sent"); return; }
			String id = Docs.newId();
			Docs.putFile(id, data);
			JsonObject e = new JsonObject();
			e.addProperty("blob", id);
			e.addProperty("s", Math.round(secs * 10) / 10.0);
			e.addProperty("w", wave);
			if (to.equals(ch)) post("voice", "sent a voice message", e); else ts().sendChat(to, "voice", "sent a voice message", e);
		});
		if (rec == null) ts().notice("You're recording something already");
	}

	/** A picture dropped on the window. */
	void dropped(List<Path> files) {
		Path f = files.get(0);
		menu(cx + 20, y + h, null, List.of(
				new Item("minecraft:painting", "Send this picture", 0, () -> Images.sendFile(ch, f)),
				new Item("minecraft:slime_ball", "Make a sticker of it", 0, () -> mc.setScreen(new StickerScreen(s, f)))));
	}

	// ------------------------------------------------------------------ keys and mouse

	@Override
	boolean key(KeyInput k) {
		int c = k.key();
		if (c == GLFW.GLFW_KEY_ESCAPE) {
			if (pop != Pop.NONE) { pop = Pop.NONE; return true; }
			if (rec != null && rec.on()) { rec.cancel(); return true; }
			if (editing != null) { stopEdit(); return true; }
			if (replyTo != null) { replyTo = null; return true; }
			return false;
		}
		boolean enter = c == GLFW.GLFW_KEY_ENTER || c == GLFW.GLFW_KEY_KP_ENTER;
		if (enter && (input.isFocused() || rec != null && rec.on())) { send(); return true; }
		if (c == GLFW.GLFW_KEY_UP && input.isFocused() && input.getText().isEmpty() && editing == null) {
			List<ChatMsg> l = msgs();
			for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).from.equals(ts().myUuid()) && l.get(i).kind.equals("text") && !l.get(i).deleted()) { startEdit(l.get(i)); return true; }
		}
		return false;
	}

	/** Messages on screen: index, top, bottom. */
	private final List<int[]> shown = new ArrayList<>();

	private ChatMsg at(double mx, double my) {
		if (mx < cx || mx >= cx + cw || my < top || my >= bottom) return null;
		List<ChatMsg> l = msgs();
		for (int[] r : shown) if (my >= r[1] && my < r[2] && r[0] < l.size()) return l.get(r[0]);
		return null;
	}

	private boolean inPop(double mx, double my) { return pop != Pop.NONE && mx >= bx && mx < bx + bw && my >= by && my < by + bh; }

	private String clicked;
	private long clickedAt;
	/** Conversations on screen: {who, {top, bottom}}. */
	private final List<Object[]> left = new ArrayList<>();

	private void person(String u, int px, int py) {
		boolean on = ts().members.containsKey(u) && ts().members.get(u).online;
		List<Item> l = new ArrayList<>();
		l.add(new Item("minecraft:name_tag", "Nickname (only you see it)", 0, () -> mc.setScreen(new NickScreen(s, u))));
		if (on) l.add(new Item("minecraft:soul_lantern", "Go along as a spirit", 0, () -> { if (mc.world == null) { ts().notice("Enter any world first"); return; } dev.luca.deflink.worlds.Spirit.ask(u); if (dev.luca.deflink.worlds.Spirit.on() != null) mc.setScreen(new SpiritScreen(s)); }));
		menu(px, py, null, l);
	}

	@Override
	boolean click(double mx, double my, int button) {
		if (button == 0 && !inPop(mx, my)) {
			// two quick clicks: a heart
			ChatMsg c = pop == Pop.NONE ? at(mx, my) : null;
			long now = System.currentTimeMillis();
			if (c != null && !c.deleted() && c.id.equals(clicked) && now - clickedAt < 320) { clicked = null; ts().chatOp("react", c.id, "e", "r2"); return true; }
			clicked = c == null || c.kind.matches("image|board|chunk|poll|voice") ? null : c.id;
			clickedAt = now;
			return false;
		}
		if (button != 1) return false;
		// a teammate on the left
		if (mx < cx) {
			for (Object[] o : left) { int[] b = (int[]) o[1]; String u = (String) o[0]; if (!u.equals("team") && my >= b[0] && my < b[1]) { person(u, (int) mx, (int) my); return true; } }
			return false;
		}
		if (inPop(mx, my)) {
			if (pop == Pop.STICKERS) for (Object[] c : cells) {
				int[] r = (int[]) c[1];
				if (mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[2] && c[0] instanceof Docs.Doc d && Docs.mayRemove("sticker", d))
					s.confirm("Delete the sticker " + Stickers.name(d) + "?", "Nobody can send it any more. It stays in messages that have it.", () -> Docs.remove("sticker", d.id()));
			}
			return true;
		}
		ChatMsg c = at(mx, my);
		pop = Pop.NONE;
		if (c == null) return false;
		messageMenu(c, (int) mx, (int) my);
		return true;
	}

	@Override
	boolean scrolled(double mx, double my, double v) {
		if (inPop(mx, my)) { popScroll = Math.max(0, Math.min(Math.max(0, popContent - popView()), popScroll - (float) v * 24)); return true; }
		if (mx < cx) { listScroll = Math.max(0, listScroll - (float) v * 22); return true; }
		pop = Pop.NONE;
		offTo = Math.max(0, offTo + (float) v * 28);
		return true;
	}

	// ------------------------------------------------------------------ drawing

	private static String name(ChatMsg c) { return TeamStore.shown(c.from, c.name); }

	private List<ChatMsg> msgs() { return ts().chats.getOrDefault(ch, List.of()); }

	@Override
	void draw(DrawContext ctx) {
		if (!ch.equals(ts().openChat)) { mc.execute(() -> s.reopen()); return; }
		int kx = mx, ky = my;
		tip = null;
		if (inPop(mx, my)) mx = my = -9999;
		people(ctx);
		header(ctx);
		String sum = Calc.answer(input.getText());
		boolean bar = replyTo != null || editing != null || sum != null;
		top = y + 21;
		bottom = y + h - 23 - (bar ? 15 : 0);
		messages(ctx);
		if (sum != null) {
			ctx.fill(cx, bottom + 2, cx + cw, bottom + 15, 0x50000000);
			text(ctx, "= " + sum, cx + 6, bottom + 5, cw - 90, Theme.GOOD);
			right(ctx, "Enter: send it", cx + cw - 5, bottom + 5, DIM);
		} else if (bar) {
			ChatMsg c = editing != null ? editing : replyTo;
			ctx.fill(cx, bottom + 2, cx + cw, bottom + 15, 0x50000000);
			ctx.fill(cx, bottom + 2, cx + 2, bottom + 15, Theme.ACC);
			String t = editing != null ? "Editing: " : "Answering " + (c.from.equals(ts().myUuid()) ? "yourself" : name(c)) + ": ";
			ctx.drawText(tr, t, cx + 6, bottom + 5, Theme.ACC, false);
			text(ctx, TeamStore.preview(c.kind, c.text), cx + 6 + tr.getWidth(t), bottom + 5, cw - 26 - tr.getWidth(t), MUT);
			btn(ctx, cx + cw - 14, bottom + 2, 13, 13, "×", null, 0, () -> { if (editing != null) stopEdit(); else replyTo = null; });
		}
		writing(ctx);
		mx = kx; my = ky;
	}

	/** Conversations, and the call below them. */
	private void people(DrawContext ctx) {
		TeamStore ts = ts();
		Theme.well(ctx, x, y, x + LEFT, y + h);
		List<String[]> call = new ArrayList<>();
		if (Voice.inCall) call.add(new String[]{ts.myUuid(), Voice.muted ? "1" : "0", Voice.deafened ? "1" : "0"});
		for (var e : Voice.callers.entrySet()) call.add(new String[]{e.getKey(), String.valueOf(e.getValue()[0]), String.valueOf(e.getValue()[1])});
		int rows = Math.min(call.size(), Math.max(1, (h - 130) / 13)), cb = y + h - 21 - (Voice.inCall ? 40 : 0) - 13 - rows * 12;
		// who's in the call
		ctx.fill(x + 4, cb, x + LEFT - 4, cb + 1, 0x28FFFFFF);
		ctx.drawText(tr, call.isEmpty() ? "No one in the call" : "In the call", x + 5, cb + 4, DIM, false);
		int yy = cb + 14;
		for (int i = 0; i < rows; i++) {
			String[] c = call.get(i);
			boolean me = c[0].equals(ts.myUuid()), talk = Voice.speaking.containsKey(c[0]) || me && Voice.isTalking();
			if (talk) ctx.fill(x + 5, yy, x + 15, yy + 10, Theme.GOOD);
			head(ctx, c[0], x + 6, yy + 1, 8);
			text(ctx, me ? "You" : ts.nameOf(c[0]), x + 19, yy + 1, 60, talk ? Theme.GOOD : TXT);
			String st = c[2].equals("1") ? "deaf" : c[1].equals("1") ? "muted" : "";
			if (!st.isEmpty()) right(ctx, st, x + LEFT - 5, yy + 1, Theme.BAD);
			yy += 12;
		}
		int b = y + h - 21, bw3 = (LEFT - 12) / 3;
		if (!Voice.inCall) btn(ctx, x + 4, b, LEFT - 8, 17, "Join call", "minecraft:goat_horn", 0, Voice::joinCall);
		else {
			btn(ctx, x + 4, b, bw3, 17, Voice.muted ? "§cMuted" : "Mute", null, 0, Voice::toggleMute);
			btn(ctx, x + 6 + bw3, b, bw3, 17, Voice.deafened ? "§cDeaf" : "Deaf", null, 0, Voice::toggleDeafen);
			btn(ctx, x + 8 + 2 * bw3, b, bw3, 17, "§cLeave", null, 0, Voice::leaveCall);
			btn(ctx, x + 4, b - 19, LEFT - 8, 17, Config.get().openMic ? "Open mic" : "Push to talk", null, 0, () -> { Config.get().openMic = !Config.get().openMic; Config.save(); });
			btn(ctx, x + 4, b - 38, LEFT - 8, 17, "Soundboard", "minecraft:note_block", 0, () -> mc.setScreen(new SoundboardScreen(s)));
		}
		// conversations
		List<String> l = new ArrayList<>();
		l.add("team");
		for (TeamStore.Member m : ts.members.values()) if (!m.uuid.equals(ts.myUuid())) l.add(m.uuid);
		int y0 = y + 2, y1 = cb - 2;
		listScroll = Math.max(0, Math.min(listScroll, Math.max(0, l.size() * 23 - (y1 - y0))));
		ctx.enableScissor(x + 1, y0, x + LEFT - 1, y1);
		int ry = y0 - Math.round(listScroll);
		left.clear();
		for (String c : l) {
			if (ry + 22 > y0 && ry < y1) { conversation(ctx, c, ry, y0, y1); left.add(new Object[]{c, new int[]{Math.max(ry, y0), Math.min(ry + 22, y1)}}); }
			ry += 23;
		}
		ctx.disableScissor();
	}

	private void conversation(DrawContext ctx, String c, int ry, int y0, int y1) {
		TeamStore ts = ts();
		boolean sel = c.equals(ch), talk = Voice.speaking.containsKey(c);
		float hv = hover("conv" + c, over(x + 2, Math.max(ry, y0), LEFT - 4, Math.min(ry + 22, y1) - Math.max(ry, y0)));
		if (sel || hv > 0) ctx.fill(x + 2, ry, x + LEFT - 2, ry + 22, sel ? Theme.acc(0x40) : (int) (hv * 22) << 24 | 0xFFFFFF);
		if (sel) ctx.fill(x + 2, ry, x + 4, ry + 22, Theme.ACC);
		int un = ts.unread.getOrDefault(c, 0), tw = un > 0 ? 60 : 74;
		TeamStore.Member m = ts.members.get(c);
		if (c.equals("team")) item(ctx, ts.teamIconStack(), x + 6, ry + 3, 16);
		else {
			head(ctx, c, x + 7, ry + 4, 13);
			ctx.fill(x + 16, ry + 13, x + 21, ry + 18, 0xFF0E0E10);
			ctx.fill(x + 17, ry + 14, x + 20, ry + 17, m != null && m.online ? 0xFF55FF55 : 0xFF5A5A60);
		}
		text(ctx, c.equals("team") ? "# team" : m == null ? c : ts.nameOf(c), x + 25, ry + 3, tw, TXT);
		List<ChatMsg> l = ts.chats.get(c);
		if (talk) text(ctx, "talking", x + 25, ry + 12, tw, Theme.GOOD);
		else if (l != null && !l.isEmpty()) { ChatMsg k = l.get(l.size() - 1); text(ctx, TeamStore.preview(k.kind, k.text), x + 25, ry + 12, tw, un > 0 ? TXT : DIM); }
		if (un > 0) {
			String n = un > 99 ? "99+" : String.valueOf(un);
			int nw = tr.getWidth(n) + 5;
			Theme.round(ctx, x + LEFT - 5 - nw, ry + 6, x + LEFT - 5, ry + 17, 3, Theme.ACC, Theme.ACC);
			ctx.drawText(tr, n, x + LEFT - 2 - nw, ry + 8, 0xFF141416, false);
		}
		if (Math.max(ry, y0) < Math.min(ry + 22, y1)) s.area(x + 2, Math.max(ry, y0), LEFT - 4, Math.min(ry + 22, y1) - Math.max(ry, y0), () -> { if (!sel) show(c); });
	}

	private void header(DrawContext ctx) {
		int rx = cx + cw;
		rx -= 17;
		btn(ctx, rx, y, 17, 17, "", "minecraft:comparator", 0, () -> mc.setScreen(new ChatSettingsScreen(s)));
		if (over(rx, y, 17, 17)) tip = "Chat settings";
		if (ch.equals("team")) {
			int open = Polls.open();
			String t = "Plans" + (open > 0 ? " " + open : "");
			int bw = tr.getWidth(t) + 25;
			rx -= bw + 3;
			btn(ctx, rx, y, bw, 17, t, "minecraft:clock", open > 0 ? Theme.ACC : 0, () -> toggle(Pop.PLANS));
		}
		int pins = ts().pinsIn(ch).size();
		if (pins > 0) {
			String t = "Pinned " + pins;
			int bw = tr.getWidth(t) + 10;
			rx -= bw + 3;
			btn(ctx, rx, y, bw, 17, t, null, 0, () -> toggle(Pop.PINS));
		}
		String title = ch.equals("team") ? ts().teamName.isEmpty() ? "Team" : ts().teamName : ts().nameOf(ch);
		text(ctx, title, cx + 3, y + 5, rx - cx - 8, TXT);
		// how I'm heard in the call
		int hx = cx + 12 + tr.getWidth(title);
		String hint = !Voice.error.isEmpty() ? Voice.error : !Voice.inCall ? "" : Voice.isTalking() ? "Talking" : Voice.deafened ? "Deafened" : Voice.muted ? "Muted" : Config.get().openMic ? "" : "Hold " + DeflinkClient.talkKey.getBoundKeyLocalizedText().getString() + " to talk";
		if (!hint.isEmpty() && rx - hx > 40) text(ctx, hint, hx, y + 5, rx - hx - 6, Voice.isTalking() ? Theme.GOOD : !Voice.error.isEmpty() || Voice.muted || Voice.deafened ? Theme.BAD : DIM);
	}

	private void toggle(Pop p) { pop = pop == p ? Pop.NONE : p; popScroll = 0; }

	/** The line at the bottom: writing, or recording. */
	private void writing(DrawContext ctx) {
		int iy = y + h - 19;
		boolean r = rec != null && rec.on();
		input.visible = !r;
		if (r) {
			if (input.isFocused()) s.focusOn(null);
			btn(ctx, cx, iy, 18, 19, "×", null, 0, rec::cancel);
			int x0 = cx + 21, x1 = cx + cw - 44;
			Theme.well(ctx, x0, iy, x1, iy + 19);
			boolean blink = System.currentTimeMillis() / 500 % 2 == 0;
			ctx.fill(x0 + 6, iy + 7, x0 + 11, iy + 12, blink ? 0xFFFF4A4A : 0xFF8A2C2C);
			String t = time(rec.seconds());
			ctx.drawText(tr, t, x0 + 16, iy + 6, TXT, false);
			int a = x0 + 24 + tr.getWidth(t), n = (x1 - a - 6) / 3;
			float[] f = rec.last(Math.max(0, n));
			for (int i = 0; i < f.length; i++) { int hh = 1 + Math.round(6 * (float) Math.sqrt(f[i])); ctx.fill(a + i * 3, iy + 9 - hh, a + i * 3 + 2, iy + 10 + hh, Theme.ACC); }
			btn(ctx, cx + cw - 41, iy, 41, 19, "Send", null, Theme.ACC, rec::finish);
			return;
		}
		btn(ctx, cx, iy, 18, 19, "+", null, 0, this::plus);
		int bx = cx + cw - 41 - 42;
		btn(ctx, bx, iy, 18, 19, "", "minecraft:slime_ball", 0, () -> { stickerMode = stickerMode == 2 ? 0 : stickerMode; popMsg = null; toggle(Pop.STICKERS); });
		if (over(bx, iy, 18, 19)) tip = "Stickers and emojis";
		btn(ctx, bx + 21, iy, 18, 19, "", "minecraft:goat_horn", 0, this::record);
		if (over(bx + 21, iy, 18, 19)) tip = "Voice message";
		btn(ctx, cx + cw - 41, iy, 41, 19, editing != null ? "Save" : "Send", null, input.getText().isBlank() ? 0 : Theme.ACC, this::send);
	}

	private void luck(String what) {
		if (!ts().hostKnows30()) return;
		JsonObject e = new JsonObject();
		e.addProperty("what", what);
		post("luck", "...", e);
	}

	private void plus() {
		if (pop == Pop.ITEMS && popMsg == null) { pop = Pop.NONE; return; }
		List<Item> l = new ArrayList<>();
		String c = ch;
		l.add(new Item("minecraft:spyglass", "Screenshot", 0, () -> { s.close(); Images.requestShot(c); }));
		l.add(new Item("minecraft:painting", "Picture from my PC", 0, () -> FilePick.picture("Pick a picture to send", f -> Images.sendFile(c, f))));
		l.add(new Item("minecraft:feather", "Drawing board", 0, () -> { if (ts().hostKnows26()) mc.setScreen(new BoardScreen(s, Boards.create(c, ts().myName() + "'s drawing").id)); }));
		if (ch.equals("team")) {
			l.add(new Item("minecraft:writable_book", "Poll", 0, () -> mc.setScreen(new PollScreen(s, false))));
			l.add(new Item("minecraft:clock", "Event", 0, () -> mc.setScreen(new PollScreen(s, true))));
			l.add(new Item("minecraft:chest", "Ask for items", 0, () -> mc.setScreen(new ItemPickerScreen(s, (item, n) -> Events.request(Registries.ITEM.getId(item).toString(), n)))));
		}
		l.add(new Item("minecraft:gold_nugget", "Coin, dice, who?", 0, () -> menu(cx, y + h - 21, null, List.of(
				new Item("minecraft:gold_nugget", "Flip a coin", 0, () -> luck("coin")),
				new Item("minecraft:bone_block", "Roll a die", 0, () -> luck("dice")),
				new Item("minecraft:player_head", "Pick somebody online", 0, () -> luck("who"))))));
		l.add(new Item("minecraft:grass_block", "3D view of my chunk", 0, () -> { dev.luca.deflink.chunk.ChunkShare.share(c); ts().notice("Shared a 3D view of your chunk"); }));
		menu(cx, y + h - 21, null, l);
	}

	// ------------------------------------------------------------------ messages

	/** What a message looks like at some width. */
	private static final class Look {
		int w = -1, ver;
		List<List<Run>> lines = List.of();
		boolean big;
		String link, hm;
		long day;
	}
	/** A piece of a line: words, or a picture (reaction key). */
	private record Run(int x, String text, String pic) {}

	private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm"), DAY = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH);

	private Look look(ChatMsg c, int w) {
		Look k = (Look) c.view;
		if (k == null) {
			c.view = k = new Look();
			LocalDateTime t = LocalDateTime.ofInstant(Instant.ofEpochMilli(c.time), ZoneId.systemDefault());
			k.hm = t.format(HM);
			k.day = t.toLocalDate().toEpochDay();
			k.link = c.kind.equals("text") ? LinkPreview.find(c.text) : null;
		}
		if (k.w != w || k.ver != Docs.version) { k.w = w; k.ver = Docs.version; if (!c.deleted()) wrap(k, c.text, w); }
		return k;
	}

	/** Reaction key of an emoji name: r0..r7 or s and an id. Null = no such thing. */
	private static String emoji(String name) {
		String id = Stickers.byName(name);
		if (id != null) return "s" + id;
		for (int i = 0; i < Reactions.ALL.length; i++) if (Reactions.ALL[i][0].equals(name)) return "r" + i;
		return null;
	}

	private static final java.util.regex.Pattern EMOJI = java.util.regex.Pattern.compile(":([a-z0-9_]{1,16}):");

	private void wrap(Look k, String text, int w) {
		// cut into words, spaces and pictures
		List<String[]> parts = new ArrayList<>();
		int pics = 0;
		boolean words = false;
		var m = EMOJI.matcher(text);
		int p = 0;
		while (m.find(p)) {
			String e = emoji(m.group(1));
			if (e == null) { split(parts, text.substring(p, m.end() - 1)); words = true; p = m.end() - 1; continue; }
			if (m.start() > p) { String b = text.substring(p, m.start()); split(parts, b); words |= !b.isBlank(); }
			parts.add(new String[]{null, e});
			pics++;
			p = m.end();
		}
		if (p < text.length()) { String b = text.substring(p); split(parts, b); words |= !b.isBlank(); }
		k.big = pics > 0 && pics <= 3 && !words;
		int ew = k.big ? 27 : 11;
		List<List<Run>> out = new ArrayList<>();
		List<Run> line = new ArrayList<>();
		StringBuilder run = new StringBuilder();
		int lx = 0, rx = 0;
		for (String[] q : parts) {
			if (q[0] == null) {
				if (!run.isEmpty()) { line.add(new Run(rx, run.toString(), null)); run.setLength(0); }
				if (lx + ew > w && lx > 0) { out.add(line); line = new ArrayList<>(); lx = 0; }
				line.add(new Run(lx, null, q[1]));
				lx += ew;
				rx = lx;
				continue;
			}
			String t = q[0];
			while (!t.isEmpty()) {
				int tw = tr.getWidth(t);
				boolean nl = t.equals("\n");
				if (!nl && lx + tw <= w) { if (run.isEmpty()) rx = lx; run.append(t); lx += tw; break; }
				if (!nl && lx == 0) {
					// one endless word
					String a = tr.trimToWidth(t, w);
					if (a.isEmpty()) a = t.substring(0, 1);
					run.append(a);
					rx = 0;
					t = t.substring(a.length());
				} else if (nl || t.isBlank()) t = "";
				if (!run.isEmpty()) line.add(new Run(rx, run.toString(), null));
				run.setLength(0);
				out.add(line);
				line = new ArrayList<>();
				lx = rx = 0;
			}
		}
		if (!run.isEmpty()) line.add(new Run(rx, run.toString(), null));
		if (!line.isEmpty() || out.isEmpty()) out.add(line);
		k.lines = out;
	}

	private static void split(List<String[]> into, String t) {
		int a = 0;
		for (int i = 0; i < t.length(); i++) {
			char c = t.charAt(i);
			if (c == ' ' || c == '\n') { if (i > a) into.add(new String[]{t.substring(a, i), null}); into.add(new String[]{String.valueOf(c), null}); a = i + 1; }
		}
		if (a < t.length()) into.add(new String[]{t.substring(a), null});
	}

	private static String link(Look k) { return k.link != null && !LinkPreview.failed(k.link) ? k.link : null; }

	private int bodyHeight(ChatMsg c, Look k) {
		if (c.deleted()) return 10;
		return switch (c.kind) {
			case "image" -> { Images.Loaded i = Images.get(Wire.str(c.raw, "img", "")); yield i == null ? 10 : picH(i) + 3; }
			case "request" -> 26;
			case "chunk" -> 83;
			case "invite" -> 15;
			case "voice" -> 21;
			case "sticker" -> 66;
			case "board" -> Boards.peek(Wire.str(c.raw, "board", "")).gone ? 10 : 115;
			case "poll" -> { Docs.Doc d = Polls.of(c); yield d == null ? k.lines.size() * 10 : pollHeight(d) + 2; }
			default -> k.lines.size() * (k.big ? 27 : 10) + (link(k) != null ? 47 : 0);
		};
	}

	private static int picW(Images.Loaded i) { return Math.max(20, Math.min(170, i.w() * picH(i) / Math.max(1, i.h()))); }
	private static int picH(Images.Loaded i) { return Math.max(12, Math.min(110, i.h() * 170 / Math.max(1, i.w()))); }

	private boolean newDay(List<ChatMsg> l, int i, int w) { return i == 0 || look(l.get(i), w).day != look(l.get(i - 1), w).day; }
	private boolean firstNew(List<ChatMsg> l, int i) { return l.get(i).time > newAfter && (i == 0 || l.get(i - 1).time <= newAfter) && !l.get(i).from.equals(ts().myUuid()); }
	/** Hangs on to the message above: same person, a few minutes, nothing in between. */
	private boolean joined(List<ChatMsg> l, int i, int w) {
		if (i == 0) return false;
		ChatMsg a = l.get(i - 1), b = l.get(i);
		return a.from.equals(b.from) && b.time - a.time < 300_000 && b.re() == null && !newDay(l, i, w) && !firstNew(l, i);
	}

	private int height(List<ChatMsg> l, int i, int w) {
		ChatMsg c = l.get(i);
		Look k = look(c, w);
		return (newDay(l, i, w) ? 18 : 0) + (firstNew(l, i) ? 13 : 0) + (joined(l, i, w) ? 2 : 17) + (c.re() != null ? 11 : 0) + bodyHeight(c, k) + (c.reacts() != null ? 15 : 0);
	}

	private void messages(DrawContext ctx) {
		TeamStore ts = ts();
		Theme.well(ctx, cx, top, cx + cw, bottom);
		List<ChatMsg> l = msgs();
		int n = l.size(), tw = cw - 8 - IN - GUTTER, vh = bottom - top;
		long now = System.currentTimeMillis();
		shown.clear();
		if (n == 0) {
			ts.loadOlder(ch);
			ctx.drawCenteredTextWithShadow(tr, "No messages yet", cx + cw / 2, (top + bottom) / 2 - 9, TXT);
			ctx.drawCenteredTextWithShadow(tr, dev.luca.deflink.net.TeamClient.get().isOnline() ? "Say hello." : "Not connected right now.", cx + cw / 2, (top + bottom) / 2 + 3, MUT);
			typing(ctx);
			return;
		}
		int[] hs = new int[n];
		int total = 8;
		for (int i = 0; i < n; i++) total += hs[i] = height(l, i, tw);
		List<String> typers = ts.typingIn(ch);
		int foot = typers.isEmpty() ? 0 : 11;
		total += foot;
		int max = Math.max(0, total - vh);
		// new ones at the bottom don't push away what I'm reading further up
		String last = l.get(n - 1).id;
		if (!last.equals(newest)) {
			if (!newest.isEmpty() && offTo > 2) for (int i = n - 1, d = 0; i >= 0; d += hs[i--]) if (l.get(i).id.equals(newest)) { off += d; offTo += d; break; }
			newest = last;
		}
		if (jump != null) {
			int at = -1, below = 0;
			for (int i = n - 1; i >= 0; i--) { if (l.get(i).id.equals(jump)) { at = i; break; } below += hs[i]; }
			if (at >= 0) { offTo = below + hs[at] / 2f - vh / 2f; flash = jump; flashAt = now; jump = null; }
			else if (ts.allLoaded(ch)) { ts.notice("That message is too far back"); jump = null; }
			else ts.loadOlder(ch);
		}
		offTo = Math.max(0, Math.min(max, offTo));
		off += (offTo - off) * (Theme.moves() ? 0.35f : 1);
		if (Math.abs(offTo - off) < 0.6f) off = offTo;
		if (offTo >= max - 30) ts.loadOlder(ch);
		if (offTo < 3 && mc.isWindowFocused() && jump == null) ts.markSeen(ch, l.get(n - 1).time);

		Map<Integer, List<String>> seen = seen(l);
		boolean inside = over(cx, top, cw, vh);
		ctx.enableScissor(cx + 1, top + 1, cx + cw - 1, bottom - 1);
		int yb = bottom - 4 - foot + Math.round(off);
		int hot = -1, hotY = 0;
		for (int i = n - 1; i >= 0 && yb > top; i--) {
			int y0 = yb - hs[i];
			if (y0 < bottom) {
				int first = message(ctx, l, i, y0, yb, tw, seen.get(i), inside);
				shown.add(new int[]{i, first, yb});
				if (inside && my >= first && my < yb && !l.get(i).deleted()) { hot = i; hotY = first; }
			}
			yb = y0;
		}
		if (hot >= 0) tools(ctx, l.get(hot), Math.max(top + 2, hotY - 3));
		ctx.disableScissor();
		typing(ctx);
		if (max > 0) {
			int knob = Math.max(14, vh * vh / total), ky = top + 2 + Math.round((vh - 4 - knob) * (1 - off / max));
			ctx.fill(cx + cw - 3, ky, cx + cw - 1, ky + knob, Theme.acc(150));
		}
		if (offTo > 60) {
			int un = ts.unread.getOrDefault(ch, 0);
			String t = un > 0 ? un + " new ↓" : "↓";
			int bw = tr.getWidth(t) + 12;
			btn(ctx, cx + cw - 8 - bw, bottom - 20, bw, 16, t, null, un > 0 ? Theme.ACC : 0, () -> offTo = 0);
		}
	}

	private void typing(DrawContext ctx) {
		List<String> t = ts().typingIn(ch);
		if (t.isEmpty()) return;
		String who = t.size() == 1 ? t.get(0) + " is typing" : t.size() == 2 ? t.get(0) + " and " + t.get(1) + " are typing" : "Several people are typing";
		text(ctx, who + ".".repeat((int) (System.currentTimeMillis() / 350 % 4)), cx + 6, bottom - 12, cw - 12, DIM);
	}

	/** Message -> whose last read one it is. */
	private Map<Integer, List<String>> seen(List<ChatMsg> l) {
		Map<Integer, List<String>> out = new HashMap<>();
		TeamStore ts = ts();
		Map<String, Long> t = ch.equals("team") ? ts.seenTeam : ts.seenDm.containsKey(ch) ? Map.of(ch, ts.seenDm.get(ch)) : Map.of();
		for (var e : t.entrySet()) {
			if (e.getKey().equals(ts.myUuid()) || !ts.members.containsKey(e.getKey())) continue;
			for (int i = l.size() - 1; i >= Math.max(0, l.size() - 400); i--) {
				ChatMsg c = l.get(i);
				if (c.from.equals(e.getKey())) break; // they wrote after it, so they know it
				if (c.time <= e.getValue()) { out.computeIfAbsent(i, k -> new ArrayList<>()).add(e.getKey()); break; }
			}
		}
		return out;
	}

	/** Draws one; returns where it really begins (below the date line). */
	private int message(DrawContext ctx, List<ChatMsg> l, int i, int y0, int y1, int tw, List<String> seen, boolean inside) {
		ChatMsg c = l.get(i);
		Look k = look(c, tw);
		int mxx = cx + 5, yy = y0;
		if (newDay(l, i, tw)) {
			long today = LocalDate.now().toEpochDay();
			String t = k.day == today ? "Today" : k.day == today - 1 ? "Yesterday" : LocalDate.ofEpochDay(k.day).format(DAY);
			int half = tr.getWidth(t) / 2 + 6, mid = cx + cw / 2;
			ctx.fill(cx + 8, yy + 10, mid - half, yy + 11, 0x20FFFFFF);
			ctx.fill(mid + half, yy + 10, cx + cw - 8, yy + 11, 0x20FFFFFF);
			center(ctx, t, mid, yy + 7, DIM);
			yy += 18;
		}
		if (firstNew(l, i)) {
			ctx.fill(cx + 8, yy + 6, cx + cw - 30, yy + 7, Theme.acc(120));
			right(ctx, "new", cx + cw - 8, yy + 3, Theme.ACC);
			yy += 13;
		}
		boolean joined = joined(l, i, tw);
		int first = yy + (joined ? 1 : 4);
		boolean hot = inside && my >= first && my < y1;
		if (c.mentionsMe) { ctx.fill(cx + 1, first, cx + cw - 4, y1, Theme.acc(0x20)); ctx.fill(cx + 1, first, cx + 3, y1, Theme.ACC); }
		if (hot) ctx.fill(cx + 1, first, cx + cw - 4, y1, 0x0EFFFFFF);
		if (c.id.equals(flash)) { float f = 1 - (System.currentTimeMillis() - flashAt) / 1800f; if (f <= 0) flash = null; else ctx.fill(cx + 1, first, cx + cw - 4, y1, Theme.acc((int) (90 * Math.min(1, f * 2)))); }
		yy += joined ? 2 : 6;
		if (c.re() != null) {
			JsonObject re = c.re();
			String who = Wire.str(re, "from", "").equals(ts().myUuid()) ? "You" : TeamStore.shown(Wire.str(re, "from", ""), Wire.str(re, "name", "?")), id = Wire.str(re, "id", "");
			boolean h2 = hot && my < yy + 10 && my >= yy - 1;
			ctx.fill(mxx + 4, yy + 4, mxx + 5, yy + 10, DIM);
			ctx.fill(mxx + 4, yy + 4, mxx + 11, yy + 5, DIM);
			ctx.drawText(tr, who, mxx + IN, yy, Theme.mix(DeflinkScreen.nameColor(Wire.str(re, "from", "")), 0xFF808490, 0.45f), false);
			text(ctx, quoted(re, l), mxx + IN + tr.getWidth(who) + 5, yy, tw - tr.getWidth(who) - 5, h2 ? TXT : DIM);
			if (!id.isEmpty()) clip(mxx, yy - 1, cw - GUTTER, 11, () -> jump = id);
			yy += 11;
		}
		if (!joined) {
			head(ctx, c.from, mxx, yy, 10);
			ctx.drawText(tr, name(c), mxx + IN, yy, DeflinkScreen.nameColor(c.from), true);
			int tx = mxx + IN + tr.getWidth(name(c)) + 5;
			ctx.drawText(tr, k.hm, tx, yy, DIM, false);
			if (c.pinned()) ctx.drawText(tr, "pinned", tx + tr.getWidth(k.hm) + 5, yy, Theme.acc(200), false);
			yy += 11;
		}
		body(ctx, c, k, mxx + IN, yy, tw);
		if (c.reacts() != null) reacts(ctx, c, mxx + IN, y1 - 14, tw);
		if (seen != null) {
			int m = Math.min(4, seen.size()), fx = cx + cw - 8 - m * 9, fy = y1 - 10;
			for (int q = 0; q < m; q++) head(ctx, seen.get(q), fx + q * 9, fy, 8);
			if (over(fx - 1, fy - 1, m * 9 + 2, 10)) { List<String> names = new ArrayList<>(); for (String u : seen) names.add(ts().nameOf(u)); tip = "Seen by " + String.join(", ", names); }
		}
		return first;
	}

	/** A quote says what the message says now, if it's here. */
	private String quoted(JsonObject re, List<ChatMsg> l) {
		String id = Wire.str(re, "id", "");
		for (int i = l.size() - 1; i >= Math.max(0, l.size() - 300); i--) if (l.get(i).id.equals(id)) return TeamStore.preview(l.get(i).kind, l.get(i).text);
		return TeamStore.preview(Wire.str(re, "kind", "text"), Wire.str(re, "text", ""));
	}

	/** Clickable only where the messages are visible. */
	private void clip(int ax, int ay, int aw, int ah, Runnable r) {
		int a = Math.max(ay, top + 1), b = Math.min(ay + ah, bottom - 1);
		if (b > a) s.area(ax, a, aw, b - a, r);
	}

	/** Button inside the message list. */
	private void small(DrawContext ctx, int ax, int ay, int aw, int ah, String t, int color, Runnable r) {
		boolean hv = over(ax, ay, aw, ah) && my >= top && my < bottom;
		int col = Theme.button(ctx, ax, ay, aw, ah, hv ? 1 : 0, false, color, true);
		ctx.drawText(tr, t, ax + (aw - tr.getWidth(t)) / 2, ay + (ah - 8) / 2, col, true);
		clip(ax, ay, aw, ah, r);
	}

	/** React, answer, more: over the right end of the message under the mouse. */
	private void tools(DrawContext ctx, ChatMsg c, int ty) {
		int tx = cx + cw - 52;
		small(ctx, tx, ty, 15, 14, "", 0, () -> { popMsg = c; stickerMode = 2; pop = Pop.STICKERS; popScroll = 0; });
		pic(ctx, "r2", tx + 3, ty + 2, 9);
		small(ctx, tx + 16, ty, 15, 14, "", 0, () -> reply(c));
		item(ctx, item("minecraft:feather"), tx + 18, ty + 1, 11);
		small(ctx, tx + 32, ty, 15, 14, "⋯", 0, () -> messageMenu(c, tx, ty + 14));
	}

	/** A reaction or emoji picture. */
	private static boolean pic(DrawContext ctx, String key, int px, int py, int size) {
		if (key.startsWith("r")) { Reactions.icon(ctx, key.charAt(1) - '0', px + size / 2f, py + size / 2f, size, 255); return true; }
		Identifier t = Stickers.tex(key.substring(1));
		if (t == null) { ctx.fill(px + 1, py + 1, px + size - 1, py + size - 1, 0x20FFFFFF); return false; }
		ctx.drawTexture(RenderPipelines.GUI_TEXTURED, t, px, py, 0f, 0f, size, size, Stickers.SIZE, Stickers.SIZE, Stickers.SIZE, Stickers.SIZE);
		return true;
	}

	private void reacts(DrawContext ctx, ChatMsg c, int px, int py, int max) {
		int rx = px;
		for (var e : c.reacts().entrySet()) {
			if (!e.getKey().matches("r[0-7]|s[0-9a-f]{16}") || !e.getValue().isJsonArray()) continue;
			var who = e.getValue().getAsJsonArray();
			String n = String.valueOf(who.size());
			int rw = 18 + tr.getWidth(n);
			if (rx + rw > px + max + GUTTER - 40) break;
			boolean mine = false, hv = over(rx, py, rw, 13);
			for (JsonElement u : who) mine |= u.getAsString().equals(ts().myUuid());
			Theme.round(ctx, rx, py, rx + rw, py + 13, 3, mine ? Theme.acc(hv ? 130 : 95) : hv ? 0x40FFFFFF : 0x24FFFFFF, mine ? Theme.acc(hv ? 130 : 95) : hv ? 0x40FFFFFF : 0x24FFFFFF);
			pic(ctx, e.getKey(), rx + 3, py + 2, 9);
			ctx.drawText(tr, n, rx + 14, py + 3, mine ? 0xFFFFFFFF : MUT, false);
			if (hv) { List<String> names = new ArrayList<>(); for (JsonElement u : who) names.add(u.getAsString().equals(ts().myUuid()) ? "You" : ts().nameOf(u.getAsString())); tip = String.join(", ", names); }
			String key = e.getKey();
			clip(rx, py, rw, 13, () -> ts().chatOp("react", c.id, "e", key));
			rx += rw + 3;
		}
	}

	private void body(DrawContext ctx, ChatMsg c, Look k, int bx, int by, int tw) {
		if (c.deleted()) { ctx.drawText(tr, "Message deleted", bx, by, 0xFF7C808A, false); return; }
		switch (c.kind) {
			case "image" -> {
				String id = Wire.str(c.raw, "img", "");
				Images.Loaded im = Images.get(id);
				if (im == null) { ctx.drawText(tr, "[picture not received]", bx, by, DIM, false); return; }
				int pw = picW(im), ph = picH(im);
				ctx.fill(bx - 1, by - 1, bx + pw + 1, by + ph + 1, 0xFF000000);
				ctx.drawTexture(RenderPipelines.GUI_TEXTURED, im.id(), bx, by, 0f, 0f, pw, ph, im.w(), im.h(), im.w(), im.h());
				clip(bx, by, pw, ph, () -> { Path f = Images.file(id); if (f != null) Util.getOperatingSystem().open(f); });
			}
			case "sticker" -> {
				String id = Wire.str(c.raw, "st", "");
				pic(ctx, "s" + id, bx, by, 64);
				if (over(bx, by, 64, 64) && !c.text.isEmpty()) tip = ":" + c.text + ":";
			}
			case "voice" -> voice(ctx, c, bx, by);
			case "board" -> {
				Boards.Board b = Boards.peek(Wire.str(c.raw, "board", ""));
				if (b.gone) { ctx.drawText(tr, "[this drawing is gone]", bx, by, DIM, false); return; }
				boolean hv = over(bx, by, 160, 112);
				ctx.fill(bx - 1, by - 1, bx + 161, by + 113, hv ? Theme.acc(200) : 0xFF000000);
				ctx.drawTexture(RenderPipelines.GUI_TEXTURED, b.picture(null), bx, by, 0f, 0f, 160, 100, Boards.W, Boards.H, Boards.W, Boards.H);
				ctx.fill(bx, by + 100, bx + 160, by + 112, 0xFF2A2C34);
				text(ctx, c.text, bx + 3, by + 102, 100, TXT);
				right(ctx, b.loaded ? "Draw" : "Loading...", bx + 157, by + 102, b.loaded ? Theme.ACC : DIM);
				clip(bx, by, 160, 112, () -> mc.setScreen(new BoardScreen(s, b.id)));
			}
			case "poll" -> {
				Docs.Doc d = Polls.of(c);
				if (d == null) runs(ctx, c, k, bx, by); else poll(ctx, d, bx, by, Math.min(290, tw), top, bottom);
			}
			case "request" -> {
				ctx.fill(bx, by, bx + tw, by + 24, Theme.acc(0x30));
				ctx.fill(bx, by, bx + 2, by + 24, Theme.ACC);
				ItemStack st = item(Wire.str(c.raw, "item", ""));
				ctx.drawItem(st, bx + 5, by + 4);
				TeamStore.Request r = null;
				for (TeamStore.Request q : ts().requests) if (q.id.equals(c.id)) r = q;
				boolean ask = r != null && !c.from.equals(ts().myUuid()) && !r.dismissed;
				text(ctx, name(c) + " needs " + Wire.num(c.raw, "count", 1) + " " + st.getName().getString(), bx + 25, by + 3, tw - (ask ? 75 : 30), TXT);
				if (r != null && !r.onWay.isEmpty()) text(ctx, String.join(", ", r.onWay) + " on the way", bx + 25, by + 13, tw - 75, Theme.GOOD);
				TeamStore.Request q = r;
				if (ask) small(ctx, bx + tw - 46, by + 4, 42, 16, "I have", 0, () -> Events.onMyWay(q));
			}
			case "luck" -> {
				String w = Wire.str(c.raw, "what", "");
				item(ctx, item(w.equals("coin") ? "minecraft:gold_nugget" : w.equals("dice") ? "minecraft:bone_block" : "minecraft:player_head"), bx, by - 1, 10);
				text(ctx, c.text, bx + 14, by, tw - 14, Theme.ACC);
			}
			case "wheel" -> { ctx.drawText(tr, "»", bx, by, Theme.ACC, false); text(ctx, c.text, bx + 9, by, tw - 9, Theme.ACC); }
			case "invite" -> {
				String srv = Wire.str(c.raw, "srv", ""), nm = c.name, t = "Join " + srv;
				if (c.from.equals(ts().myUuid())) text(ctx, "You invited everyone to " + srv, bx, by + 2, tw, MUT);
				else small(ctx, bx, by, Math.min(tw, tr.getWidth(t) + 14), 14, t, Theme.ACC, () -> Join.server(s, srv, nm));
			}
			case "chunk" -> {
				int pw = 140, ph = 80;
				Identifier t = chunkThumb(c);
				ctx.fill(bx - 1, by - 1, bx + pw + 1, by + ph + 1, 0xFF000000);
				if (t != null) ctx.drawTexture(RenderPipelines.GUI_TEXTURED, t, bx, by, 0f, 0f, pw, ph, pw, ph);
				else ctx.drawText(tr, "[3D view can't be read]", bx + 4, by + 30, DIM, false);
				ctx.fill(bx, by + ph - 11, bx + pw, by + ph, 0xA0000000);
				text(ctx, "3D · " + Wire.str(c.raw, "at", "") + " · click", bx + 3, by + ph - 10, pw - 6, TXT);
				String nm = c.name;
				clip(bx, by, pw, ph, () -> { var g = dev.luca.deflink.chunk.ChunkShare.decode(c.raw); if (g != null) mc.setScreen(new dev.luca.deflink.chunk.ChunkViewScreen(s, g, nm + "'s chunk")); });
			}
			default -> {
				int b = runs(ctx, c, k, bx, by);
				String link = link(k);
				if (link != null) linkCard(ctx, link, bx, b + 1, Math.min(230, tw));
			}
		}
	}

	private int runs(DrawContext ctx, ChatMsg c, Look k, int bx, int by) {
		int lh = k.big ? 27 : 10, end = 0;
		for (List<Run> line : k.lines) {
			for (Run r : line) {
				if (r.pic != null) { pic(ctx, r.pic, bx + r.x, by - (k.big ? 0 : 1), k.big ? 25 : 10); end = r.x + lh; }
				else { ctx.drawText(tr, r.text, bx + r.x, by, TXT, false); end = r.x + tr.getWidth(r.text); }
			}
			by += lh;
		}
		if (c.edited()) ctx.drawText(tr, "edited", Math.min(bx + end + 4, cx + cw - GUTTER + 2), by - 10, 0xFF7C808A, false);
		return by;
	}

	static String time(float s) { return (int) s / 60 + ":" + (int) s % 60 / 10 + (int) s % 10; }

	private void voice(DrawContext ctx, ChatMsg c, int bx, int by) {
		String id = Wire.str(c.raw, "blob", ""), wave = Wire.str(c.raw, "w", "");
		float len = (float) Wire.dbl(c.raw, "s", 1);
		boolean on = VoiceNotes.playing().equals(id), fresh = !c.from.equals(ts().myUuid()) && !Config.get().heardVoice.contains(id);
		float at = on ? Math.min(1, VoiceNotes.playedSeconds() / Math.max(0.1f, len)) : 0;
		int n = Math.max(1, wave.length()), ww = 26 + Recorder.BARS * 2 + 30;
		Theme.round(ctx, bx, by, bx + ww, by + 19, 4, 0x38000000, 0x38000000);
		small(ctx, bx + 2, by + 2, 18, 15, on ? "■" : "▶", fresh && !on ? Theme.ACC : 0, () -> {
			if (on) { VoiceNotes.stopPlaying(); return; }
			VoiceNotes.play(id, () -> { if (fresh) { Config.get().heardVoice.add(id); Config.save(); } });
		});
		for (int i = 0; i < Recorder.BARS; i++) {
			int v = wave.isEmpty() ? 0 : wave.charAt(Math.min(n - 1, i * n / Recorder.BARS)) - '0', hh = Math.max(1, v * 7 / 9);
			ctx.fill(bx + 24 + i * 2, by + 9 - hh, bx + 25 + i * 2, by + 10 + hh, on ? (i / (float) Recorder.BARS < at ? Theme.ACC : 0xFF6C707C) : fresh ? Theme.ACC : 0xFF9A9EAA);
		}
		right(ctx, time(on ? len * at : len), bx + ww - 5, by + 6, fresh ? TXT : MUT);
	}

	// ------------------------------------------------------------------ polls

	private static int pollHeight(Docs.Doc d) { return 32 + Polls.options(d).size() * 18 + 3; }

	/** A poll or event with everybody's votes; click to vote. Works in the chat and in the list of plans. */
	private void poll(DrawContext ctx, Docs.Doc d, int px, int py, int pw, int y0, int y1) {
		List<String> o = Polls.options(d);
		var v = Polls.votes(d);
		long at = Polls.at(d);
		int total = 0, mine = Polls.myVote(d);
		for (var a : v) total += a.size();
		boolean past = at > 0 && at < System.currentTimeMillis() - 3_600_000;
		Theme.card(ctx, px, py, px + pw, py + pollHeight(d), 0);
		String r = at > 0 ? Polls.until(at) : total + " vote" + (total == 1 ? "" : "s");
		text(ctx, Wire.str(d.d(), "q", ""), px + 7, py + 7, pw - 22 - tr.getWidth(r), past ? MUT : TXT);
		right(ctx, r, px + pw - 7, py + 7, at > 0 && !past ? Theme.ACC : MUT);
		text(ctx, at > 0 ? Polls.when(at) + "  ·  by " + d.name() : "Poll by " + d.name(), px + 7, py + 18, pw - 14, DIM);
		for (int i = 0; i < o.size(); i++) {
			int oy = py + 31 + i * 18, oi = i, n = v.get(i).size();
			boolean sel = mine == i, hot = over(px + 7, oy, pw - 14, 16) && my >= y0 && my < y1;
			float share = total == 0 ? 0 : n / (float) total;
			ctx.fill(px + 7, oy, px + pw - 7, oy + 16, 0xFF08080A);
			ctx.fill(px + 8, oy + 1, px + pw - 8, oy + 15, hot ? Theme.BTN : Theme.BTN2);
			ctx.fill(px + 8, oy + 1, px + 8 + Math.round((pw - 16) * share), oy + 15, sel ? Theme.acc(110) : 0x30FFFFFF);
			if (sel) ctx.fill(px + 8, oy + 1, px + 10, oy + 15, Theme.ACC);
			String c = String.valueOf(n);
			int hx = px + pw - 13 - tr.getWidth(c);
			right(ctx, c, px + pw - 12, oy + 4, MUT);
			for (int k = 0; k < Math.min(5, n); k++) { hx -= 10; head(ctx, v.get(i).get(k), hx, oy + 4, 8); }
			text(ctx, o.get(i), px + 14, oy + 4, hx - px - 18, sel ? 0xFFFFFFFF : TXT);
			if (hot && n > 0) { List<String> names = new ArrayList<>(); for (String u : v.get(i)) names.add(ts().nameOf(u)); tip = String.join(", ", names); }
			int a = Math.max(oy, y0), b = Math.min(oy + 16, y1);
			if (b > a) s.area(px + 7, a, pw - 14, b - a, () -> Docs.vote(d.id(), sel ? -1 : oi));
		}
	}

	// ------------------------------------------------------------------ things that open over the chat

	private void menu(int px, int py, ChatMsg about, List<Item> l) {
		pop = Pop.ITEMS;
		popScroll = 0;
		popMsg = about;
		items = l;
		int w0 = about != null ? 8 * 17 + 18 : 60;
		for (Item i : l) w0 = Math.max(w0, tr.getWidth(i.label) + 34);
		bw = w0;
		bh = l.size() * 17 + 6 + (about != null ? 22 : 0);
		bx = Math.max(x, Math.min(px, x + w - bw));
		by = Math.max(y, Math.min(py, y + h - 21 - bh));
	}

	private void messageMenu(ChatMsg c, int px, int py) {
		if (c.deleted()) return;
		boolean mine = c.from.equals(ts().myUuid());
		List<Item> l = new ArrayList<>();
		l.add(new Item("minecraft:feather", "Answer", 0, () -> reply(c)));
		if (c.kind.equals("text")) l.add(new Item("minecraft:paper", "Copy text", 0, () -> { mc.keyboard.setClipboard(c.text); ts().notice("Copied"); }));
		if (c.kind.equals("text") && mine) l.add(new Item("minecraft:writable_book", "Edit", 0, () -> startEdit(c)));
		Path f = c.kind.equals("image") ? Images.file(Wire.str(c.raw, "img", "")) : null;
		if (f != null) l.add(new Item("minecraft:slime_ball", "Make a sticker of it", 0, () -> mc.setScreen(new StickerScreen(s, f))));
		if (f != null) {
			boolean up = Config.get().pinImg.equals(Wire.str(c.raw, "img", ""));
			l.add(new Item("minecraft:item_frame", up ? "Take it off my screen" : "Keep it on my screen", 0, () -> { Config.get().pinImg = up ? "" : Wire.str(c.raw, "img", ""); Config.save(); if (!up) mc.setScreen(new PinScreen(s)); }));
		}
		l.add(new Item("minecraft:lectern", c.pinned() ? "Unpin" : "Pin", 0, () -> ts().chatOp("pin", c.id, null, null)));
		if (mine || ts().isAdmin() && ch.equals("team")) l.add(new Item("minecraft:lava_bucket", "Delete", Theme.BAD, () -> {
			if (c.kind.equals("text") || c.kind.equals("sticker")) ts().chatOp("del", c.id, null, null);
			else s.confirm("Delete this message?", TeamStore.preview(c.kind, c.text), () -> ts().chatOp("del", c.id, null, null));
		}));
		menu(px, py, c, l);
	}

	private int popView() { return pop == Pop.STICKERS ? bh - 27 : pop == Pop.PLANS ? bh - 26 : bh - 6; }

	/** Drawn above everything, also the text fields. */
	@Override
	void late(DrawContext ctx) {
		if (pop != Pop.NONE) {
			if (pop == Pop.PINS && ts().pinsIn(ch).isEmpty()) { pop = Pop.NONE; return; }
			switch (pop) {
				case STICKERS -> { bw = Math.min(8 * 27 + 13, cw); bh = Math.min(170, h - 45); bx = cx + cw - bw; by = y + h - 21 - bh; }
				case PINS -> { bw = Math.min(280, cw); bh = Math.min(h - 45, ts().pinsIn(ch).size() * 25 + 6); bx = cx + cw - bw; by = y + 19; }
				case PLANS -> { bw = Math.min(320, cw); bh = h - 45; bx = cx + cw - bw; by = y + 19; }
				default -> {}
			}
			ctx.createNewRootLayer();
			// a click beside it closes it
			s.area(x, y, w, h, () -> pop = Pop.NONE);
			s.area(bx, by, bw, bh, () -> {});
			Theme.shadow(ctx, bx, by, bx + bw, by + bh);
			Theme.round(ctx, bx, by, bx + bw, by + bh, 3, 0xFF000000, 0xFF000000);
			Theme.round(ctx, bx + 1, by + 1, bx + bw - 1, by + bh - 1, 3, 0xFF000000 | Theme.mix(0xFF1B1D24, Theme.BTN2, 0.35f), 0xFF000000 | Theme.mix(0xFF1B1D24, Theme.BTN2, 0.25f));
			popScroll = Math.max(0, Math.min(popScroll, Math.max(0, popContent - popView())));
			switch (pop) { case ITEMS -> list(ctx); case STICKERS -> stickers(ctx); case PINS -> pins(ctx); case PLANS -> plans(ctx); default -> {} }
			if (popContent > popView() && pop != Pop.ITEMS) {
				int v = popView(), py = by + bh - 3 - v, knob = Math.max(12, v * v / popContent), ky = py + Math.round((v - knob) * popScroll / (popContent - v));
				ctx.fill(bx + bw - 4, ky, bx + bw - 2, ky + knob, Theme.acc(170));
			}
		}
		if (tip != null && s.hot(mx, my)) {
			ctx.createNewRootLayer();
			List<OrderedText> l = tr.wrapLines(Text.literal(tip), 180);
			int tw = 0;
			for (OrderedText o : l) tw = Math.max(tw, tr.getWidth(o));
			int tx = Math.max(x, Math.min(mx + 8, x + w - tw - 8)), ty = my - 8 - l.size() * 10 < y ? my + 12 : my - 6 - l.size() * 10;
			ctx.fill(tx, ty, tx + tw + 8, ty + l.size() * 10 + 5, 0xF0101116);
			ctx.fill(tx, ty, tx + 1, ty + l.size() * 10 + 5, Theme.ACC);
			for (int i = 0; i < l.size(); i++) ctx.drawText(tr, l.get(i), tx + 5, ty + 3 + i * 10, TXT, false);
		}
	}

	private void list(DrawContext ctx) {
		int yy = by + 3;
		if (popMsg != null) {
			ChatMsg c = popMsg;
			for (int i = 0; i < 8; i++) {
				String key = "r" + i;
				int px = bx + 4 + i * 17;
				boolean hv = over(px, yy, 17, 18);
				if (hv) { ctx.fill(px, yy, px + 17, yy + 18, 0x30FFFFFF); tip = Reactions.ALL[i][1]; }
				pic(ctx, key, px + 2, yy + 2, 13);
				s.area(px, yy, 17, 18, () -> { pop = Pop.NONE; ts().chatOp("react", c.id, "e", key); });
			}
			int px = bx + 4 + 8 * 17;
			if (over(px, yy, 12, 18)) { ctx.fill(px, yy, px + 12, yy + 18, 0x30FFFFFF); tip = "Your own"; }
			ctx.drawText(tr, "+", px + 4, yy + 5, MUT, false);
			s.area(px, yy, 12, 18, () -> { stickerMode = 2; popScroll = 0; pop = Pop.STICKERS; });
			ctx.fill(bx + 4, yy + 19, bx + bw - 4, yy + 20, 0x28FFFFFF);
			yy += 22;
		}
		for (Item i : items) {
			boolean hv = over(bx + 2, yy, bw - 4, 17);
			if (hv) ctx.fill(bx + 2, yy, bx + bw - 2, yy + 17, 0x24FFFFFF);
			item(ctx, item(i.icon), bx + 7, yy + 2, 13);
			ctx.drawText(tr, i.label, bx + 26, yy + 5, i.color != 0 ? i.color : hv ? 0xFFFFFFFF : TXT, false);
			s.area(bx + 2, yy, bw - 4, 17, () -> { pop = Pop.NONE; i.run.run(); });
			yy += 17;
		}
	}

	/** What's in the sticker window: {doc or key, box}. */
	private final List<Object[]> cells = new ArrayList<>();

	private void stickers(DrawContext ctx) {
		cells.clear();
		int hy = by + 4;
		if (stickerMode == 2) ctx.drawText(tr, "React with...", bx + 7, hy + 5, TXT, false);
		else {
			btn(ctx, bx + 5, hy, 62, 17, "Sticker", null, stickerMode == 0 ? Theme.ACC : 0, () -> { stickerMode = 0; popScroll = 0; });
			btn(ctx, bx + 69, hy, 62, 17, "In text", null, stickerMode == 1 ? Theme.ACC : 0, () -> { stickerMode = 1; popScroll = 0; });
		}
		btn(ctx, bx + bw - 55, hy, 50, 17, "+ New", null, 0, () -> { if (ts().hostKnows26()) mc.setScreen(new StickerScreen(s, null)); });
		List<Object> l = new ArrayList<>();
		if (stickerMode != 0) for (int i = 0; i < 8; i++) l.add("r" + i);
		List<Docs.Doc> own = Stickers.all();
		l.addAll(own);
		int v0 = by + 24, v1 = by + bh - 3, cols = Math.max(1, (bw - 9) / 27);
		if (own.isEmpty() && stickerMode == 0) {
			ctx.drawCenteredTextWithShadow(tr, "No stickers yet", bx + bw / 2, v0 + 40, TXT);
			ctx.drawCenteredTextWithShadow(tr, "Make one from any picture", bx + bw / 2, v0 + 52, MUT);
			popContent = 0;
			return;
		}
		ctx.enableScissor(bx + 1, v0, bx + bw - 1, v1);
		for (int i = 0; i < l.size(); i++) {
			int px = bx + 5 + i % cols * 27, py = v0 + i / cols * 27 - Math.round(popScroll);
			if (py > v1 || py + 27 < v0) continue;
			Object o = l.get(i);
			String key = o instanceof Docs.Doc d ? "s" + d.id() : (String) o, name = o instanceof Docs.Doc d ? Stickers.name(d) : Reactions.ALL[key.charAt(1) - '0'][0];
			boolean hv = over(px, py, 27, 27) && my >= v0 && my < v1;
			if (hv) { ctx.fill(px, py, px + 26, py + 26, 0x30FFFFFF); tip = ":" + name + ":" + (o instanceof Docs.Doc d && Docs.mayRemove("sticker", d) ? "  (right-click: delete)" : ""); }
			pic(ctx, key, px + 2, py + 2, 22);
			cells.add(new Object[]{o, new int[]{px, py, 26}});
			int a = Math.max(py, v0), b = Math.min(py + 26, v1);
			if (b > a) s.area(px, a, 26, b - a, () -> pick(key, name));
		}
		ctx.disableScissor();
		popContent = (l.size() + cols - 1) / cols * 27;
	}

	private void pick(String key, String name) {
		if (stickerMode == 1) {
			String t = ":" + name + ":";
			input.write(input.getText().isEmpty() || input.getText().endsWith(" ") ? t : " " + t);
			s.focusOn(input);
			return;
		}
		pop = Pop.NONE;
		if (stickerMode == 2) { if (popMsg != null) ts().chatOp("react", popMsg.id, "e", key); stickerMode = 0; return; }
		if (!ts().hostKnows26()) return;
		JsonObject e = new JsonObject();
		e.addProperty("st", key.substring(1));
		post("sticker", name, e);
	}

	private void pins(DrawContext ctx) {
		List<ChatMsg> l = ts().pinsIn(ch);
		int v0 = by + 3, v1 = by + bh - 3;
		ctx.enableScissor(bx + 1, v0, bx + bw - 1, v1);
		int yy = v0 - Math.round(popScroll);
		for (ChatMsg c : l) {
			boolean in = my >= v0 && my < v1;
			if (over(bx + 2, yy, bw - 4, 24) && in) ctx.fill(bx + 2, yy, bx + bw - 2, yy + 24, 0x20FFFFFF);
			head(ctx, c.from, bx + 6, yy + 3, 8);
			ctx.drawText(tr, name(c), bx + 17, yy + 3, DeflinkScreen.nameColor(c.from), false);
			ctx.drawText(tr, ago(Docs.mine(c.time)), bx + 22 + tr.getWidth(name(c)), yy + 3, DIM, false);
			text(ctx, TeamStore.preview(c.kind, c.text), bx + 6, yy + 13, bw - 32, TXT);
			int a = Math.max(yy, v0), b = Math.min(yy + 24, v1);
			if (b > a) {
				s.area(bx + 2, a, bw - 4, b - a, () -> { pop = Pop.NONE; jump = c.id; });
				btn(ctx, bx + bw - 21, yy + 5, 14, 14, "×", null, 0, () -> ts().chatOp("pin", c.id, null, null));
				if (over(bx + bw - 21, yy + 5, 14, 14)) tip = "Unpin";
			}
			yy += 25;
		}
		ctx.disableScissor();
		popContent = l.size() * 25;
	}

	private void plans(DrawContext ctx) {
		btn(ctx, bx + 5, by + 4, 70, 17, "+ Poll", null, 0, () -> mc.setScreen(new PollScreen(s, false)));
		btn(ctx, bx + 78, by + 4, 70, 17, "+ Event", null, 0, () -> mc.setScreen(new PollScreen(s, true)));
		List<Docs.Doc> l = Docs.of("poll");
		int v0 = by + 24, v1 = by + bh - 3;
		if (l.isEmpty()) {
			ctx.drawCenteredTextWithShadow(tr, "Nothing planned", bx + bw / 2, (v0 + v1) / 2 - 10, TXT);
			ctx.drawCenteredTextWithShadow(tr, "Ask the team something, or plan an event", bx + bw / 2, (v0 + v1) / 2 + 3, MUT);
			popContent = 0;
			return;
		}
		long now = System.currentTimeMillis();
		// coming events first (soonest on top), then the newest polls
		l.sort((a, b) -> {
			long ta = Polls.at(a), tb = Polls.at(b);
			boolean ca = ta > now - 1_800_000, cb = tb > now - 1_800_000;
			return ca != cb ? (ca ? -1 : 1) : ca ? Long.compare(ta, tb) : Long.compare(b.time(), a.time());
		});
		ctx.enableScissor(bx + 1, v0, bx + bw - 1, v1);
		int yy = v0 - Math.round(popScroll);
		for (Docs.Doc d : l) {
			int ph = pollHeight(d);
			if (yy < v1 && yy + ph > v0) {
				String msg = cardOf(d);
				int a = Math.max(yy, v0), b = Math.min(yy + 28, v1);
				if (msg != null && b > a) s.area(bx + 5, a, bw - 12, b - a, () -> { pop = Pop.NONE; jump = msg; });
				poll(ctx, d, bx + 5, yy, bw - 12 - (Docs.mayRemove("poll", d) ? 17 : 0), v0, v1);
				if (Docs.mayRemove("poll", d) && yy + 2 >= v0 && yy + 16 <= v1) btn(ctx, bx + bw - 21, yy + 2, 14, 14, "×", null, 0, () -> s.confirm("Delete this?", Wire.str(d.d(), "q", ""), () -> Docs.remove("poll", d.id())));
			}
			yy += ph + 5;
		}
		ctx.disableScissor();
		popContent = yy + Math.round(popScroll) - v0;
	}

	/** The message a poll is in, if it's loaded. */
	private String cardOf(Docs.Doc d) {
		List<ChatMsg> l = msgs();
		for (int i = l.size() - 1; i >= 0; i--) if (Wire.str(l.get(i).raw, "poll", "").equals(d.id())) return l.get(i).id;
		return null;
	}

	/** For the tests: where the open menu is. */
	int[] box() { return pop == Pop.NONE ? null : new int[]{bx, by, bw, bh}; }

	/** For the picture test. */
	void preview(String what) {
		switch (what) {
			case "menu" -> { List<ChatMsg> l = msgs(); messageMenu(l.get(l.size() - 1), cx + cw / 2, y + 40); }
			case "plus" -> plus();
			case "stickers" -> { stickerMode = 0; pop = Pop.STICKERS; }
			case "react" -> { popMsg = msgs().get(0); stickerMode = 2; pop = Pop.STICKERS; }
			case "pins" -> pop = Pop.PINS;
			case "plans" -> pop = Pop.PLANS;
			case "answer" -> { pop = Pop.NONE; reply(msgs().get(0)); }
			case "up" -> { pop = Pop.NONE; offTo = off = 220; }
			default -> { pop = Pop.NONE; replyTo = null; offTo = off = 0; }
		}
	}

	// ------------------------------------------------------------------ cards

	private static final Map<String, Identifier> CHUNK_THUMBS = new HashMap<>();

	/** A small picture of a shared chunk, made once per message. */
	private Identifier chunkThumb(ChatMsg c) {
		Identifier id = CHUNK_THUMBS.get(c.id);
		if (id != null || CHUNK_THUMBS.containsKey(c.id)) return id;
		var grid = dev.luca.deflink.chunk.ChunkShare.decode(c.raw);
		if (grid == null) { CHUNK_THUMBS.put(c.id, null); return null; }
		int w = 280, h = 160;
		int[] px = new dev.luca.deflink.chunk.ChunkView(grid).render(w, h, 35, -32, 1f, 0xFF1A1C22);
		var img = new net.minecraft.client.texture.NativeImage(w, h, false);
		for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) img.setColorArgb(x, y, px[y * w + x]);
		id = Identifier.of(DeflinkClient.MOD_ID, "chunkthumb/" + Integer.toHexString(c.id.hashCode()));
		mc.getTextureManager().registerTexture(id, new net.minecraft.client.texture.NativeImageBackedTexture(() -> "deflink chunk thumb", img));
		CHUNK_THUMBS.put(c.id, id);
		return id;
	}

	/** A YouTube / Spotify card: picture, title, channel. */
	private void linkCard(DrawContext ctx, String url, int px, int py, int pw) {
		var info = LinkPreview.get(url);
		int ph = 44;
		boolean hv = over(px, py, pw, ph) && my >= top && my < bottom;
		ctx.fill(px, py, px + pw, py + ph, hv ? 0xFF2C2C34 : 0xFF232329);
		boolean yt = info == null ? url.contains("you") : info.youtube();
		int brand = yt ? 0xFFFF3030 : 0xFF1ED760, tx = px + 6;
		ctx.fill(px, py, px + 2, py + ph, brand);
		if (info == null) { ctx.drawText(tr, "Loading" + ".".repeat((int) (System.currentTimeMillis() / 300 % 4)), px + 8, py + 18, DIM, false); return; }
		if (info.thumb() != null) {
			int th = 36, tw = yt ? 64 : 36;
			// crop to fit the box without stretching
			float srcAspect = info.w() / (float) info.h(), boxAspect = tw / (float) th;
			int sw = info.w(), sh = info.h(), sx = 0, sy = 0;
			if (srcAspect > boxAspect) { sw = Math.round(info.h() * boxAspect); sx = (info.w() - sw) / 2; }
			else { sh = Math.round(info.w() / boxAspect); sy = (info.h() - sh) / 2; }
			ctx.drawTexture(RenderPipelines.GUI_TEXTURED, info.thumb(), px + 6, py + 4, sx, sy, tw, th, sw, sh, info.w(), info.h());
			if (yt) {
				int mxx = px + 6 + tw / 2, myy = py + 4 + th / 2;
				ctx.fill(mxx - 8, myy - 6, mxx + 8, myy + 6, 0xE0FF2020);
				ctx.drawText(tr, "▶", mxx - 3, myy - 4, 0xFFFFFFFF, false);
			}
			tx = px + 12 + tw;
		}
		int tw = px + pw - tx - 4;
		List<OrderedText> tl = tr.wrapLines(Text.literal(info.title()), tw);
		for (int i = 0; i < Math.min(2, tl.size()); i++) ctx.drawText(tr, tl.get(i), tx, py + 4 + i * 10, TXT, false);
		text(ctx, (yt ? "YouTube · " : "Spotify · ") + info.author(), tx, py + 25, tw, brand);
		if (hv) ctx.drawText(tr, "Click to open", tx, py + 35, DIM, false);
		clip(px, py, pw, ph, () -> Util.getOperatingSystem().open(url));
	}
}
