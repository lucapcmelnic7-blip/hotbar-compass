package dev.defynex.purgatory.client;

import dev.defynex.purgatory.Purgatory;
import dev.defynex.purgatory.net.Net;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.List;

/** Speech at the bottom of the screen: typed out letter by letter with the speaker's voice. */
public final class Caption {
	private Caption() {}

	private static String name = "", text = "", voice = "";
	private static float pitch = 1f;
	private static int age = -1, shown = 0;

	public static void show(Net.Talk t) {
		name = t.name();
		text = t.text();
		voice = t.voice();
		pitch = t.pitch();
		age = 0;
		shown = 0;
	}

	private static int life() {
		return text.length() * 2 + 70 + text.length();
	}

	public static void tick(MinecraftClient mc) {
		if (age < 0) return;
		age++;
		if (shown < text.length() && age % 2 == 0) {
			shown++;
			char c = text.charAt(shown - 1);
			if (Character.isLetterOrDigit(c) && shown % 2 == 1 && !voice.isEmpty()) {
				SoundEvent ev = SoundEvent.of(Identifier.of(Purgatory.MOD_ID, "voice." + voice));
				float p = pitch * (0.94f + mc.world.random.nextFloat() * 0.12f);
				mc.getSoundManager().play(PositionedSoundInstance.master(ev, p, 0.55f));
			}
			if (c == '.' || c == ',' || c == '?') age -= 6; // linger on punctuation
		}
		if (age > life()) age = -1;
	}

	public static void render(DrawContext ctx) {
		if (age < 0 || text.isEmpty()) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		TextRenderer tr = mc.textRenderer;
		float a = Math.min(1f, age / 6f) * Math.min(1f, (life() - age) / 12f);
		if (a <= 0.02f) return;
		int w = Math.min(320, ctx.getScaledWindowWidth() - 40);
		List<OrderedText> full = tr.wrapLines(Text.literal(text), w - 20);
		List<OrderedText> lines = tr.wrapLines(Text.literal(text.substring(0, Math.min(shown, text.length()))), w - 20);
		int h = 16 + full.size() * 10;
		int x = (ctx.getScaledWindowWidth() - w) / 2;
		int y = ctx.getScaledWindowHeight() - 64 - h;
		int A = (int) (a * 255) << 24;
		ctx.fill(x, y, x + w, y + h, (int) (a * 0.86f * 255) << 24 | 0x0A0B0F);
		ctx.fill(x, y, x + w, y + 1, A | 0x3A434E);
		ctx.fill(x, y + h - 1, x + w, y + h, A | 0x1E242B);
		ctx.fill(x, y, x + 1, y + h, A | 0x2C333B);
		ctx.fill(x + w - 1, y, x + w, y + h, A | 0x2C333B);
		// the speaker's name, on a small tab
		int nw = tr.getWidth(name) + 12;
		ctx.fill(x + 8, y - 11, x + 8 + nw, y, (int) (a * 0.86f * 255) << 24 | 0x0A0B0F);
		ctx.fill(x + 8, y - 11, x + 8 + nw, y - 10, A | 0x3A434E);
		ctx.drawText(tr, name, x + 14, y - 9, A | 0x8FA3B5, false);
		for (int i = 0; i < lines.size(); i++) ctx.drawText(tr, lines.get(i), x + 10, y + 8 + i * 10, A | 0xD5DCE3, false);
	}
}
