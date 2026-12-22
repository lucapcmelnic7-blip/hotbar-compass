package dev.luca.deflink.ui;

import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.team.Events;
import dev.luca.deflink.team.TeamStore;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;

import java.util.List;

/** Hold the wheel key: pick a quick message with the mouse, release to send. Right-click = ping. */
public class ChatWheelScreen extends Screen {
	private static final ItemStack[] ICONS = {
			new ItemStack(Items.TOTEM_OF_UNDYING), new ItemStack(Items.GOLDEN_APPLE), new ItemStack(Items.NETHERITE_SWORD),
			new ItemStack(Items.ENDER_PEARL), new ItemStack(Items.EXPERIENCE_BOTTLE), new ItemStack(Items.TNT_MINECART),
			new ItemStack(Items.DIAMOND_SWORD), new ItemStack(Items.END_CRYSTAL)};
	private int hover = -1;
	private boolean done;

	/** Opened from the ping wheel: no key to hold, so click to pick (Esc closes). */
	private final boolean clickMode;

	public ChatWheelScreen() {
		this(false);
	}

	public ChatWheelScreen(boolean clickMode) {
		super(Text.literal("Chat wheel"));
		this.clickMode = clickMode;
	}

	@Override
	public boolean shouldPause() { return false; }

	@Override
	public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
		ctx.fill(0, 0, width, height, 0x50000000);
	}

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		super.render(ctx, mouseX, mouseY, delta);
		List<String> opts = Config.get().wheel;
		int n = opts.size();
		int cx = width / 2, cy = height / 2;
		int r2 = (int) Math.min(100, height / 2f - 20), r1 = Math.round(r2 * 0.42f);
		double dx = mouseX - cx, dy = mouseY - cy;
		double dist = Math.hypot(dx, dy);
		float deg = (float) ((Math.toDegrees(Math.atan2(dx, -dy)) + 360) % 360);
		hover = dist < r1 * 0.6 ? -1 : Math.floorMod(Math.round(deg / (360f / n)), n);
		int[] colors = new int[n];
		java.util.Arrays.fill(colors, (0xFF000000 | Theme.look().accent()));
		Ring.draw(ctx, cx, cy, r1, r2, n, hover, colors, dist < r1 * 0.6 ? Float.NaN : deg);
		for (int i = 0; i < n; i++) {
			double a = Math.toRadians(i * 360.0 / n);
			int rr = (r1 + r2) / 2;
			int x = (int) Math.round(cx + Math.sin(a) * rr), y = (int) Math.round(cy - Math.cos(a) * rr);
			ctx.drawItem(ICONS[i % ICONS.length], x - 8, y - 13);
			ctx.drawCenteredTextWithShadow(textRenderer, textRenderer.trimToWidth(opts.get(i), r2 - r1 + 10), x, y + 5, i == hover ? 0xFFFFFFFF : 0xFFB8BAC0);
		}
		ctx.drawCenteredTextWithShadow(textRenderer, hover < 0 ? "TEAM" : "SEND", cx, cy - 4, hover < 0 ? 0xFF8A8C92 : (0xFF000000 | Theme.look().accent()));
		ctx.drawCenteredTextWithShadow(textRenderer, clickMode ? "Click to send  ·  Esc = cancel" : "Release to send  ·  Right-click = ping", cx, cy + r2 + 8, 0xFF9A9CA2);
	}

	@Override
	public void tick() {
		if (!clickMode && !done && !DeflinkClient.held(DeflinkClient.wheelKey)) {
			done = true;
			if (hover >= 0) TeamStore.get().sendChat("team", "wheel", Config.get().wheel.get(hover), null);
			close();
		}
	}

	@Override
	public boolean mouseClicked(Click click, boolean doubled) {
		if (clickMode && click.button() == 0 && !done) {
			done = true;
			if (hover >= 0) TeamStore.get().sendChat("team", "wheel", Config.get().wheel.get(hover), null);
			close();
			return true;
		}
		if (click.button() == 1) {
			done = true;
			close();
			Events.ping(null);
			return true;
		}
		return super.mouseClicked(click, doubled);
	}
}
