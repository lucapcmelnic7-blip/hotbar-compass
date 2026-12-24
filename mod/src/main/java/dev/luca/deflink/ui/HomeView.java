package dev.luca.deflink.ui;

import com.google.gson.JsonObject;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.hud.Project;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.net.Wire;
import dev.luca.deflink.team.Awards;
import dev.luca.deflink.team.Docs;
import dev.luca.deflink.team.MateState;
import dev.luca.deflink.team.Photos;
import dev.luca.deflink.team.Polls;
import dev.luca.deflink.team.Projects;
import dev.luca.deflink.team.StateSender;
import dev.luca.deflink.team.TeamStore;
import dev.luca.deflink.team.Updates;
import dev.luca.deflink.team.Voice;
import dev.luca.deflink.team.VoiceNotes;
import dev.luca.deflink.team.games.Games;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

/** The first page: everything that's going on in the team right now, and the buttons you need most. */
final class HomeView extends View {
	private interface Body { void draw(DrawContext ctx, int x, int y, int w); }
	private record Card(String title, String icon, DeflinkScreen.Tab go, int height, Body body) {}

	private long openedAt;

	@Override void opened() { openedAt = System.currentTimeMillis(); scroll = scrollTo = 0; Docs.refreshWeek(); }

	@Override
	void draw(DrawContext ctx) {
		int top = y - Math.round(scroll), used = hero(ctx, top);
		List<Card> cards = cards();
		int cols = w >= 640 ? 3 : w >= 380 ? 2 : 1, gap = 6, cw = (w - gap * (cols - 1)) / cols;
		int[] cy = new int[cols];
		java.util.Arrays.fill(cy, top + used + gap);
		ctx.enableScissor(x - 2, y, x + w + 2, y + h);
		int i = 0;
		for (Card c : cards) {
			int k = 0;
			for (int j = 1; j < cols; j++) if (cy[j] < cy[k] - 4) k = j;
			int cx = x + k * (cw + gap), yy = cy[k];
			int off = 0;
			if (yy + c.height > y - 20 && yy < y + h) {
				boolean hot = c.go != null && over(cx, yy, cw, 16);
				Theme.card(ctx, cx, yy + off, cx + cw, yy + off + c.height, hover("card" + c.title, hot) * 0.6f);
				item(ctx, item(c.icon), cx + 6, yy + off + 4, 12);
				ctx.drawText(tr, c.title, cx + 22, yy + off + 6, Theme.ACC, false);
				if (c.go != null) { right(ctx, "›", cx + cw - 7, yy + off + 6, hot ? TXT : DIM); area(cx, yy, cw, 16, () -> s.go(c.go)); }
				ctx.fill(cx + 6, yy + off + 18, cx + cw - 6, yy + off + 19, 0x18FFFFFF);
				c.body.draw(ctx, cx + 7, yy + off + 23, cw - 14);
			}
			cy[k] = yy + c.height + gap;
			i++;
		}
		ctx.disableScissor();
		int bottom = top + used;
		for (int v : cy) bottom = Math.max(bottom, v);
		content = bottom - top;
	}

	/** Team banner with the big buttons. */
	private int hero(DrawContext ctx, int top) {
		TeamStore ts = ts();
		int hh = 64;
		ctx.enableScissor(x - 2, y, x + w + 2, y + h);
		Theme.banner(ctx, x, top, x + w, top + hh);
		boolean team = !ts.teamName.isEmpty();
		var m = ctx.getMatrices();
		m.pushMatrix();
		m.translate(x + 8, top + 8);
		m.scale(1.8f, 1.8f);
		ctx.drawItem(ts.teamIconStack(), 0, 0);
		m.popMatrix();
		String name = team ? ts.teamName : "Connecting...";
		big(ctx, tr.trimToWidth(name, (w - 60) * 2 / 3), x + 44, top + 9, 1.5f, team ? 0xFF000000 | ts.teamColor : MUT);
		int on = 0;
		for (TeamStore.Member mm : ts.members.values()) if (mm.online) on++;
		String sub = TeamClient.get().isOnline() || DeflinkScreen.previewTeam ? on + " of " + ts.members.size() + " online" + (Voice.callers.isEmpty() ? "" : "  ·  " + Voice.callers.size() + " in the call") : TeamClient.get().detail();
		String my = dev.luca.deflink.team.Status.shown();
		if (team && ts.streak > 1) sub += "  ·  " + ts.streak + " days in a row together";
		if (team && !my.isEmpty()) sub += "  ·  you: " + my;
		text(ctx, sub, x + 44, top + 25, w - 52, MUT);
		// quick buttons
		Object[][] b = {
				{Voice.inCall ? "Leave call" : "Join call", "minecraft:goat_horn", (Runnable) () -> { if (Voice.inCall) Voice.leaveCall(); else Voice.joinCall(); }},
				{"Invite here", "minecraft:ender_pearl", (Runnable) ts::inviteToServer},
				{"Status", dev.luca.deflink.team.Status.icon(my), (Runnable) () -> mc.setScreen(new StatusScreen(s))},
				{"Photo", "minecraft:spyglass", (Runnable) dev.luca.deflink.team.GroupPhoto::start},
				{"Copy code", "minecraft:name_tag", (Runnable) () -> { mc.keyboard.setClipboard(dev.luca.deflink.team.TeamActions.currentCode()); ts.notice("Code copied. They paste it in Deflink › Join."); }}};
		int n = b.length, bw = (w - 16 - 3 * (n - 1)) / n, bx = x + 8, by = top + hh - 22;
		for (Object[] o : b) { btn(ctx, bx, by, bw, 17, (String) o[0], bw < 70 ? null : (String) o[1], 0, (Runnable) o[2]); bx += bw + 3; }
		ctx.disableScissor();
		return hh;
	}

	private static final String[] TIPS = {
			"Hold %e for the emote wheel. Scroll for the second page, tap it quickly to repeat your last emote.",
			"Tap %g to ping what you look at. Double tap means danger, hold it for all pings.",
			"Give yourself a pet in Wardrobe › Pet. Crouch and look at it to stroke it.",
			"Point at any item in the Wardrobe to try it on before you wear it.",
			"Drop a PNG or GIF on the Wardrobe to make it your cape.",
			"Hold %x to send a voice note, tap it to listen to the next one.",
			"Click the animals behind this window.",
			"Paste a list of materials into a project and the team sees what's still missing.",
			"Ctrl+F finds any setting, page, emote or cosmetic.",
			"Type @ and a name in the chat and that teammate hears a ping.",
			"Your schematics from Litematica show up for the whole team on the same server.",
			"Every theme has its own animals. Change it in Settings › Look & speed.",
			"Hold %p for a group photo: everyone near you gets the countdown and strikes a pose.",
			"Someone near you is dancing? Tap %e and you dance along, in step.",
			"Hold %h to pop a reaction over your head.",
			"After a fight, look under PvP: health over time, a replay from above and what decided it.",
			"Under PvP › Training a bot fights you with sword, axe, mace, crystals or carts, as strong as you like.",
			"Any fight can be watched again in 3D, even through your enemy's eyes. Export it and send it to anyone.",
			"Add a song under PvP › Effects and it plays only while you fight.",
			"Press %k to search every chest you opened. The right ones light up.",
			"Tap %u on two blocks to measure. Your team sees it. Sneak and tap for a line or a circle.",
			"Set a status on this page. Your team sees it over your head.",
			"Watching a teammate's screen? Ask for control and they decide with one click.",
	};
	private static int tip = (int) (System.currentTimeMillis() / 3_600_000 % TIPS.length);

	private static String tipText() {
		return TIPS[tip % TIPS.length].replace("%e", key(DeflinkClient.emoteKey)).replace("%g", key(DeflinkClient.pingKey)).replace("%x", key(DeflinkClient.noteKey)).replace("%p", key(DeflinkClient.photoKey)).replace("%h", key(DeflinkClient.reactKey)).replace("%k", key(DeflinkClient.chestKey)).replace("%u", key(DeflinkClient.rulerKey));
	}

	private static String key(net.minecraft.client.option.KeyBinding k) { return k.isUnbound() ? "(a key you choose)" : k.getBoundKeyLocalizedText().getString(); }

	private List<Card> cards() {
		TeamStore ts = ts();
		List<Card> l = new ArrayList<>();
		// an update from the host comes first
		if (!Updates.available().isEmpty() || !Updates.state.isEmpty())
			l.add(new Card("Update", "minecraft:nether_star", null, 58, (ctx, cx, cy, cw) -> {
				para(ctx, Updates.state.isEmpty() ? "The host has Deflink " + Updates.available() + " (yours is " + dev.luca.deflink.net.Version.value + ")." : Updates.state, cx, cy, cw - 70, TXT, 3);
				if (!Updates.isReady()) btn(ctx, cx + cw - 64, cy + 4, 64, 18, Updates.busy() ? "..." : "Get it", null, Theme.ACC, Updates.busy() ? null : Updates::get);
			}));
		// who's there
		List<TeamStore.Member> mates = new ArrayList<>();
		for (TeamStore.Member mm : ts.members.values()) if (!mm.uuid.equals(ts.myUuid())) mates.add(mm);
		mates.sort((a, b2) -> a.online != b2.online ? (a.online ? -1 : 1) : a.name.compareToIgnoreCase(b2.name));
		int shown = Math.min(6, mates.size());
		l.add(new Card("Team", "minecraft:shield", DeflinkScreen.Tab.TEAM, 26 + Math.max(1, shown) * 26 + (mates.size() > shown ? 10 : 0), (ctx, cx, cy, cw) -> {
			if (mates.isEmpty()) { text(ctx, "Just you so far. Send your team code to a friend!", cx, cy + 6, cw, MUT); return; }
			for (int i = 0; i < shown; i++) mate(ctx, mates.get(i), cx, cy + i * 26, cw);
			if (mates.size() > shown) text(ctx, "+ " + (mates.size() - shown) + " more", cx, cy + shown * 26, cw, DIM);
		}));
		// next event / newest open poll
		List<Docs.Doc> polls = Docs.of("poll");
		Docs.Doc next = null;
		long now = System.currentTimeMillis();
		for (Docs.Doc d : polls) { long at = Polls.at(d); if (at > now - 1_800_000 && (next == null || at < Polls.at(next))) next = d; }
		if (next == null && !polls.isEmpty() && now - polls.get(0).time() < 3L * 86_400_000) next = polls.get(0);
		Docs.Doc nx = next;
		l.add(new Card(next != null && Polls.at(next) > 0 ? "Next event" : "Plans", "minecraft:clock", DeflinkScreen.Tab.PLANS, nx == null ? 42 : 66, (ctx, cx, cy, cw) -> {
			if (nx == null) { text(ctx, "Nothing planned. Raid tonight?", cx, cy + 3, cw, MUT); return; }
			long at = Polls.at(nx);
			text(ctx, Wire.str(nx.d(), "q", ""), cx, cy, cw - (at > 0 ? 62 : 0), TXT);
			if (at > 0) right(ctx, Polls.until(at), cx + cw, cy, at - System.currentTimeMillis() < 3_600_000 ? Theme.WARN : Theme.ACC);
			text(ctx, at > 0 ? Polls.when(at) + "  ·  by " + nx.name() : "asked by " + nx.name(), cx, cy + 11, cw, DIM);
			List<String> o = Polls.options(nx);
			var v = Polls.votes(nx);
			int k = Math.min(3, o.size()), bw = (cw - 3 * (k - 1)) / k, mine = Polls.myVote(nx);
			for (int i = 0; i < k; i++) { int oi = i; btn(ctx, cx + i * (bw + 3), cy + 23, bw, 16, o.get(i) + "  " + v.get(i).size(), null, mine == i ? Theme.ACC : 0, () -> Docs.vote(nx.id(), mine == oi ? -1 : oi)); }
		}));
		// projects
		List<Docs.Doc> pr = new ArrayList<>();
		for (Docs.Doc d : Docs.of("project")) if (!Wire.bool(d.d(), "done")) pr.add(d);
		int pn = Math.min(3, pr.size());
		l.add(new Card("Projects", "minecraft:beacon", DeflinkScreen.Tab.PROJECTS, 26 + Math.max(1, pn) * 22, (ctx, cx, cy, cw) -> {
			if (pr.isEmpty()) { text(ctx, "Set a goal: \"beacon, 164 iron blocks\"", cx, cy + 3, cw, MUT); return; }
			for (int i = 0; i < pn; i++) {
				JsonObject d = pr.get(i).d();
				float p = Projects.progress(d);
				text(ctx, Wire.str(d, "title", ""), cx, cy + i * 22, cw - 34, TXT);
				right(ctx, (int) (p * 100) + "%", cx + cw, cy + i * 22, p >= 1 ? Theme.GOOD : Theme.ACC);
				Theme.bar(ctx, cx, cy + i * 22 + 10, cw, 6, p, p >= 1 ? Theme.GOOD : Theme.ACC);
			}
		}));
		// last words
		List<TeamStore.ChatMsg> ch = ts.chats.getOrDefault("team", List.of());
		int cn = Math.min(5, ch.size());
		l.add(new Card("Chat" + (ts.unread.getOrDefault("team", 0) > 0 ? "  ·  " + ts.unread.get("team") + " new" : ""), "minecraft:writable_book", DeflinkScreen.Tab.CHATS, 28 + Math.max(1, cn) * 11, (ctx, cx, cy, cw) -> {
			if (ch.isEmpty()) { text(ctx, "No messages yet", cx, cy, cw, MUT); return; }
			for (int i = 0; i < cn; i++) {
				TeamStore.ChatMsg c = ch.get(ch.size() - cn + i);
				String who = c.name + ": ";
				ctx.drawText(tr, who, cx, cy + i * 11, DeflinkScreen.nameColor(c.from), false);
				text(ctx, TeamStore.preview(c.kind, c.text), cx + tr.getWidth(who), cy + i * 11, cw - tr.getWidth(who), 0xFFC9CBD2);
			}
		}));
		// newest photo
		List<Docs.Doc> ph = Docs.of("photo");
		if (!ph.isEmpty()) {
			Docs.Doc d = ph.get(0);
			int cols = w >= 640 ? 3 : w >= 380 ? 2 : 1, cw0 = (w - 6 * (cols - 1)) / cols - 14, ih = Math.min(110, cw0 * 9 / 16);
			l.add(new Card("Newest photo", "minecraft:painting", DeflinkScreen.Tab.ALBUM, 26 + ih + 14, (ctx, cx, cy, cw) -> {
				AlbumView.picture(ctx, d, cx, cy, cw, ih, true);
				text(ctx, d.name() + "  ·  " + Photos.place(d) + "  ·  " + ago(Docs.mine(d.time())), cx, cy + ih + 4, cw, MUT);
				area(cx, cy, cw, ih, () -> { AlbumView.open(d.id()); s.go(DeflinkScreen.Tab.ALBUM); });
			}));
		}
		// games going on
		var tables = new ArrayList<>(Games.tables.values());
		if (!tables.isEmpty() || Games.view != null) {
			int n = Math.min(3, tables.size() + (Games.view != null ? 1 : 0));
			l.add(new Card("Games", "minecraft:clock", DeflinkScreen.Tab.GAMES, 26 + n * 20, (ctx, cx, cy, cw) -> {
				int r = 0;
				if (Games.view != null) { text(ctx, "Your game: " + Games.title(Games.view.kind), cx, cy + 4, cw - 60, TXT); btn(ctx, cx + cw - 54, cy, 54, 16, "Open", null, Theme.ACC, () -> s.go(DeflinkScreen.Tab.GAMES)); r++; }
				for (var t : tables) {
					if (r >= n) break;
					if (Games.view != null && t.id.equals(Games.view.id)) continue;
					text(ctx, Games.title(t.kind) + ": " + String.join(", ", t.seats), cx, cy + r * 20 + 4, cw - 60, TXT);
					btn(ctx, cx + cw - 54, cy + r * 20, 54, 16, t.on ? "Watch" : "Join", null, 0, () -> { if (t.on) Games.watch(t); else Games.join(t); s.go(DeflinkScreen.Tab.GAMES); });
					r++;
				}
			}));
		}
		// this week's race
		List<String[]> lead = AwardsView.leaders();
		int ln = Math.min(4, lead.size());
		if (ln > 0) l.add(new Card("This week", "minecraft:nether_star", DeflinkScreen.Tab.AWARDS, 26 + ln * 13, (ctx, cx, cy, cw) -> {
			for (int i = 0; i < ln; i++) {
				String[] r = lead.get(i);
				item(ctx, item(r[3]), cx, cy + i * 13 - 1, 10);
				text(ctx, r[0], cx + 14, cy + i * 13, cw / 2 - 14, MUT);
				head(ctx, r[4], cx + cw / 2, cy + i * 13, 8);
				text(ctx, r[1], cx + cw / 2 + 12, cy + i * 13, cw / 2 - 12 - tr.getWidth(r[2]) - 4, TXT);
				right(ctx, r[2], cx + cw, cy + i * 13, Theme.ACC);
			}
		}));
		// voice notes you haven't heard
		List<Docs.Doc> notes = new ArrayList<>();
		for (Docs.Doc d : Docs.of("note")) if (!VoiceNotes.heard(d)) notes.add(d);
		if (!notes.isEmpty()) {
			int n = Math.min(3, notes.size());
			l.add(new Card(notes.size() + " new voice note" + (notes.size() == 1 ? "" : "s"), "minecraft:goat_horn", DeflinkScreen.Tab.NOTES, 26 + n * 20, (ctx, cx, cy, cw) -> {
				for (int i = 0; i < n; i++) {
					Docs.Doc d = notes.get(i);
					head(ctx, d.by(), cx, cy + i * 20 + 3, 10);
					text(ctx, d.name() + "  ·  " + VoiceNotes.where(d), cx + 14, cy + i * 20 + 4, cw - 70, TXT);
					btn(ctx, cx + cw - 50, cy + i * 20, 50, 16, "▶ " + Math.round(Wire.dbl(d.d(), "s", 0)) + "s", null, 0, () -> VoiceNotes.play(d));
				}
			}));
		}
		l.add(new Card("Did you know?", "minecraft:lantern", null, 62, (ctx, cx, cy, cw) -> {
			para(ctx, tipText(), cx, cy, cw, TXT, 3);
			area(cx - 7, cy - 23, cw + 14, 62, () -> tip++);
		}));
		return l;
	}

	private void mate(DrawContext ctx, TeamStore.Member mm, int cx, int cy, int cw) {
		MateState st = ts().mates.get(mm.uuid);
		boolean live = mm.online && st != null && !st.offline, hot = over(cx - 3, cy, cw + 6, 24);
		float f = hover("mate" + mm.uuid, hot);
		if (f > 0.01f) ctx.fill(cx - 3, cy - 1, cx + cw + 3, cy + 23, Theme.acc((int) (f * 34)));
		if (Voice.speaking.containsKey(mm.uuid)) ctx.fill(cx - 1, cy + 1, cx + 19, cy + 21, 0xFF55E07A);
		head(ctx, mm.uuid, cx, cy + 2, 18);
		if (!mm.online) ctx.fill(cx, cy + 2, cx + 18, cy + 20, 0xA0101014);
		ctx.drawText(tr, tr.trimToWidth(mm.name, cw - 80), cx + 23, cy + 2, mm.online ? TXT : MUT, false);
		var aw = Awards.of(mm.uuid);
		if (aw != null) text(ctx, aw.title(), cx + 27 + tr.getWidth(mm.name), cy + 2, cw - 100 - tr.getWidth(mm.name), Awards.color(aw.group()));
		if (!mm.online) { ctx.drawText(tr, "offline", cx + 23, cy + 13, DIM, false); }
		else if (!live) ctx.drawText(tr, "online · in the menu", cx + 23, cy + 13, 0xFF7CB07C, false);
		else {
			if (!st.hidden.contains("health")) {
				float hp = st.maxHp <= 0 ? 0 : st.hp / st.maxHp;
				Theme.bar(ctx, cx + 23, cy + 14, 52, 5, hp, hp > 0.6f ? 0xFF55D06A : hp > 0.3f ? 0xFFFFD24A : 0xFFFF5555);
			}
			String where = "";
			if (mc.player != null && st.pos != null && dev.luca.deflink.hud.TeamHud.sameWorldAs(st.name, st.dim, st.server, mc.world.getRegistryKey().getValue().toString(), StateSender.currentServer(mc))) {
				Vec3d me = mc.player.getEntityPos();
				where = Math.round(st.pos.distanceTo(me)) + "m " + Project.dir8(Project.bearing(me, st.pos));
			} else if (!st.server.isEmpty()) where = st.server;
			int wx = cx + 80;
			if (!st.status.isEmpty()) { text(ctx, st.status, wx, cy + 13, cx + cw - 44 - wx, dev.luca.deflink.team.Status.color(st.status)); wx += tr.getWidth(st.status) + 6; }
			if (cx + cw - 44 - wx > 24) text(ctx, where, wx, cy + 13, cx + cw - 44 - wx, MUT);
		}
		if (mm.online) {
			btn(ctx, cx + cw - 38, cy + 4, 18, 16, "", "minecraft:writable_book", 0, () -> { ts().openChat = mm.uuid; s.go(DeflinkScreen.Tab.CHATS); });
			btn(ctx, cx + cw - 18, cy + 4, 18, 16, "", "minecraft:spyglass", 0, () -> { if (st == null || !st.watchAnytime) Voice.joinCall(); mc.setScreen(new WatchScreen(s, mm.uuid)); });
		}
		area(cx - 3, cy, cw - 40, 24, () -> s.mate(mm.uuid));
	}
}
