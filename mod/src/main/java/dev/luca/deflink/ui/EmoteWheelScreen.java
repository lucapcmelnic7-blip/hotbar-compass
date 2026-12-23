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

/** Hold the emote key: a round wheel of 8 emotes, two pages (scroll). Point and let go; a quick tap repeats the last one. */
public class EmoteWheelScreen extends Screen {
	private int hover = -1;
	private boolean done;
	private static int page;
	private static String last = "";
	private static final int N = 8;
	private final net.minecraft.entity.player.PlayerEntity friend = dev.luca.deflink.cosmetics.JoinIn.who();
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
		List<String> slots = page();
		int n = N;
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
		// which page this is
		for (int i = 0; i < 2; i++) ctx.fill(cx - 7 + i * 9, cy + 9, cx - 2 + i * 9, cy + 11, i == page ? 0xFF43B581 : 0xFF55575E);
		ctx.drawCenteredTextWithShadow(textRenderer, "Let go to emote  ·  scroll for the other page" + (friend != null ? "  ·  quick tap: join " + friend.getName().getString() : last.isEmpty() ? "" : "  ·  quick tap: " + name(last) + " again"), cx, cy + r2 + 8, 0xFFB4B6BC);
		ctx.drawCenteredTextWithShadow(textRenderer, "Choose what's on the wheel in the Deflink menu, Emotes", cx, cy + r2 + 19, 0xFF85878E);
	}

	private static List<String> page() {
		List<String> all = Config.get().emoteWheel;
		return all.subList(page * N, page * N + N);
	}

	private static String name(String id) { Catalog.Emote e = Catalog.emote(id); return e == null ? id : e.name(); }

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double h, double v) {
		if (v != 0) { page = 1 - page; client.getSoundManager().play(net.minecraft.client.sound.PositionedSoundInstance.master(net.minecraft.sound.SoundEvents.UI_BUTTON_CLICK, 1.6f)); }
		return true;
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
		String id = h >= 0 ? page().get(h) : System.currentTimeMillis() - openedAt < 220 ? last : "";
		close();
		// a tap next to someone who dances: dance with them
		if (h < 0 && System.currentTimeMillis() - openedAt < 220 && friend != null && Cosmetics.emoteOf(friend.getUuid()) != null) { Cosmetics.join(friend); return; }
		if (id.isEmpty()) return;
		last = id;
		var duo = dev.luca.deflink.team.DuoEmotes.find(id);
		if (duo != null) dev.luca.deflink.team.DuoEmotes.ask(duo); else Cosmetics.playEmote(id);
	}
}
