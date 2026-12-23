package dev.luca.deflink.ui;

import dev.luca.deflink.config.Config;
import dev.luca.deflink.net.HostServer;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.team.TeamStore;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

/** The Deflink card in the pause (Esc) menu: team status at a glance, click to open the menu. */
public final class PauseCard extends ClickableWidget {
	private float hover;
	private long last, born = System.currentTimeMillis();

	private PauseCard(int x, int y, int w, int h) {
		super(x, y, w, h, Text.literal("Deflink"));
	}

	public static void register() {
		ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
			// right after a fight you lost: the recap is one click away
			if (screen instanceof net.minecraft.client.gui.screen.DeathScreen && dev.luca.deflink.config.Config.get().fightRecaps && !dev.luca.deflink.config.Config.get().panicHidden) {
				var b = DButton.make(Text.literal("Fight recap"), q -> FightsView.openLast()).dimensions(w / 2 - 100, h / 4 + 120, 200, 20).build();
				b.visible = false;
				Screens.getButtons(screen).add(b);
				ScreenEvents.afterTick(screen).register(s -> b.visible = System.currentTimeMillis() - dev.luca.deflink.pvp.Fights.lastEnded < 60_000);
				return;
			}
			if (!(screen instanceof GameMenuScreen gm) || !gm.shouldShowMenu()) return;
			if (Config.get().panicHidden) return;
			int cw = Math.min(150, Math.max(110, w / 2 - 118));
			Screens.getButtons(screen).add(new PauseCard(6, 6, cw, 44));
		});
	}

	@Override
	public void onClick(Click click, boolean doubled) {
		MinecraftClient mc = MinecraftClient.getInstance();
		Config cfg = Config.get();
		mc.setScreen(cfg.wizardDone ? new DeflinkScreen(mc.currentScreen) : new WizardScreen(mc.currentScreen));
	}

	private static String status(List<Integer> dots) {
		TeamStore ts = TeamStore.get();
		TeamClient tc = TeamClient.get();
		boolean in = HostServer.isRunning() || tc.isOnline();
		if (!in) {
			return switch (tc.status()) {
				case OFF, DENIED -> "Not in a team";
				default -> "Connecting…";
			};
		}
		int on = 0;
		for (TeamStore.Member m : ts.members.values()) {
			if (m.uuid.equals(ts.myUuid())) continue;
			if (m.online) on++;
			if (dots.size() < 6) dots.add(m.online ? 0xFF55E07A : 0xFF55575E);
		}
		return on == 0 ? "No teammates online" : on + " teammate" + (on == 1 ? "" : "s") + " online";
	}

	@Override
	protected void renderWidget(DrawContext ctx, int mouseX, int mouseY, float delta) {
		long now = System.currentTimeMillis();
		float dt = last == 0 ? 0 : Math.min(0.1f, (now - last) / 1000f);
		last = now;
		hover += ((isHovered() ? 1 : 0) - hover) * Math.min(1, dt * 12);
		// slide in from the left when the pause menu opens
		float in = Math.min(1f, (now - born) / 260f);
		float ease = 1 - (1 - in) * (1 - in) * (1 - in);
		int x = getX() + Math.round((1 - ease) * -(getWidth() + 10)), y = getY(), w = getWidth(), h = getHeight();
		int a = (int) (ease * 255);
		if (a < 8) return;
		TextRenderer tr = MinecraftClient.getInstance().textRenderer;
		// shadow, body, light rim
		ctx.fill(x + 2, y + 3, x + w + 2, y + h + 3, (Math.round(a * 0.35f) << 24));
		ctx.fill(x, y, x + w, y + h, (a << 24) | 0x0A0A0C);
		ctx.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1, (a << 24) | mixRgb(Theme.TOP & 0xFFFFFF, Theme.BTN & 0xFFFFFF, hover), (a << 24) | Theme.BOTTOM & 0xFFFFFF);
		ctx.fill(x + 1, y + 1, x + w - 1, y + 2, (Math.round(a * (0.12f + hover * 0.15f)) << 24) | 0xFFFFFF);
		ctx.fill(x + 1, y + 1, x + 3, y + h - 1, (a << 24) | Theme.ACC & 0xFFFFFF);
		int unread = 0;
		for (int u : TeamStore.get().unread.values()) unread += u;
		List<Integer> dots = new ArrayList<>();
		String st = status(dots);
		ctx.drawText(tr, "Deflink", x + 9, y + 7, (a << 24) | Theme.ACC & 0xFFFFFF, true);
		String team = TeamStore.get().teamName;
		if (team != null && !team.isBlank() && (HostServer.isRunning() || TeamClient.get().isOnline())) {
			String t = tr.trimToWidth(team, w - 60);
			ctx.drawText(tr, t, x + 9 + tr.getWidth("Deflink "), y + 7, (a << 24) | 0x96989F, false);
		}
		ctx.drawText(tr, tr.trimToWidth(st, w - 16), x + 9, y + 19, (a << 24) | 0xEBECF0, false);
		int dx = x + 9;
		for (int c : dots) {
			ctx.fill(dx, y + 32, dx + 5, y + 37, (a << 24) | 0x0A0A0C);
			ctx.fill(dx + 1, y + 33, dx + 4, y + 36, (a << 24) | (c & 0xFFFFFF));
			dx += 7;
		}
		String right = unread > 0 ? unread + " new" : "Open ›";
		int rc = unread > 0 ? 0xFFD24A : mixRgb(0x64666E, Theme.ACC & 0xFFFFFF, hover);
		ctx.drawText(tr, right, x + w - 8 - tr.getWidth(right), y + 30, (a << 24) | rc, false);
	}

	private static int mixRgb(int p, int q, float t) {
		int r = Math.round(((p >> 16) & 255) + (((q >> 16) & 255) - ((p >> 16) & 255)) * t);
		int g = Math.round(((p >> 8) & 255) + (((q >> 8) & 255) - ((p >> 8) & 255)) * t);
		int b = Math.round((p & 255) + ((q & 255) - (p & 255)) * t);
		return (r << 16) | (g << 8) | b;
	}

	@Override
	protected void appendClickableNarrations(NarrationMessageBuilder builder) {
		appendDefaultNarrations(builder);
	}
}
