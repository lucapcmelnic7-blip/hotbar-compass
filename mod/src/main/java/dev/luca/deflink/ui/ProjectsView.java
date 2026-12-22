package dev.luca.deflink.ui;

import com.google.gson.JsonObject;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.net.Wire;
import dev.luca.deflink.team.Docs;
import dev.luca.deflink.team.Projects;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** Team projects: goals that fill up by themselves from chests and inventories. */
final class ProjectsView extends View {
	private static String draft = "";
	private TextFieldWidget field;
	private String parsedOf = "";
	private List<Projects.Goal> parsed = List.of();

	@Override
	void init() {
		field = s.field(x, y + 1, w - 74, draft, "New project, e.g.  Beacon: 164 iron blocks, 1 beacon");
		field.setMaxLength(200);
		field.setChangedListener(t -> draft = t);
	}

	private void create() {
		List<Projects.Goal> g = Projects.parse(goalsPart());
		if (g.isEmpty()) { ts().notice("No items found in that. Try: 164 iron blocks, 3 beacons"); return; }
		int c = draft.indexOf(':');
		Projects.create(c > 0 ? draft.substring(0, c) : draft.length() > 40 ? draft.substring(0, 40) : draft, g);
		draft = "";
		field.setText("");
	}

	private String goalsPart() { int c = draft.indexOf(':'); return c > 0 ? draft.substring(c + 1) : draft; }

	@Override
	boolean key(KeyInput k) {
		if (field.isFocused() && (k.key() == GLFW.GLFW_KEY_ENTER || k.key() == GLFW.GLFW_KEY_KP_ENTER)) { create(); return true; }
		return false;
	}

	@Override
	void draw(DrawContext ctx) {
		btn(ctx, x + w - 70, y, 70, 19, "Create", null, Theme.ACC, this::create);
		int top = y + 24;
		if (!draft.isBlank()) {
			// what will be counted, while you type
			if (!draft.equals(parsedOf)) { parsedOf = draft; parsed = Projects.parse(goalsPart()); }
			int ix = x;
			for (Projects.Goal g : parsed) {
				String t = g.want() + "× " + g.item().getName().getString();
				if (ix + 20 + tr.getWidth(t) > x + w) break;
				item(ctx, new ItemStack(g.item()), ix, top, 12);
				ctx.drawText(tr, t, ix + 15, top + 2, Theme.GOOD, false);
				ix += 24 + tr.getWidth(t);
			}
			if (parsed.isEmpty()) ctx.drawText(tr, "No items recognised yet", x, top + 2, DIM, false);
			top += 16;
		}
		List<Docs.Doc> l = Docs.of("project");
		if (l.isEmpty()) { empty(ctx, "minecraft:beacon", "No projects yet", "Type what you're collecting for. Items in chests you open and in teammates' inventories count by themselves."); return; }
		l.sort((a, b) -> Boolean.compare(Wire.bool(a.d(), "done"), Wire.bool(b.d(), "done")));
		int view = y + h - top, cols = w >= 560 ? 2 : 1, cw = (w - 6 * (cols - 1)) / cols;
		ctx.enableScissor(x - 2, top, x + w + 2, y + h);
		int[] cy = new int[cols];
		java.util.Arrays.fill(cy, top - Math.round(scroll));
		for (Docs.Doc d : l) {
			int k = cols > 1 && cy[1] < cy[0] ? 1 : 0;
			cy[k] += card(ctx, d, x + k * (cw + 6), cy[k], cw) + 6;
		}
		ctx.disableScissor();
		content = Math.max(cy[0], cols > 1 ? cy[1] : 0) + Math.round(scroll) - top + (h - view);
	}

	private int card(DrawContext ctx, Docs.Doc d, int cx, int cy, int cw) {
		JsonObject o = d.d();
		List<Projects.Goal> goals = Projects.goals(o);
		boolean done = Wire.bool(o, "done");
		int ch = 40 + (done ? 0 : goals.size() * 18) + 20;
		if (cy > y + h || cy + ch < y) return ch;
		float p = Projects.progress(o);
		Theme.card(ctx, cx, cy, cx + cw, cy + ch, 0);
		if (done && Theme.fancy()) ctx.fill(cx + 1, cy + 1, cx + cw - 1, cy + 3, 0x807CE07C);
		text(ctx, Wire.str(o, "title", ""), cx + 8, cy + 7, cw - 60, done ? Theme.GOOD : TXT);
		right(ctx, done ? "Done ✔" : (int) (p * 100) + "%", cx + cw - 8, cy + 7, p >= 1 ? Theme.GOOD : Theme.ACC);
		text(ctx, "by " + d.name() + (Wire.str(o, "srv", "").isEmpty() ? "" : "  ·  " + Wire.str(o, "srv", "")), cx + 8, cy + 18, cw - 16, DIM);
		Theme.bar(ctx, cx + 8, cy + 29, cw - 16, 7, p, p >= 1 ? Theme.GOOD : Theme.ACC);
		int gy = cy + 41;
		if (!done) for (Projects.Goal g : goals) {
			int have = Projects.have(g.item(), Wire.str(o, "srv", ""));
			boolean ok = have >= g.want();
			item(ctx, new ItemStack(g.item()), cx + 8, gy, 14);
			String n = Math.min(have, 999_999) + " / " + g.want();
			text(ctx, g.item().getName().getString(), cx + 26, gy + 1, cw - 44 - tr.getWidth(n), ok ? MUT : TXT);
			right(ctx, n, cx + cw - 8, gy + 1, ok ? Theme.GOOD : MUT);
			Theme.bar(ctx, cx + 26, gy + 11, cw - 34, 4, have / (float) g.want(), ok ? Theme.GOOD : Theme.ACC);
			gy += 18;
		}
		Config c = Config.get();
		boolean pin = d.id().equals(c.pinnedProject);
		int n = 4, bw = (cw - 16 - 3 * (n - 1)) / n, by = cy + ch - 20, bx = cx + 8;
		btn(ctx, bx, by, bw, 15, pin ? "Unpin" : "Show on HUD", null, pin ? Theme.ACC : 0, () -> { c.pinnedProject = pin ? "" : d.id(); Config.save(); });
		btn(ctx, bx + bw + 3, by, bw, 15, "Add item", null, 0, () -> mc.setScreen(new ItemPickerScreen(s, (it, num) -> {
			List<Projects.Goal> g = new ArrayList<>(goals);
			g.removeIf(q -> q.item() == it);
			g.add(new Projects.Goal(it, num));
			JsonObject q = o.deepCopy();
			q.add("goals", Projects.json(g));
			Docs.put("project", d.id(), q);
		})));
		btn(ctx, bx + 2 * (bw + 3), by, bw, 15, done ? "Reopen" : "Finish", null, 0, () -> Projects.finish(d, !done));
		btn(ctx, bx + 3 * (bw + 3), by, bw, 15, "Delete", null, 0, () -> s.confirm("Delete this project?", Wire.str(o, "title", ""), () -> Docs.remove("project", d.id())));
		return ch;
	}
}
