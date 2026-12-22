package dev.luca.deflink.ui;

import dev.luca.deflink.hud.Circles;
import dev.luca.deflink.hud.Project;
import dev.luca.deflink.team.Events;
import dev.luca.deflink.team.StateSender;
import dev.luca.deflink.team.TeamStore;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

/** Team waypoints: add one where you stand, see everyone's, remove them. */
public class WaypointsScreen extends PanelScreen {
	private static final int[] COLORS = {0x55FFFF, 0x55FF55, 0xFFD24A, 0xFF9A3C, 0xFF5555, 0xC77DFF, 0xFFFFFF};
	private static int color = 0;
	private TextFieldWidget name;
	private int scroll;
	private static final int ROW = 20;

	public WaypointsScreen(Screen parent) {
		super("Team waypoints", parent, 380, 250);
	}

	@Override
	protected void init() {
		super.init();
		int x = px + 10;
		name = new DField(textRenderer, x, py + 36, 150, 18, Text.literal("Name"));
		name.setPlaceholder(Text.literal("Name (e.g. Base)"));
		name.setMaxLength(32);
		addDrawableChild(name);
		button(x + 154 + COLORS.length * 14 + 4, py + 35, 86, "Add here", () -> {
			if (client.player == null) return;
			String n = name.getText().trim();
			if (n.isEmpty()) n = "Waypoint";
			Events.addWaypoint(n, client.player.getEntityPos(), COLORS[color]);
			name.setText("");
		});
		button(px + pw - 90, py + ph - 26, 80, "Done", this::close);
	}

	private List<TeamStore.Waypoint> list() {
		List<TeamStore.Waypoint> l = new ArrayList<>(TeamStore.get().waypoints);
		// death markers can be removed here too
		for (TeamStore.Death d : TeamStore.get().deaths) {
			TeamStore.Waypoint w = new TeamStore.Waypoint();
			w.id = "death:" + d.from;
			w.name = d.name + " died here";
			w.pos = d.pos; w.dim = d.dim; w.server = d.server; w.by = d.name; w.color = 0xB9BECC;
			l.add(w);
		}
		if (client.player != null) {
			Vec3d me = client.player.getEntityPos();
			l.sort((a, b) -> Double.compare(a.pos.distanceTo(me), b.pos.distanceTo(me)));
		}
		return l;
	}

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		super.render(ctx, mouseX, mouseY, delta);
		int x = px + 10, w = pw - 20;
		for (int i = 0; i < COLORS.length; i++) {
			int cx = x + 160 + i * 14;
			if (i == color) Circles.disc(ctx, cx, py + 45, 6.5f, 0xFFFFFFFF);
			Circles.disc(ctx, cx, py + 45, 5, 0xFF000000 | COLORS[i]);
		}
		int y0 = py + 62, rows = (ph - 62 - 32) / ROW;
		ctx.fill(x - 1, y0 - 1, x + w + 1, y0 + rows * ROW + 1, 0xFF0E0E10);
		List<TeamStore.Waypoint> l = list();
		String mySrv = client.world == null ? "" : StateSender.currentServer(client);
		String myDim = client.world == null ? "" : client.world.getRegistryKey().getValue().toString();
		for (int i = 0; i < rows && scroll + i < l.size(); i++) {
			TeamStore.Waypoint wp = l.get(scroll + i);
			int y = y0 + i * ROW;
			boolean h = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + ROW;
			if (h) ctx.fill(x, y, x + w, y + ROW, 0xFF22222A);
			Circles.disc(ctx, x + 9, y + 10, 4.5f, 0xFF000000 | wp.color);
			ctx.drawText(textRenderer, wp.name, x + 20, y + 3, TXT, false);
			boolean here = (wp.server.isEmpty() || dev.luca.deflink.hud.TeamHud.sameServer(wp.server, mySrv)) && wp.dim.equals(myDim);
			String where = Math.round(wp.pos.x) + " " + Math.round(wp.pos.y) + " " + Math.round(wp.pos.z) + "  ·  by " + wp.by;
			ctx.drawText(textRenderer, where, x + 20, y + 11, DIM, false);
			String right;
			if (here && client.player != null) {
				Vec3d me = client.player.getEntityPos();
				right = Math.round(wp.pos.distanceTo(me)) + "m " + Project.dir8(Project.bearing(me, wp.pos));
			} else right = wp.server.isEmpty() ? "other world" : wp.server;
			ctx.drawText(textRenderer, right, x + w - 30 - textRenderer.getWidth(right), y + 6, here ? ACC : MUT, false);
			ctx.drawText(textRenderer, "✕", x + w - 14, y + 6, h ? BAD : DIM, false);
		}
		if (l.isEmpty()) ctx.drawCenteredTextWithShadow(textRenderer, "No waypoints yet. Name one and press \"Add here\".", px + pw / 2, y0 + 30, MUT);
		ctx.drawText(textRenderer, "Everyone in the team sees them (and on the compass).", x, py + ph - 20, DIM, false);
	}

	@Override
	public boolean mouseClicked(Click click, boolean doubled) {
		if (super.mouseClicked(click, doubled)) return true;
		int x = px + 10, w = pw - 20;
		for (int i = 0; i < COLORS.length; i++) {
			int cx = x + 160 + i * 14;
			if (Math.hypot(click.x() - cx, click.y() - (py + 45)) < 7) { color = i; return true; }
		}
		int y0 = py + 62, rows = (ph - 62 - 32) / ROW;
		int i = (int) ((click.y() - y0) / ROW);
		List<TeamStore.Waypoint> l = list();
		if (click.y() >= y0 && i < rows && scroll + i < l.size() && click.x() > x + w - 20 && click.x() < x + w) {
			String id = l.get(scroll + i).id;
			if (id.startsWith("death:")) Events.clearDeath(id.substring(6)); else Events.removeWaypoint(id);
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double h, double v) {
		int rows = (ph - 62 - 32) / ROW;
		scroll = Math.max(0, Math.min(Math.max(0, list().size() - rows), scroll - (int) Math.signum(v)));
		return true;
	}
}
