package dev.luca.deflink.ui;

import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.cosmetics.Reactions;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** Hold the reaction key: eight pictures in a ring. Point and let go. */
public class ReactionWheelScreen extends Screen {
	private int hover = -1;
	private boolean done;
	private final long openedAt = System.currentTimeMillis();

	public ReactionWheelScreen() { super(Text.literal("Reactions")); }

	@Override public boolean shouldPause() { return false; }

	@Override
	public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) { ctx.fill(0, 0, width, height, 0x20000000); }

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		super.render(ctx, mouseX, mouseY, delta);
		int n = Reactions.ALL.length, cx = width / 2, cy = height / 2;
		float grow = Math.min(1f, (System.currentTimeMillis() - openedAt) / 90f);
		int r2 = Math.round(Math.min(74, height / 2f - 20) * (0.85f + 0.15f * grow)), r1 = Math.round(r2 * 0.4f);
		double dx = mouseX - cx, dy = mouseY - cy, dist = Math.hypot(dx, dy);
		float deg = (float) ((Math.toDegrees(Math.atan2(dx, -dy)) + 360) % 360);
		hover = dist < r1 * 0.6 ? -1 : Math.floorMod(Math.round(deg / (360f / n)), n);
		int[] colors = new int[n];
		java.util.Arrays.fill(colors, 0xFFFFD24A);
		Ring.draw(ctx, cx, cy, r1, r2, n, hover, colors, hover < 0 ? Float.NaN : deg);
		for (int i = 0; i < n; i++) {
			double a = Math.toRadians(i * 360.0 / n), rr = (r1 + r2) / 2.0;
			Reactions.icon(ctx, i, (float) (cx + Math.sin(a) * rr), (float) (cy - Math.cos(a) * rr), i == hover ? 28 : 20, 255);
		}
		ctx.drawCenteredTextWithShadow(textRenderer, hover < 0 ? "Cancel" : Reactions.ALL[hover][1], cx, cy - 4, hover < 0 ? 0xFF8A8C92 : 0xFFFFFFFF);
	}

	@Override
	public void tick() { if (!done && !DeflinkClient.held(DeflinkClient.reactKey)) pick(); }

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
		if (h >= 0) Reactions.mine(h);
	}
}
