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
		int r1 = 26, r2 = 92;
		double dx = mouseX - cx, dy = mouseY - cy;
		double d = Math.hypot(dx, dy);
		hover = d < r1 * 0.8 ? -1 : (int) Math.floorMod((int) Math.round((Math.toDegrees(Math.atan2(dx, -dy)) + 360) / (360.0 / n)), n);
		// ring, drawn as thin wedges of fills (one per degree)
		for (int deg = 0; deg < 360; deg += 2) {
			int seg = Math.floorMod((int) Math.round(deg / (360.0 / n)), n);
			boolean edge = Math.abs(((deg + 180.0 / n) % (360.0 / n))) < 2;
			int col = edge ? 0xE0000000 : seg == hover ? 0xB4E89868 : 0xD81C1C1F;
			double a = Math.toRadians(deg);
			for (int rr = r1; rr < r2; rr += 2) {
				int x = (int) (cx + Math.sin(a) * rr), y = (int) (cy - Math.cos(a) * rr);
				ctx.fill(x - 1, y - 1, x + 2, y + 2, col);
			}
		}
		for (int i = 0; i < n; i++) {
			double a = Math.toRadians(i * 360.0 / n);
			int rr = (r1 + r2) / 2 + 4;
			int x = (int) (cx + Math.sin(a) * rr), y = (int) (cy - Math.cos(a) * rr);
			ctx.drawItem(ICONS[i % ICONS.length], x - 8, y - 16);
			ctx.drawCenteredTextWithShadow(textRenderer, opts.get(i), x, y + 2, i == hover ? 0xFFFFFFA0 : 0xFFFFFFFF);
		}
		ctx.fill(cx - r1 + 3, cy - 6, cx + r1 - 3, cy + 6, 0xE00E0E10);
		ctx.drawCenteredTextWithShadow(textRenderer, "Team", cx, cy - 4, 0xFFE89868);
		ctx.drawCenteredTextWithShadow(textRenderer, clickMode ? "Click to send  ·  Esc = cancel" : "Release to send  ·  Right-click = ping", cx, cy - r2 - 14, 0xFFDDDDDD);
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
