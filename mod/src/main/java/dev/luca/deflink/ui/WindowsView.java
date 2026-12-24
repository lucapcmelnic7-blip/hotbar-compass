package dev.luca.deflink.ui;

import dev.luca.deflink.team.Docs;
import dev.luca.deflink.team.TeamStore;
import dev.luca.deflink.worlds.Spirit;
import dev.luca.deflink.worlds.Windows;
import dev.luca.deflink.worlds.Windows.Win;
import net.minecraft.client.gui.DrawContext;

import java.util.ArrayList;
import java.util.List;

/** Windows into friends' worlds, and coming along as a spirit. */
final class WindowsView extends View {
	private void go(String who, String to) {
		if (mc.player == null) { ts().notice("Enter a world first"); return; }
		Windows.start(who, to);
		if (Windows.placing()) mc.setScreen(null);
	}

	private static String where(Win w) {
		String d = w.dim().substring(w.dim().indexOf(':') + 1).replace("the_", "");
		return (w.srv().isEmpty() ? "" : w.srv() + "  ·  ") + d + " " + w.wall().getX() + " " + w.wall().getY() + " " + w.wall().getZ();
	}

	@Override
	void draw(DrawContext ctx) {
		TeamStore ts = ts();
		String me = ts.myUuid();
		int yy = y - Math.round(scroll);
		ctx.enableScissor(x - 2, y, x + w + 2, y + h);
		yy += 2 + para(ctx, "Put a window on a wall, and your friend puts one on theirs. You look out of one into the other: live, also between two servers.", x, yy + 2, w, MUT, 3) + 6;

		// somebody waits for me
		for (Win a : Windows.waitingForMe()) {
			Theme.card(ctx, x, yy, x + w, yy + 30, 1);
			head(ctx, a.by(), x + 8, yy + 7, 16);
			text(ctx, a.by().equals(me) ? "Your window waits for its other side" : a.name() + " opened a window to you", x + 30, yy + 6, w - 150, 0xFFFFFFFF);
			text(ctx, where(a), x + 30, yy + 17, w - 150, DIM);
			btn(ctx, x + w - 112, yy + 6, 84, 18, "Place yours", null, Theme.ACC, () -> go(a.by(), a.id()));
			btn(ctx, x + w - 24, yy + 6, 17, 18, "×", null, 0, Docs.mayRemove("window", Docs.get("window", a.id())) ? () -> s.confirm("Remove this window?", "", () -> Windows.remove(a)) : null);
			yy += 34;
		}

		// friends: a window to them, or along with them
		ctx.drawText(tr, "Your friends", x, yy + 3, Theme.ACC, true);
		yy += 15;
		List<TeamStore.Member> l = new ArrayList<>();
		for (TeamStore.Member m : ts.members.values()) if (!m.uuid.equals(me)) l.add(m);
		l.sort((a, b) -> Boolean.compare(b.online, a.online));
		for (TeamStore.Member m : l) {
			Theme.card(ctx, x, yy, x + w, yy + 26, hover("wf" + m.uuid, over(x, yy, w, 26)) * 0.4f);
			head(ctx, m.uuid, x + 7, yy + 6, 14);
			boolean guest = Spirit.guests().contains(m.uuid);
			text(ctx, ts.nameOf(m.uuid), x + 27, yy + 5, w - 240, TXT);
			text(ctx, guest ? "on your shoulder" : m.online ? "online" : "offline", x + 27, yy + 15, w - 240, guest ? Theme.ACC : DIM);
			if (guest) btn(ctx, x + w - 200, yy + 4, 98, 18, "Send home", null, 0, () -> Spirit.sendAway(m.uuid));
			else btn(ctx, x + w - 200, yy + 4, 98, 18, "Go along", "minecraft:soul_lantern", 0, m.online ? () -> {
				if (mc.world == null) { ts.notice("Enter any world first, so you can see people too"); return; }
				Spirit.ask(m.uuid);
				if (Spirit.on() != null) mc.setScreen(new SpiritScreen(s));
			} : null);
			btn(ctx, x + w - 98, yy + 4, 91, 18, "Window", "minecraft:ender_eye", 0, () -> go(m.uuid, ""));
			yy += 29;
		}
		Theme.card(ctx, x, yy, x + w, yy + 26, 0);
		item(ctx, item("minecraft:oak_door"), x + 6, yy + 5, 16);
		text(ctx, "Between two places of yours", x + 27, yy + 5, w - 130, TXT);
		text(ctx, "Even on two servers", x + 27, yy + 15, w - 130, DIM);
		btn(ctx, x + w - 98, yy + 4, 91, 18, "Window", "minecraft:ender_eye", 0, () -> go(me, ""));
		yy += 34;

		// open ones
		List<Win[]> pairs = new ArrayList<>();
		for (Win a : Windows.all().values()) { Win b = Windows.other(a); if (b != null && a.to().isEmpty()) pairs.add(new Win[]{a, b}); }
		List<Win> open = new ArrayList<>();
		for (Win a : Windows.all().values()) if (Windows.other(a) == null && !Windows.waitingForMe().contains(a)) open.add(a);
		if (!pairs.isEmpty() || !open.isEmpty()) { ctx.drawText(tr, "Windows", x, yy, Theme.ACC, true); yy += 12; }
		for (Win[] p : pairs) {
			Theme.card(ctx, x, yy, x + w, yy + 38, 0);
			head(ctx, p[0].by(), x + 7, yy + 6, 12);
			head(ctx, p[1].by(), x + 7, yy + 21, 12);
			text(ctx, (p[0].by().equals(me) ? "You" : p[0].name()) + "  ·  " + where(p[0]), x + 25, yy + 8, w - 60, TXT);
			text(ctx, (p[1].by().equals(me) ? "You" : p[1].name()) + "  ·  " + where(p[1]), x + 25, yy + 23, w - 60, TXT);
			if (Docs.mayRemove("window", Docs.get("window", p[0].id())) || Docs.mayRemove("window", Docs.get("window", p[1].id())))
				btn(ctx, x + w - 24, yy + 10, 17, 18, "×", null, 0, () -> s.confirm("Close this window?", "Both sides disappear.", () -> { Windows.remove(p[0]); if (Docs.mayRemove("window", Docs.get("window", p[1].id()))) Docs.remove("window", p[1].id()); }));
			yy += 42;
		}
		for (Win a : open) {
			Theme.card(ctx, x, yy, x + w, yy + 26, 0);
			head(ctx, a.by(), x + 7, yy + 6, 14);
			text(ctx, (a.by().equals(me) ? "Yours waits for " : a.name() + " waits for ") + ts.nameOf(a.who()), x + 27, yy + 5, w - 60, TXT);
			text(ctx, where(a), x + 27, yy + 15, w - 60, DIM);
			if (Docs.mayRemove("window", Docs.get("window", a.id()))) btn(ctx, x + w - 24, yy + 4, 17, 18, "×", null, 0, () -> s.confirm("Remove this window?", "", () -> Windows.remove(a)));
			yy += 30;
		}
		ctx.disableScissor();
		content = yy + Math.round(scroll) - y;
	}
}
