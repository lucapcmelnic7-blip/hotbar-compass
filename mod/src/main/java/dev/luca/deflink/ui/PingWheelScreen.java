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
		ctx.fill(0, 0, width, height, 0x20000000);
	}

	private static int slotColor(Slot s) {
		return s.kind.startsWith("@") ? 0xFF000000 | Theme.look().accent() : TeamHud.pingColor(s.kind);
	}

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		super.render(ctx, mouseX, mouseY, delta);
		int n = SLOTS.length;
		int cx = width / 2, cy = height / 2;
		float grow = Math.min(1f, (System.currentTimeMillis() - openedAt) / 90f);
		grow = 1 - (1 - grow) * (1 - grow);
		int r2 = Math.round(Math.min(96, height / 2f - 20) * (0.85f + 0.15f * grow));
		int r1 = Math.round(r2 * 0.42f);
		double dx = mouseX - cx, dy = mouseY - cy;
		double dist = Math.hypot(dx, dy);
		float deg = (float) ((Math.toDegrees(Math.atan2(dx, -dy)) + 360) % 360);
		hover = dist < r1 * 0.6 ? -1 : Math.floorMod(Math.round(deg / (360f / n)), n);
		int[] colors = new int[n];
		for (int i = 0; i < n; i++) colors[i] = slotColor(SLOTS[i]);
		Ring.draw(ctx, cx, cy, r1, r2, n, hover, colors, dist < r1 * 0.6 ? Float.NaN : deg);
		for (int i = 0; i < n; i++) {
			double a = Math.toRadians(i * 360.0 / n);
			int rr = (r1 + r2) / 2;
			int x = (int) Math.round(cx + Math.sin(a) * rr), y = (int) Math.round(cy - Math.cos(a) * rr);
			boolean h = i == hover;
			var m = ctx.getMatrices();
			m.pushMatrix();
			m.translate(x, y - 5);
			float sc = h ? 1.15f : 1f;
			m.scale(sc, sc);
			ctx.drawItem(SLOTS[i].icon, -8, -8);
			m.popMatrix();
			ctx.drawCenteredTextWithShadow(textRenderer, SLOTS[i].label, x, y + 6, h ? 0xFFFFFFFF : 0xFFB8BAC0);
		}
		// center: what you're about to send
		String mid = hover < 0 ? "Cancel" : SLOTS[hover].label;
		int mc = hover < 0 ? 0xFF8A8C92 : slotColor(SLOTS[hover]);
		ctx.drawCenteredTextWithShadow(textRenderer, mid.toUpperCase(java.util.Locale.ROOT), cx, cy - 4, mc);
		ctx.drawCenteredTextWithShadow(textRenderer, "let go of " + DeflinkClient.pingKey.getBoundKeyLocalizedText().getString() + " to send", cx, cy + r2 + 8, 0xFF9A9CA2);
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
