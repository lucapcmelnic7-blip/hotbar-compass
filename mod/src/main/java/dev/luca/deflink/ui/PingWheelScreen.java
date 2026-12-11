package dev.luca.deflink.ui;

import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.hud.TeamHud;
import dev.luca.deflink.team.Events;
import dev.luca.deflink.team.Images;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;

/**
 * Hold the ping key: a wheel of ping types. Point at one and let go.
 * Letting go in the middle cancels. Left-click also picks.
 */
public class PingWheelScreen extends Screen {
	private record Slot(String kind, String label, ItemStack icon) {}

	private static final Slot[] SLOTS = {
			new Slot("go", "Go here", new ItemStack(Items.COMPASS)),
			new Slot("enemy", "Enemy", new ItemStack(Items.IRON_SWORD)),
			new Slot("defend", "Defend", new ItemStack(Items.SHIELD)),
			new Slot("help", "Help me", new ItemStack(Items.GOLDEN_APPLE)),
			new Slot("loot", "Loot", new ItemStack(Items.CHEST)),
			new Slot("danger", "Danger", new ItemStack(Items.TNT)),
			new Slot("@shot", "Screenshot", new ItemStack(Items.SPYGLASS)),
			new Slot("@chat", "Quick chat", new ItemStack(Items.WRITABLE_BOOK)),
	};

	private int hover = -1;
	private boolean done;
	private final long openedAt = System.currentTimeMillis();

	public PingWheelScreen() {
		super(Text.literal("Ping wheel"));
	}

	@Override
	public boolean shouldPause() { return false; }

	@Override
	public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
		ctx.fill(0, 0, width, height, 0x40000000);
	}

	private static int slotColor(Slot s) {
		return s.kind.startsWith("@") ? 0xFFE89868 : TeamHud.pingColor(s.kind);
	}

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		super.render(ctx, mouseX, mouseY, delta);
		int n = SLOTS.length;
		int cx = width / 2, cy = height / 2;
		float grow = Math.min(1f, (System.currentTimeMillis() - openedAt) / 90f);
		int r1 = 24, r2 = (int) (24 + 66 * (0.6f + 0.4f * grow));
		double dx = mouseX - cx, dy = mouseY - cy;
		hover = Math.hypot(dx, dy) < r1 * 0.8 ? -1
				: Math.floorMod((int) Math.round((Math.toDegrees(Math.atan2(dx, -dy)) + 360) / (360.0 / n)), n);
		for (int deg = 0; deg < 360; deg += 2) {
			int seg = Math.floorMod((int) Math.round(deg / (360.0 / n)), n);
			boolean edge = Math.abs(((deg + 180.0 / n) % (360.0 / n))) < 2;
			int c = slotColor(SLOTS[seg]) & 0xFFFFFF;
			int col = edge ? 0xE0000000 : seg == hover ? (0xC0 << 24) | c : 0xD81C1C1F;
			double a = Math.toRadians(deg);
			for (int rr = r1; rr < r2; rr += 2) {
				int x = (int) (cx + Math.sin(a) * rr), y = (int) (cy - Math.cos(a) * rr);
				ctx.fill(x - 1, y - 1, x + 2, y + 2, col);
			}
			// a thin colored rim on the outside, so each slot reads at a glance
			int x = (int) (cx + Math.sin(a) * r2), y = (int) (cy - Math.cos(a) * r2);
			if (!edge) ctx.fill(x - 1, y - 1, x + 2, y + 2, 0xFF000000 | c);
		}
		for (int i = 0; i < n; i++) {
			double a = Math.toRadians(i * 360.0 / n);
			int rr = (r1 + r2) / 2 + 3;
			int x = (int) (cx + Math.sin(a) * rr), y = (int) (cy - Math.cos(a) * rr);
			ctx.drawItem(SLOTS[i].icon, x - 8, y - 15);
			ctx.drawCenteredTextWithShadow(textRenderer, SLOTS[i].label, x, y + 3, i == hover ? 0xFFFFFFFF : 0xFFCCCCCC);
		}
		ctx.fill(cx - r1 + 4, cy - 6, cx + r1 - 4, cy + 6, 0xE00E0E10);
		ctx.drawCenteredTextWithShadow(textRenderer, hover < 0 ? "×" : "Ping", cx, cy - 4, hover < 0 ? 0xFF888888 : 0xFFE89868);
		ctx.drawCenteredTextWithShadow(textRenderer, "Point and let go  ·  middle = cancel", cx, cy - r2 - 14, 0xFFDDDDDD);
	}

	@Override
	public void tick() {
		if (!done && !DeflinkClient.held(DeflinkClient.pingKey)) pick();
	}

	@Override
	public boolean mouseClicked(Click click, boolean doubled) {
		if (click.button() == 0) {
			pick();
			return true;
		}
		return super.mouseClicked(click, doubled);
	}

	private void pick() {
		if (done) return;
		done = true;
		int h = hover;
		close();
		if (h < 0) return;
		String k = SLOTS[h].kind;
		switch (k) {
			case "@shot" -> Images.requestShot("team");
			case "@chat" -> MinecraftClient.getInstance().setScreen(new ChatWheelScreen(true));
			default -> Events.ping(k);
		}
	}
}
