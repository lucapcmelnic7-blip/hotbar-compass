package dev.luca.deflink.stream;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.video.Decoder;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** A moving picture arriving from a teammate, unpacked in the background and shown as a texture. */
public final class VideoIn {
	private static final List<VideoIn> ALL = new CopyOnWriteArrayList<>();
	private static final AtomicInteger NO = new AtomicInteger();
	private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Deflink pictures");
		t.setDaemon(true);
		t.setPriority(Thread.NORM_PRIORITY - 1);
		return t;
	});

	private record Pic(int[] px, int w, int h) {}

	private static final class Smooth extends NativeImageBackedTexture {
		Smooth(NativeImage img) {
			super(() -> "deflink picture", img);
			sampler = RenderSystem.getSamplerCache().get(FilterMode.LINEAR);
		}
	}

	public final String from;
	/** Texture to draw (only while {@link #hasFrame()}). */
	public final Identifier id = Identifier.of(DeflinkClient.MOD_ID, "stream/" + NO.incrementAndGet());
	private final Decoder decoder = new Decoder();
	private final AtomicReference<Pic> ready = new AtomicReference<>();
	private final AtomicReference<int[]> spare = new AtomicReference<>();
	private final AtomicInteger queued = new AtomicInteger();
	private final Runnable askKey;
	private Smooth texture;
	private NativeImage image;
	private volatile boolean closed;
	private long keyAskedAt;
	private int frames, bytes;
	private long secondAt;
	/** The newest picture's number, flags, and when it came. */
	public volatile int lastNo = -1, flags;
	public volatile long lastAt;
	public volatile int fps, kbps;

	/** @param askKey asks the sender for a full picture (we lost track) */
	public VideoIn(String from, Runnable askKey) {
		this.from = from;
		this.askKey = askKey;
		ALL.add(this);
		Lines.want(from);
	}

	static boolean watchingAny(String uuid) {
		for (VideoIn i : ALL) if (i.from.equals(uuid)) return true;
		return false;
	}

	/** A packed picture (any thread). */
	public void frame(byte[] f) {
		if (closed || f.length < 20) return;
		queued.incrementAndGet();
		WORKER.execute(() -> {
			int behind = queued.decrementAndGet();
			if (closed) return;
			try {
				byte[] d = java.util.Arrays.copyOfRange(f, 5, f.length);
				long now = System.currentTimeMillis();
				if (!decoder.decode(d)) {
					if (now - keyAskedAt > 400) { keyAskedAt = now; askKey.run(); }
					return;
				}
				flags = f[0];
				lastNo = ByteBuffer.wrap(f, 1, 4).getInt();
				lastAt = now;
				frames++;
				bytes += f.length;
				if (now - secondAt >= 1000) {
					fps = (int) Math.round(frames * 1000.0 / Math.max(1, now - secondAt));
					kbps = (int) (bytes * 1000L / 1024 / Math.max(1, now - secondAt));
					if (secondAt == 0) fps = kbps = 0;
					frames = bytes = 0;
					secondAt = now;
				}
				if (behind > 1) return; // several waiting: only show the newest
				int w = decoder.width, h = decoder.height;
				int[] px = spare.getAndSet(null);
				if (px == null || px.length != w * h) px = new int[w * h];
				decoder.toAbgr(px);
				Pic old = ready.getAndSet(new Pic(px, w, h));
				if (old != null) spare.set(old.px);
			} catch (Throwable t) {
				DeflinkClient.LOGGER.debug("Bad picture", t);
			}
		});
	}

	/** Render thread, before drawing: puts the newest picture on the graphics card. */
	public void upload() {
		Pic p = ready.getAndSet(null);
		if (p == null || closed) return;
		if (texture == null || image.getWidth() != p.w || image.getHeight() != p.h) {
			image = new NativeImage(p.w, p.h, false);
			MemoryUtil.memIntBuffer(image.imageId(), p.w * p.h).put(p.px);
			texture = new Smooth(image);
			MinecraftClient.getInstance().getTextureManager().registerTexture(id, texture); // frees the one before
		} else {
			MemoryUtil.memIntBuffer(image.imageId(), p.w * p.h).put(p.px);
			texture.upload();
		}
		spare.set(p.px);
	}

	public boolean hasFrame() { return texture != null; }
	public int width() { return image == null ? 0 : image.getWidth(); }
	public int height() { return image == null ? 0 : image.getHeight(); }

	/** Render thread. */
	public void close() {
		if (closed) return;
		closed = true;
		ALL.remove(this);
		if (texture != null) MinecraftClient.getInstance().getTextureManager().destroyTexture(id);
		texture = null;
		ready.set(null);
		Lines.close(from);
	}
}
