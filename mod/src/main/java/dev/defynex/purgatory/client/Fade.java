package dev.defynex.purgatory.client;

import dev.defynex.purgatory.net.Net;
import net.minecraft.client.gui.DrawContext;

/** Black fades between places, so teleports and loading screens are never seen. */
public final class Fade {
	private Fade() {}

	private static int in, hold, out;
	private static float t = -1;

	public static void start(Net.Fade f) {
		// keep it black if a fade is already covering the screen
		boolean covered = alpha() > 0.95f;
		in = covered ? 0 : Math.max(1, f.in());
		hold = f.hold();
		out = Math.max(1, f.out());
		t = 0;
	}

	public static void tick() {
		if (t >= 0) {
			t++;
			if (t > in + hold + out) t = -1;
		}
	}

	public static float alpha() {
		if (t < 0) return 0f;
		if (t < in) return t / in;
		if (t < in + hold) return 1f;
		return Math.max(0f, 1f - (t - in - hold) / out);
	}

	/** True while the screen should be fully black (used to hide the loading screen). */
	public static boolean covering() {
		return t >= 0 && alpha() > 0.5f;
	}

	public static void render(DrawContext ctx) {
		float a = alpha();
		if (a <= 0f) return;
		ctx.fill(0, 0, ctx.getScaledWindowWidth(), ctx.getScaledWindowHeight(), (int) (a * 255) << 24);
	}
}
