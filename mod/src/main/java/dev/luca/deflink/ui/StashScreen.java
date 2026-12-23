package dev.luca.deflink.ui;

import dev.luca.deflink.hud.Project;
import dev.luca.deflink.team.ChestFinder;
import dev.luca.deflink.team.TeamActions;
import dev.luca.deflink.team.TeamStore;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** Chest search: type an item, see how many there are and in which chests, and light those chests up in the world. */
public class StashScreen extends PanelScreen {
	private static final int ROW = 20;
	private static boolean everywhere;
	private TextFieldWidget search;
	private int scroll, sel;
	private List<Object[]> hits = List.of();
	private String asked = null;
	private int askedOf = -1;
	private long askedAt;

	public StashScreen(Screen parent) { super("Find items in chests", parent, 440, 270); }

	@Override
	protected void init() {
		super.init();
		String old = search == null ? "" : search.getText();
		search = new DField(textRenderer, px + 10, py + 34, pw - 124, 18, Text.literal("Search"));
		search.setPlaceholder(Text.literal("What are you looking for?"));
		search.setText(old);
		search.setChangedListener(s -> { scroll = 0; sel = 0; });
		addDrawableChild(search);
		setInitialFocus(search);
		button(px + pw - 108, py + 33, 98, everywhere ? "Everywhere" : "Only this world", () -> { everywhere = !everywhere; asked = null; clearAndInit(); });
		button(px + pw - 70, py + ph - 26, 60, "Done", this::close);
		if (ChestFinder.on()) button(px + pw - 168, py + ph - 26, 94, "Lights off", () -> { ChestFinder.off(); clearAndInit(); });
	}

	/** Screenshot test. */
	void type(String s) { search.setText(s); }

	private void find() {
		String q = search.getText();
		long now = System.currentTimeMillis();
		if (q.equals(asked) && askedOf == TeamStore.get().stash.size() && now - askedAt < 2000) return;
		asked = q; askedOf = TeamStore.get().stash.size(); askedAt = now;
		hits = ChestFinder.search(q, everywhere);
		sel = Math.max(0, Math.min(hits.size() - 1, sel));
	}

	private int rows() { return (ph - 58 - 32) / ROW; }
	private int split() { return pw * 52 / 100; }

	private List<TeamStore.Stash> where(String id) {
		List<TeamStore.Stash> l = ChestFinder.with(id);
		if (everywhere) for (TeamStore.Stash s : TeamStore.get().stash.values()) if (s.items.getOrDefault(id, 0) > 0 && !l.contains(s)) l.add(s);
		return l;
	}

	private void light() {
		if (hits.isEmpty()) return;
		String id = (String) hits.get(sel)[0];
		List<TeamStore.Stash> l = ChestFinder.with(id);
		if (l.isEmpty()) { TeamStore.get().notice("Those chests are in another world"); return; }
		ChestFinder.light(id, l);
		TeamStore.get().notice(l.size() == 1 ? "The chest is lit up" : Math.min(24, l.size()) + " chests are lit up");
		if (client != null) client.setScreen(null);
	}

	@Override
	public boolean keyPressed(KeyInput k) {
		if (k.key() == GLFW.GLFW_KEY_ENTER || k.key() == GLFW.GLFW_KEY_KP_ENTER) { find(); light(); return true; }
		if (k.key() == GLFW.GLFW_KEY_DOWN || k.key() == GLFW.GLFW_KEY_UP) {
			sel = Math.max(0, Math.min(hits.size() - 1, sel + (k.key() == GLFW.GLFW_KEY_DOWN ? 1 : -1)));
			scroll = Math.max(Math.min(scroll, sel), sel - rows() + 1);
			return true;
		}
		return super.keyPressed(k);
	}

	@Override
	public boolean mouseClicked(Click c, boolean doubled) {
		int x = px + 10, y0 = py + 58, i = (int) ((c.y() - y0) / ROW) + scroll;
		if (c.x() >= x && c.x() < px + split() && c.y() >= y0 && c.y() < y0 + rows() * ROW && i < hits.size()) {
			boolean same = sel == i;
			sel = i;
			if (doubled && same) light();
			return true;
		}
		int rx = px + split() + 6;
		if (!hits.isEmpty() && c.x() >= rx && c.x() < px + pw - 10 && c.y() >= y0 && c.y() < y0 + 18) { light(); return true; }
		return super.mouseClicked(c, doubled);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double h, double v) {
		scroll = Math.max(0, Math.min(Math.max(0, hits.size() - rows()), scroll - (int) Math.signum(v)));
		return true;
	}

	@Override
	public void render(DrawContext ctx, int mx, int my, float delta) {
		super.render(ctx, mx, my, delta);
		find();
		int x = px + 10, w = split() - 10, y0 = py + 58, rows = rows();
		Theme.well(ctx, x, y0, x + w, y0 + rows * ROW);
		for (int i = 0; i < rows && scroll + i < hits.size(); i++) {
			Object[] o = hits.get(scroll + i);
			int y = y0 + i * ROW;
			boolean on = scroll + i == sel, hv = mx >= x && mx < x + w && my >= y && my < y + ROW;
			if (on) { ctx.fill(x + 1, y, x + w - 1, y + ROW, Theme.acc(0x48)); ctx.fill(x + 1, y, x + 3, y + ROW, ACC); }
			else if (hv) ctx.fill(x + 1, y, x + w - 1, y + ROW, 0x18FFFFFF);
			ItemStack st = ChestFinder.stack((String) o[0]);
			ctx.drawItem(st, x + 6, y + 2);
			String n = String.valueOf(o[1]), sub = o[2] + ((Integer) o[2] == 1 ? " chest" : " chests");
			ctx.drawText(textRenderer, textRenderer.trimToWidth(st.getName().getString(), w - 104), x + 27, y + 6, TXT, false);
			ctx.drawText(textRenderer, n, x + w - 56 - textRenderer.getWidth(n), y + 6, ACC, false);
			ctx.drawText(textRenderer, sub, x + w - 5 - textRenderer.getWidth(sub), y + 6, DIM, false);
		}
		int known = TeamStore.get().stash.size();
		if (hits.isEmpty()) {
			String t = known == 0 ? "Open some chests first. What was inside is remembered" + (TeamActions.inTeam() ? " for the whole team." : ".") : search.getText().isBlank() ? "No chests known in this world yet." : "Not in any chest opened so far.";
			para(ctx, t, x + 10, y0 + 12, w - 20, MUT);
		}
		ctx.drawText(textRenderer, known + " chests known. Ender chests stay private.", x, py + ph - 20, DIM, false);
		// where it is
		int rx = px + split() + 6, rw = px + pw - 10 - rx;
		if (hits.isEmpty()) return;
		String id = (String) hits.get(sel)[0];
		List<TeamStore.Stash> l = new ArrayList<>(where(id));
		boolean hv = mx >= rx && mx < rx + rw && my >= y0 && my < y0 + 18;
		int col = Theme.button(ctx, rx, y0, rw, 18, hv ? 1 : 0, false, ACC, true);
		String t = "Light them up  (Enter)";
		ctx.drawText(textRenderer, t, rx + (rw - textRenderer.getWidth(t)) / 2, y0 + 5, col, true);
		int y = y0 + 22, max = (rows * ROW - 22) / 24;
		Vec3d me = client.player == null ? Vec3d.ZERO : client.player.getEntityPos();
		for (int i = 0; i < Math.min(max, l.size()); i++, y += 24) {
			TeamStore.Stash s = l.get(i);
			if (i == max - 1 && l.size() > max) { ctx.drawText(textRenderer, "+ " + (l.size() - i) + " more", rx + 6, y + 7, DIM, false); break; }
			Theme.card(ctx, rx, y, rx + rw, y + 22, 0);
			boolean here = ChestFinder.here(s);
			Vec3d p = new Vec3d(s.x + 0.5, s.y + 0.5, s.z + 0.5);
			String d = here ? Math.round(p.distanceTo(me)) + "m " + Project.dir8(Project.bearing(me, p)) : s.server.isEmpty() ? "other world" : s.server;
			d = textRenderer.trimToWidth(d, rw / 2);
			ctx.drawText(textRenderer, textRenderer.trimToWidth(s.items.get(id) + "× in " + s.block, rw - 16 - textRenderer.getWidth(d)), rx + 6, y + 3, TXT, false);
			ctx.drawText(textRenderer, textRenderer.trimToWidth(s.x + " " + s.y + " " + s.z + "  ·  " + s.by, rw - 12), rx + 6, y + 13, DIM, false);
			ctx.drawText(textRenderer, d, rx + rw - 6 - textRenderer.getWidth(d), y + 3, here ? ACC : MUT, false);
		}
	}
}
