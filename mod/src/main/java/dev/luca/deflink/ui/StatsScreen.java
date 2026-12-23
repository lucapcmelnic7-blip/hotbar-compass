package dev.luca.deflink.ui;

import com.google.gson.JsonObject;
import dev.luca.deflink.hud.TeamHud;
import dev.luca.deflink.net.Wire;
import dev.luca.deflink.team.TeamStore;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Team stats: kills, deaths, K/D and totems popped, best first. Plus the recent kill feed. */
public class StatsScreen extends PanelScreen {
	public StatsScreen(Screen parent) {
		super("Team stats", parent, 360, 260);
	}

	@Override
	protected void init() {
		super.init();
		button(px + pw - 90, py + ph - 26, 80, "Done", this::close);
	}

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		super.render(ctx, mouseX, mouseY, delta);
		TeamStore ts = TeamStore.get();
		int x = px + 10, y = py + 38, w = pw - 20;
		int[] cols = {x + 4, x + 150, x + 190, x + 230, x + 280};
		String[] head = {"Player", "Kills", "Deaths", "K/D", "Pops"};
		for (int i = 0; i < head.length; i++) ctx.drawText(textRenderer, head[i], cols[i], y, MUT, false);
		y += 12;
		ctx.fill(x, y - 2, x + w, y - 1, 0xFF303036);
		List<Object[]> rows = new ArrayList<>();
		for (TeamStore.Member m : ts.members.values()) {
			JsonObject st = ts.stats.get(m.uuid);
			int k = st == null ? 0 : Wire.num(st, "kills", 0), d = st == null ? 0 : Wire.num(st, "deaths", 0), p = st == null ? 0 : Wire.num(st, "pops", 0);
			rows.add(new Object[]{m, k, d, p});
		}
		rows.sort((a, b) -> Integer.compare((Integer) b[1], (Integer) a[1]));
		int rank = 0;
		for (Object[] r : rows) {
			if (y > py + ph - 96) break;
			TeamStore.Member m = (TeamStore.Member) r[0];
			int k = (Integer) r[1], d = (Integer) r[2], p = (Integer) r[3];
			if (rank % 2 == 1) ctx.fill(x, y - 2, x + w, y + 21, 0x28000000);
			JsonObject st = ts.stats.get(m.uuid);
			TeamHud.head(ctx, m.uuid, cols[0], y, 16);
			String how = st == null ? "" : dev.luca.deflink.team.Deaths.mostly(st);
			ctx.drawText(textRenderer, dev.luca.deflink.team.Deaths.title(st), cols[0] + 21, y + 10, 0xFFFFB347, false);
			if (!how.isEmpty()) ctx.drawText(textRenderer, textRenderer.trimToWidth("died " + how, x + w - cols[1] - 2), cols[1], y + 10, DIM, false);
			ctx.drawText(textRenderer, m.name, cols[0] + 21, y, rank == 0 && k > 0 ? 0xFFFFD24A : TXT, false);
			ctx.drawText(textRenderer, String.valueOf(k), cols[1], y, 0xFF7CE07C, false);
			ctx.drawText(textRenderer, String.valueOf(d), cols[2], y, 0xFFFF8080, false);
			ctx.drawText(textRenderer, d == 0 ? (k == 0 ? "-" : k + ".0") : String.format(java.util.Locale.ROOT, "%.2f", k / (double) d), cols[3], y, TXT, false);
			ctx.drawText(textRenderer, String.valueOf(p), cols[4], y, 0xFFFFD24A, false);
			y += 24;
			rank++;
		}
		// recent kills
		int ky = py + ph - 74;
		ctx.drawText(textRenderer, "Recent", x, ky, MUT, false);
		ky += 11;
		List<TeamStore.Kill> ks = new ArrayList<>(ts.kills);
		for (int i = ks.size() - 1; i >= 0 && ky < py + ph - 30; i--) {
			TeamStore.Kill k = ks.get(i);
			ctx.drawText(textRenderer, k.killer + " ⚔ " + k.victim, x + 4, ky, k.teamDeath ? 0xFFFF8080 : k.teamKill ? 0xFF7CE07C : DIM, false);
			ky += 10;
		}
		if (ks.isEmpty()) ctx.drawText(textRenderer, "No kills seen yet", x + 4, ky, DIM, false);
	}
}
