package dev.defynex.worldsmith.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

import java.util.Random;

/** Client side of effect actions: camera shake, screen tint, music override. */
final class Fx {
	private Fx() {}

	private static final Random rnd = new Random();
	private static float shakeStrength;
	private static int shakeTicks, shakeTotal;
	private static float lastYaw, lastPitch;
	private static int tintColor;
	private static float tintStrength;
	private static int tintTicks, tintTotal;

	static void receive(String kind, String args) {
		String[] a = args.split(",", -1);
		try {
			switch (kind) {
				case "shake" -> {
					shakeStrength = Float.parseFloat(a[0]);
					shakeTotal = shakeTicks = Math.max(2, (int) (Float.parseFloat(a[1]) * 20));
				}
				case "tint" -> {
					tintColor = Integer.parseInt(a[0].replace("#", ""), 16) & 0xFFFFFF;
					tintStrength = Float.parseFloat(a[1]);
					tintTotal = tintTicks = Math.max(2, (int) (Float.parseFloat(a[2]) * 20));
				}
				case "music" -> Audio.force(args.equals("-") ? null : args);
				case "music_reset" -> Audio.force(null);
				default -> {}
			}
		} catch (Exception ignored) {}
	}

	static void tick(MinecraftClient mc) {
		var p = mc.player;
		if (p == null) { shakeTicks = tintTicks = 0; lastYaw = lastPitch = 0; return; }
		// take back last tick's jitter, then add a new one: the view never drifts
		p.setYaw(p.getYaw() - lastYaw);
		p.setPitch(p.getPitch() - lastPitch);
		lastYaw = lastPitch = 0;
		if (shakeTicks > 0) {
			float k = shakeStrength * 4f * Math.min(1f, shakeTicks / (shakeTotal * 0.35f));
			lastYaw = (rnd.nextFloat() - 0.5f) * k;
			lastPitch = (rnd.nextFloat() - 0.5f) * k;
			p.setYaw(p.getYaw() + lastYaw);
			p.setPitch(Math.max(-90, Math.min(90, p.getPitch() + lastPitch)));
			shakeTicks--;
		}
		if (tintTicks > 0) tintTicks--;
	}

	static void render(DrawContext ctx) {
		if (tintTicks <= 0) return;
		float t = tintTotal - tintTicks, in = Math.min(1f, t / 10f), out = Math.min(1f, tintTicks / 20f);
		int alpha = (int) (Math.min(in, out) * tintStrength * 200);
		if (alpha <= 0) return;
		var mc = MinecraftClient.getInstance();
		ctx.fill(0, 0, mc.getWindow().getScaledWidth(), mc.getWindow().getScaledHeight(), alpha << 24 | tintColor);
	}
}
