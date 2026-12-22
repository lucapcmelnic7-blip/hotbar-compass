package dev.luca.deflink.stream;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.textures.GpuTextureView;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.net.Wire;
import dev.luca.deflink.video.Encoder;
import net.minecraft.client.MinecraftClient;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** Streams one moving picture (my screen, or my browser) to the teammates who are watching it. */
public final class VideoOut {
	private static final List<VideoOut> ALL = new CopyOnWriteArrayList<>();

	private static final class Watcher {
		volatile long alive = System.currentTimeMillis();
		volatile int fps = 30, res = 720;
		volatile double q = 0.82;
		/** Missed a picture: needs one that stands on its own before anything else. */
		volatile boolean lost = true;
		long keyAt;
	}

	private final int source;
	private final Map<String, Watcher> watchers = new ConcurrentHashMap<>();
	private final Grabber grabber = new Grabber();
	private final Encoder encoder = new Encoder();
	private final ExecutorService worker;
	private final AtomicInteger waiting = new AtomicInteger();
	private final long[] sentAt = new long[256];
	private int frameNo;
	private long lastFrameNs;
	private volatile double encodeMs = 5;
	private volatile double targetFps = 30;
	private volatile int bytesOut;
	private volatile int kbps;
	private long secondAt;

	public VideoOut(int source, String name) {
		this.source = source;
		worker = Executors.newSingleThreadExecutor(r -> {
			Thread t = new Thread(r, "Deflink " + name);
			t.setDaemon(true);
			t.setPriority(Thread.NORM_PRIORITY - 1);
			return t;
		});
		ALL.add(this);
	}

	static boolean watchesAny(String uuid) {
		for (VideoOut o : ALL) if (o.watchers.containsKey(uuid)) return true;
		return false;
	}

	// ------------------------------------------------------------------ who watches

	public boolean active() { return !watchers.isEmpty(); }
	public boolean has(String uuid) { return watchers.containsKey(uuid); }
	public java.util.Set<String> who() { return watchers.keySet(); }
	/** KB a second going out right now (all watchers together). */
	public int kbps() { return kbps; }
	public int fps() { return (int) Math.round(targetFps); }

	public void add(String uuid) {
		Watcher w = watchers.computeIfAbsent(uuid, k -> new Watcher());
		w.alive = System.currentTimeMillis();
		w.lost = true;
		Lines.want(uuid);
	}

	public boolean remove(String uuid) {
		boolean was = watchers.remove(uuid) != null;
		if (was) Lines.close(uuid);
		return was;
	}

	public void clear() { for (String u : List.copyOf(watchers.keySet())) remove(u); }

	/** "Still watching", with what they'd like and how far behind they are. */
	public void alive(String uuid, JsonObject m) {
		Watcher w = watchers.get(uuid);
		if (w == null) return;
		long now = System.currentTimeMillis();
		w.alive = now;
		wish(w, m);
		if (Wire.bool(m, "key")) w.lost = true;
		int n = Wire.num(m, "n", -1);
		if (n >= 0 && frameNo - n < 256 && frameNo > n) {
			long at = sentAt[n + 1 & 255];
			// the picture after their newest one left long ago and still isn't there: the line is full
			if (at > 0 && now - at > 1200 && !Lines.straight(uuid)) Lines.relayLate();
		}
	}

	private static void wish(Watcher w, JsonObject m) {
		if (!m.has("fps")) return;
		w.fps = Math.max(1, Math.min(60, Wire.num(m, "fps", 30)));
		int res = Wire.num(m, "res", 720);
		w.res = res == 0 ? 1440 : Math.max(240, Math.min(1440, res));
		w.q = Math.max(0.3, Math.min(0.98, Wire.dbl(m, "q", 0.82)));
	}

	// ------------------------------------------------------------------ every frame, on the render thread

	/** @param upsideDown the game's own framebuffer is stored bottom row first */
	public void frame(GpuTextureView view, int sw, int sh, boolean upsideDown, int flags) {
		long now = System.currentTimeMillis();
		for (Map.Entry<String, Watcher> e : watchers.entrySet()) if (now - e.getValue().alive > 10_000) remove(e.getKey());
		if (watchers.isEmpty()) { if (lastFrameNs != 0) { lastFrameNs = 0; grabber.free(); } return; }
		if (view == null || sw < 32 || sh < 32) return;
		if (now - secondAt > 1000) { kbps = (int) (bytesOut * 1000L / 1024 / Math.max(1, now - secondAt)); bytesOut = 0; secondAt = now; }

		int fps = 1, res = 240;
		double q = 0.3, fits = 0;
		boolean anyFree = false;
		for (Map.Entry<String, Watcher> e : watchers.entrySet()) {
			Watcher w = e.getValue();
			fps = Math.max(fps, w.fps);
			res = Math.max(res, w.res);
			q = Math.max(q, w.q);
			fits = Math.max(fits, Lines.fits(e.getKey()));
			if (!Lines.busy(e.getKey())) anyFree = true;
		}
		// someone on a slow line gets fewer pictures rather than making everyone's worse, unless they're close
		for (String u : watchers.keySet()) { double f = Lines.fits(u); if (f > fits * 0.45) fits = Math.min(fits, f); }
		// your own game comes first: packing may use a good part of the spare cores, never more
		double can = Math.min(fps, 1000 / Math.max(1, encodeMs * 1.25));
		int own = MinecraftClient.getInstance().getCurrentFps();
		if (own > 5 && own < 50) can = Math.min(can, Math.max(10, own * 0.5));
		// a slow line: fewer but still good pictures (below ~10 KB a picture it only gets muddy)
		can = Math.min(can, Math.max(8, fits / (res >= 1080 ? 9_000 : 6_000)));
		targetFps = targetFps * 0.95 + can * 0.05;
		if (dev.luca.deflink.config.Config.get().lite) { can = Math.min(can, 30); res = Math.min(res, 720); }
		long nowNs = System.nanoTime();
		double step = 1e9 / can;
		if (nowNs - lastFrameNs < step * 0.97 || !anyFree || waiting.get() >= 2) return;
		lastFrameNs = nowNs - lastFrameNs > step * 2 ? nowNs : (long) (lastFrameNs + step);

		int h = Math.min(sh, res) & ~1, w = (int) Math.round(sw * (double) h / sh) & ~3;
		if (w > 2560) { h = (int) (h * 2560L / w) & ~1; w = 2560; }
		encoder.targetBytes = (int) Math.min(fits, 3_500_000);
		encoder.fps = (int) Math.max(1, Math.round(can));
		encoder.bestQ = (int) Math.round(30 - q * 22);
		encoder.worstQ = 44;
		waiting.incrementAndGet();
		boolean ok = false;
		try {
			ok = grabber.grab(view, sw, sh, w, h, (px, pw, ph) -> worker.execute(() -> pack(px, pw, ph, upsideDown, flags)));
		} catch (Throwable t) {
			DeflinkClient.LOGGER.debug("Share picture", t);
		}
		if (!ok) waiting.decrementAndGet();
		waitingSince(now);
	}

	private long stuckAt;
	private void waitingSince(long now) {
		// pictures that never come back (lost on the graphics card) must not stop the share for good
		if (waiting.get() == 0) stuckAt = now;
		else if (now - stuckAt > 5000) { waiting.set(0); stuckAt = now; }
	}

	private void pack(int[] px, int w, int h, boolean upsideDown, int flags) {
		try {
			long t0 = System.nanoTime(), now = System.currentTimeMillis();
			stuckAt = now;
			boolean key = false;
			for (Map.Entry<String, Watcher> e : watchers.entrySet()) {
				Watcher x = e.getValue();
				if (x.lost && now - x.keyAt > 700 && !Lines.busy(e.getKey())) { key = true; x.keyAt = now; }
			}
			if (key) encoder.key();
			byte[] d = encoder.encode(px, w, h, true, upsideDown);
			grabber.recycle(px);
			key = d[0] == 'K';
			byte[] f = new byte[d.length + 5];
			ByteBuffer.wrap(f).put((byte) flags).putInt(++frameNo).put(d);
			sentAt[frameNo & 255] = now;
			for (Map.Entry<String, Watcher> e : watchers.entrySet()) {
				Watcher x = e.getValue();
				if (x.lost && !key) continue;
				if (Lines.busy(e.getKey()) || !Lines.send(e.getKey(), source, f, f.length)) { x.lost = true; continue; }
				x.lost = false;
				bytesOut += f.length;
			}
			encodeMs = encodeMs * 0.9 + (System.nanoTime() - t0) / 1e6 * 0.1;
		} catch (Throwable t) {
			DeflinkClient.LOGGER.debug("Share picture", t);
			encoder.key();
		} finally {
			waiting.updateAndGet(v -> Math.max(0, v - 1));
		}
	}
}
