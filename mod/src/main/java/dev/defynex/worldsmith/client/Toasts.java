package dev.defynex.worldsmith.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

/** A small banner at the top of the screen (test mode on/off and similar). */
public final class Toasts {
	private Toasts() {}

	private static String title = "", text = "";
	private static int age = -1;

	public static void show(String t, String s) { title = t; text = s; age = 0; }

	public static void tick() { if (age >= 0 && ++age > 120) age = -1; }

	public static void render(DrawContext ctx) {
		if (age < 0) return;
		var tr = MinecraftClient.getInstance().textRenderer;
		float a = Math.min(1f, age / 6f) * Math.min(1f, (120 - age) / 12f);
		int A = (int) (a * 255) << 24;
		int w = Math.max(tr.getWidth(title), tr.getWidth(text)) + 20;
		int x = (ctx.getScaledWindowWidth() - w) / 2, y = 12;
		ctx.fill(x, y, x + w, y + 30, (int) (a * 0.9f * 255) << 24 | 0x1C1C1F);
		ctx.fill(x, y, x + w, y + 1, A | 0xE89868);
		ctx.drawText(tr, title, x + (w - tr.getWidth(title)) / 2, y + 5, A | 0xE89868, false);
		ctx.drawText(tr, text, x + (w - tr.getWidth(text)) / 2, y + 17, A | 0xD5D7DC, false);
	}
}
