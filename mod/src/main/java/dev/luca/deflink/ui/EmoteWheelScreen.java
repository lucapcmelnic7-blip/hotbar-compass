package dev.luca.deflink.ui;

import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.cosmetics.Catalog;
import dev.luca.deflink.cosmetics.Cosmetics;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;

import java.util.List;

/** Hold the emote key: a round wheel of your 8 emotes. Point and let go. */
public class EmoteWheelScreen extends Screen {
	private int hover = -1;
	private boolean done;
	private final long openedAt = System.currentTimeMillis();

	public EmoteWheelScreen() {
		super(Text.literal("Emotes"));
	}

	@Override public boolean shouldPause() { return false; }

	@Override
	public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
		ctx.fill(0, 0, width, height, 0x20000000);
	}

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		super.render(ctx, mouseX, mouseY, delta);
		List<String> slots = Config.get().emoteWheel;
		int n = slots.size();
		int cx = width / 2, cy = height / 2;
		float grow = Math.min(1f, (System.currentTimeMillis() - openedAt) / 90f);
		grow = 1 - (1 - grow) * (1 - grow);
		int r2 = Math.round(Math.min(96, height / 2f - 20) * (0.85f + 0.15f * grow)), r1 = Math.round(r2 * 0.42f);
		double dx = mouseX - cx, dy = mouseY - cy, dist = Math.hypot(dx, dy);
		float deg = (float) ((Math.toDegrees(Math.atan2(dx, -dy)) + 360) % 360);
		hover = dist < r1 * 0.6 ? -1 : Math.floorMod(Math.round(deg / (360f / n)), n);
		int[] colors = new int[n];
		java.util.Arrays.fill(colors, 0xFF43B581);
		Ring.draw(ctx, cx, cy, r1, r2, n, hover, colors, dist < r1 * 0.6 ? Float.NaN : deg);
		for (int i = 0; i < n; i++) {
			Catalog.Emote e = Catalog.emote(slots.get(i));
			if (e == null) continue;
			double a = Math.toRadians(i * 360.0 / n);
			int rr = (r1 + r2) / 2;
			int x = (int) Math.round(cx + Math.sin(a) * rr), y = (int) Math.round(cy - Math.cos(a) * rr);
			ctx.drawItem(new ItemStack(e.icon()), x - 8, y - 13);
			ctx.drawCenteredTextWithShadow(textRenderer, e.name(), x, y + 5, i == hover ? 0xFFFFFFFF : 0xFFB8BAC0);
		}
		Catalog.Emote he = hover >= 0 ? Catalog.emote(slots.get(hover)) : null;
		ctx.drawCenteredTextWithShadow(textRenderer, he == null ? "Cancel" : he.name().toUpperCase(java.util.Locale.ROOT), cx, cy - 4, he == null ? 0xFF8A8C92 : 0xFF43B581);
		ctx.drawCenteredTextWithShadow(textRenderer, "let go to emote  ·  change slots in Visuals > Emotes", cx, cy + r2 + 8, 0xFF9A9CA2);
	}

	@Override
	public void tick() {
		if (!done && !DeflinkClient.held(DeflinkClient.emoteKey)) pick();
	}

	@Override
	public boolean mouseClicked(Click click, boolean doubled) {
		if (click.button() == 0) { pick(); return true; }
		return super.mouseClicked(click, doubled);
	}

	private void pick() {
		if (done) return;
		done = true;
		int h = hover;
		close();
		if (h >= 0) Cosmetics.playEmote(Config.get().emoteWheel.get(h));
	}
}
