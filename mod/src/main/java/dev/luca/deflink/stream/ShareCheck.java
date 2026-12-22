package dev.luca.deflink.stream;

import dev.luca.deflink.video.Decoder;
import dev.luca.deflink.video.Encoder;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.util.ScreenshotRecorder;

/** Automated test only: sends real frames through grabbing, packing and unpacking, and compares with a screenshot. */
public final class ShareCheck {
	private ShareCheck() {}

	private static final Grabber GRAB = new Grabber();
	private static int[] got, truth;
	private static int w, h;
	private static int frames;
	private static long bytes;
	private static String problem = "no frame arrived";

	public static void start(MinecraftClient mc) {
		var fb = mc.getFramebuffer();
		w = fb.textureWidth & ~3;
		h = fb.textureHeight & ~1;
		Encoder e = new Encoder();
		Decoder d = new Decoder();
		ScreenshotRecorder.takeScreenshot(fb, img -> { try (NativeImage i = img) { 
			// the shared picture is a hair narrower (a multiple of 4), so look up the same spots
			int[] all = i.copyPixelsAbgr(), t = new int[w * h];
			for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) t[y * w + x] = all[y * i.getHeight() / h * i.getWidth() + (int) ((x + 0.5) * i.getWidth() / w)];
			truth = t; } });
		for (int k = 0; k < 3; k++) GRAB.grab(fb.getColorAttachmentView(), fb.textureWidth, fb.textureHeight, w, h, (px, pw, ph) -> {
			byte[] p = e.encode(px, pw, ph, true, true);
			bytes += p.length;
			if (!d.decode(p)) { problem = "couldn't unpack"; return; }
			got = new int[pw * ph];
			d.toAbgr(got);
			frames++;
		});
	}

	public static String result(MinecraftClient mc) {
		if (got == null || truth == null) return "FAILED: " + (got != null ? "no screenshot to compare with" : problem);
		long s = 0;
		for (int i = 0; i < got.length; i++) for (int c = 0; c < 24; c += 8) { int q = (got[i] >> c & 255) - (truth[i] >> c & 255); s += q * q; }
		double psnr = 10 * Math.log10(255 * 255 / (s / (3.0 * got.length) + 1e-9));
		return (psnr > 26 && frames == 3 ? "passed" : "FAILED") + ": " + frames + " frames " + w + "x" + h + ", " + bytes / 1000 / Math.max(1, frames) + " KB each, PSNR " + Math.round(psnr * 10) / 10.0;
	}
}
