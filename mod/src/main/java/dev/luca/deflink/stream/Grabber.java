package dev.luca.deflink.stream;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import net.minecraft.client.gl.RenderPipelines;

import java.util.OptionalInt;

/**
 * Takes pictures of a texture without slowing the game: the graphics card shrinks it, and the pixels are fetched
 * a frame or two later, when they're ready. Everything here runs on the render thread.
 */
final class Grabber {
	interface Taken { void picture(int[] abgr, int w, int h); }

	private static final class Slot {
		GpuTexture tex, half;
		GpuTextureView view, halfView;
		GpuBuffer buf;
		int w, h, hw, hh;
		boolean busy;
		long since;

		void free() {
			if (tex != null) { view.close(); tex.close(); buf.close(); }
			if (half != null) { halfView.close(); half.close(); }
			tex = half = null;
		}
	}

	private final Slot[] slots = {new Slot(), new Slot(), new Slot()};
	private int[] spare;

	/** Gives a pixel array back for reuse. */
	synchronized void recycle(int[] px) { spare = px; }

	private synchronized int[] array(int n) {
		int[] s = spare;
		spare = null;
		return s != null && s.length == n ? s : new int[n];
	}

	/** Returns false when all three pictures are still on their way. */
	boolean grab(GpuTextureView src, int sw, int sh, int w, int h, Taken done) {
		Slot s = null;
		long now = System.currentTimeMillis();
		for (Slot x : slots) {
			if (x.busy && now - x.since > 4000) { x.busy = false; x.free(); } // got lost (e.g. the window was resized)
			if (!x.busy) { s = x; break; }
		}
		if (s == null) return false;
		GpuDevice dev = RenderSystem.getDevice();
		// more than 2x smaller: in two steps, so nothing shimmers
		boolean two = sh > h * 2 + 8;
		int hw = two ? Math.max(w, sw / 2) : 0, hh = two ? Math.max(h, sh / 2) : 0;
		if (s.tex == null || s.w != w || s.h != h || s.hw != hw || s.hh != hh) {
			s.free();
			s.w = w; s.h = h; s.hw = hw; s.hh = hh;
			s.tex = dev.createTexture(() -> "Deflink share", 10, TextureFormat.RGBA8, w, h, 1, 1);
			s.view = dev.createTextureView(s.tex);
			s.buf = dev.createBuffer(() -> "Deflink share pixels", 9, (long) w * h * 4);
			if (two) {
				s.half = dev.createTexture(() -> "Deflink share half", 12, TextureFormat.RGBA8, hw, hh, 1, 1);
				s.halfView = dev.createTextureView(s.half);
			}
		}
		if (two) { blit(dev, src, s.halfView); blit(dev, s.halfView, s.view); }
		else blit(dev, src, s.view);
		s.busy = true;
		s.since = now;
		Slot slot = s;
		GpuBuffer buf = s.buf;
		CommandEncoder ce = dev.createCommandEncoder();
		ce.copyTextureToBuffer(s.tex, s.buf, 0L, () -> {
			if (slot.buf != buf || !slot.busy) return;
			int[] px = array(w * h);
			try (GpuBuffer.MappedView v = RenderSystem.getDevice().createCommandEncoder().mapBuffer(buf, true, false)) {
				v.data().order(java.nio.ByteOrder.nativeOrder()).asIntBuffer().get(px, 0, w * h);
			} finally {
				slot.busy = false;
			}
			done.picture(px, w, h);
		}, 0);
		return true;
	}

	private static void blit(GpuDevice dev, GpuTextureView from, GpuTextureView to) {
		try (RenderPass p = dev.createCommandEncoder().createRenderPass(() -> "Deflink share", to, OptionalInt.empty())) {
			p.setPipeline(RenderPipelines.TRACY_BLIT);
			p.bindTexture("InSampler", from, RenderSystem.getSamplerCache().get(FilterMode.LINEAR));
			p.draw(0, 3);
		}
	}

	void free() { for (Slot s : slots) { s.busy = false; s.free(); } }
}
