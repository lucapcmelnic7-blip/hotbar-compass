package dev.luca.deflink.ui;

import dev.luca.deflink.net.HostServer;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.net.TeamDirectory;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

import java.util.List;

/** Deflink teams that chose to be listed: on the server you're on, or everywhere. Ask to join with one click. */
public class TeamListScreen extends PanelScreen {
	private static boolean sameServer = true;
	private int scroll = 0;
	private int shownCount = -1;
	private final long opened = System.currentTimeMillis();

	public TeamListScreen(Screen parent) {
		super("Team list", parent, 440, 270);
	}

	@Override
	protected void init() {
		super.init();
		TeamDirectory.browse(true);
		boolean onServer = !TeamDirectory.serverHash().isEmpty();
		if (!onServer) sameServer = false;
		if (onServer) {
			var a = addDrawableChild(DButton.make(Text.literal("This server"), b -> { sameServer = true; scroll = 0; clearAndInit(); })
					.dimensions(px + 10, py + 34, 90, 18).build());
			a.active = !sameServer;
		}
		var b2 = addDrawableChild(DButton.make(Text.literal("Everywhere"), b -> { sameServer = false; scroll = 0; clearAndInit(); })
				.dimensions(px + 102, py + 34, 90, 18).build());
		b2.active = sameServer;
		List<TeamDirectory.Listing> list = TeamDirectory.list(sameServer);
		shownCount = list.size();
		int y = py + 60, rows = (ph - 70) / 34;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, list.size() - rows)));
		for (int i = scroll; i < list.size() && i < scroll + rows; i++) {
			TeamDirectory.Listing l = list.get(i);
			boolean asked = TeamDirectory.requested(l.id);
			boolean mineTeam = HostServer.isRunning() && HostServer.running().data() != null
					&& TeamDirectory.teamId(HostServer.running().data().code).equals(l.id);
			var btn = addDrawableChild(DButton.make(Text.literal(mineTeam ? "Your team" : asked ? "Asked ✔" : "Ask to join"), x -> askJoin(l))
					.dimensions(px + pw - 100, y + 6, 90, 20).build());
			btn.active = !asked && !mineTeam;
			y += 34;
		}
	}

	private void askJoin(TeamDirectory.Listing l) {
		boolean inTeam = HostServer.isRunning() || TeamClient.get().isOnline();
		if (!inTeam) { TeamDirectory.request(l); clearAndInit(); return; }
		client.setScreen(new ConfirmScreen(yes -> {
			if (yes) TeamDirectory.request(l);
			client.setScreen(this);
		}, Text.literal("Ask to join " + l.name + "?"),
				Text.literal("If they say yes you'll switch to their team (you leave your current one).")));
	}

	@Override
	public void tick() {
		// new teams show up as the brokers send them
		if (TeamDirectory.list(sameServer).size() != shownCount) clearAndInit();
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double h, double v) {
		int before = scroll;
		scroll = Math.max(0, scroll - (int) Math.signum(v));
		if (scroll != before) clearAndInit();
		return true;
	}

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		super.render(ctx, mouseX, mouseY, delta);
		List<TeamDirectory.Listing> list = TeamDirectory.list(sameServer);
		ctx.drawText(textRenderer, sameServer ? "Teams playing on this server" : "Every listed Deflink team", px + 200, py + 39, MUT, false);
		int y = py + 60, rows = (ph - 70) / 34;
		if (list.isEmpty()) {
			boolean loading = System.currentTimeMillis() - opened < 4000;
			para(ctx, loading ? "Looking for teams…" : sameServer ? "No listed teams on this server yet. Try \"Everywhere\"."
					: "No listed teams yet. Hosts can list theirs in Members > \"List my team\".", px + 14, y + 10, pw - 28, DIM);
			return;
		}
		for (int i = scroll; i < list.size() && i < scroll + rows; i++) {
			TeamDirectory.Listing l = list.get(i);
			boolean hover = mouseX >= px + 8 && mouseX < px + pw - 8 && mouseY >= y && mouseY < y + 32;
			ctx.fill(px + 8, y, px + pw - 8, y + 32, hover ? 0xFF26262C : 0xFF1F1F23);
			ctx.fill(px + 8, y, px + 10, y + 32, l.online > 0 ? 0xFF55E07A : 0xFF55575E);
			ctx.drawText(textRenderer, textRenderer.trimToWidth(l.name, 180), px + 16, y + 5, TXT, false);
			String who = "host " + l.host + " · " + l.online + "/" + l.members + " online";
			ctx.drawText(textRenderer, who, px + 16 + Math.min(180, textRenderer.getWidth(l.name)) + 8, y + 5, MUT, false);
			String line2 = (l.server.isEmpty() ? "" : l.server + (l.desc.isEmpty() ? "" : " · ")) + l.desc;
			if (line2.isEmpty()) line2 = "No description";
			ctx.drawText(textRenderer, textRenderer.trimToWidth(line2, pw - 140), px + 16, y + 18, DIM, false);
			y += 34;
		}
		if (list.size() > rows) {
			int bh = rows * 34 - 2, th = Math.max(12, bh * rows / list.size());
			int ty = py + 60 + (bh - th) * scroll / Math.max(1, list.size() - rows);
			ctx.fill(px + pw - 6, py + 60, px + pw - 4, py + 60 + bh, 0x30FFFFFF);
			ctx.fill(px + pw - 6, ty, px + pw - 4, ty + th, ACC);
		}
	}

	@Override
	public void removed() {
		TeamDirectory.browse(false);
		super.removed();
	}
}
