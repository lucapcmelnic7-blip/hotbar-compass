package dev.luca.deflink.video;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntConsumer;

/**
 * Deflink's own video codec, for screen share. Like the big ones, it sends what changed: each 16x16 block is found
 * again in the last picture (it moved there), and only the difference is stored, packed with an adaptive range coder.
 * All integer maths, so both sides always end up with exactly the same picture. The picture is cut into bands that are
 * packed and unpacked on several cores at once.
 *
 * This class holds what {@link Encoder} and {@link Decoder} share.
 */
abstract class Codec {
	static final VarHandle LONG = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);

	/** Space around each plane, so blocks may point outside the picture. */
	static final int PAD = 32;
	static final int BAND = 5; // block rows per band

	static final int THREADS = Math.max(1, Math.min(6, Runtime.getRuntime().availableProcessors() / 2));
	private static final AtomicInteger NO = new AtomicInteger();
	private static final ExecutorService POOL = Executors.newFixedThreadPool(THREADS, r -> {
		Thread t = new Thread(r, "Deflink video " + NO.incrementAndGet());
		t.setDaemon(true);
		t.setPriority(Math.max(Thread.MIN_PRIORITY, Thread.NORM_PRIORITY - 2));
		return t;
	});

	static void parallel(int n, IntConsumer job) {
		if (n <= 1 || THREADS == 1) { for (int i = 0; i < n; i++) job.accept(i); return; }
		AtomicInteger next = new AtomicInteger();
		Runnable r = () -> { int i; while ((i = next.getAndIncrement()) < n) job.accept(i); };
		List<Future<?>> fs = new ArrayList<>();
		for (int t = 1; t < Math.min(n, THREADS); t++) fs.add(POOL.submit(r));
		RuntimeException bad = null;
		try { r.run(); } catch (RuntimeException e) { bad = e; }
		for (Future<?> f : fs) try { f.get(); } catch (Exception e) { bad = new IllegalStateException(e); }
		if (bad != null) throw bad;
	}

	// ------------------------------------------------------------------ pictures

	/** One picture: brightness at full size, colour at half size, each with a border. */
	static final class Pic {
		final int w, h, ys, cs;       // size (multiples of 16), strides
		final byte[] y, u, v;
		final int y0, c0;             // where pixel (0,0) is

		Pic(int w, int h) {
			this.w = w; this.h = h;
			ys = w + 2 * PAD;
			cs = w / 2 + PAD;
			y = new byte[ys * (h + 2 * PAD) + 8];
			u = new byte[cs * (h / 2 + PAD) + 8];
			v = new byte[u.length];
			y0 = PAD * ys + PAD;
			c0 = PAD / 2 * cs + PAD / 2;
		}

		/** Repeat the edge pixels outwards. */
		void pad() {
			pad(y, w, h, ys, y0, PAD);
			pad(u, w / 2, h / 2, cs, c0, PAD / 2);
			pad(v, w / 2, h / 2, cs, c0, PAD / 2);
		}

		private static void pad(byte[] p, int w, int h, int s, int o, int n) {
			for (int r = 0; r < h; r++) {
				int a = o + r * s;
				java.util.Arrays.fill(p, a - n, a, p[a]);
				java.util.Arrays.fill(p, a + w, a + w + n, p[a + w - 1]);
			}
			for (int r = 1; r <= n; r++) {
				System.arraycopy(p, o - n, p, o - n - r * s, s);
				System.arraycopy(p, o - n + (h - 1) * s, p, o - n + (h - 1 + r) * s, s);
			}
		}
	}

	// ------------------------------------------------------------------ prediction from the last picture

	private static long avg(long a, long b) { return (a | b) - (((a ^ b) & 0xFEFEFEFEFEFEFEFEL) >>> 1); }

	/** Copies a block at half-pixel precision: mv in half pixels, n = 16 or 8 wide and high. */
	static void predict(byte[] src, int stride, int pos, int mvx, int mvy, byte[] dst, int d, int ds, int n) {
		int p = pos + (mvy >> 1) * stride + (mvx >> 1);
		boolean hx = (mvx & 1) != 0, hy = (mvy & 1) != 0;
		for (int r = 0; r < n; r++, p += stride, d += ds) {
			for (int i = 0; i < n; i += 8) {
				long a = (long) LONG.get(src, p + i);
				if (hx) a = avg(a, (long) LONG.get(src, p + i + 1));
				if (hy) {
					long b = (long) LONG.get(src, p + i + stride);
					if (hx) b = avg(b, (long) LONG.get(src, p + i + stride + 1));
					a = avg(a, b);
				}
				LONG.set(dst, d + i, a);
			}
		}
	}

	/** Keeps a motion vector inside the border. */
	static int clampX(int mvx, int bx, int w) { return Math.max(-(bx + PAD - 8) * 2, Math.min((w - bx - 16 + PAD - 9) * 2, mvx)); }
	static int clampY(int mvy, int by, int h) { return Math.max(-(by + PAD - 8) * 2, Math.min((h - by - 16 + PAD - 9) * 2, mvy)); }

	// ------------------------------------------------------------------ transform (8x8 integer DCT)

	private static final int C1 = 4017, C2 = 3784, C3 = 3406, C5 = 2276, C6 = 1567, C7 = 799, C4 = 2896; // cos * 4096

	/** Forward: residual in b -> coefficients (8x the normalised DCT). */
	static void fdct(int[] b) {
		for (int i = 0; i < 64; i += 8) {
			int s07 = b[i] + b[i + 7], d07 = b[i] - b[i + 7], s16 = b[i + 1] + b[i + 6], d16 = b[i + 1] - b[i + 6];
			int s25 = b[i + 2] + b[i + 5], d25 = b[i + 2] - b[i + 5], s34 = b[i + 3] + b[i + 4], d34 = b[i + 3] - b[i + 4];
			int e0 = s07 + s34, e3 = s07 - s34, e1 = s16 + s25, e2 = s16 - s25;
			b[i] = (e0 + e1) * C4 >> 8;
			b[i + 4] = (e0 - e1) * C4 >> 8;
			b[i + 2] = e3 * C2 + e2 * C6 >> 8;
			b[i + 6] = e3 * C6 - e2 * C2 >> 8;
			b[i + 1] = d07 * C1 + d16 * C3 + d25 * C5 + d34 * C7 >> 8;
			b[i + 3] = d07 * C3 - d16 * C7 - d25 * C1 - d34 * C5 >> 8;
			b[i + 5] = d07 * C5 - d16 * C1 + d25 * C7 + d34 * C3 >> 8;
			b[i + 7] = d07 * C7 - d16 * C5 + d25 * C3 - d34 * C1 >> 8;
		}
		for (int i = 0; i < 8; i++) {
			int s07 = b[i] + b[i + 56], d07 = b[i] - b[i + 56], s16 = b[i + 8] + b[i + 48], d16 = b[i + 8] - b[i + 48];
			int s25 = b[i + 16] + b[i + 40], d25 = b[i + 16] - b[i + 40], s34 = b[i + 24] + b[i + 32], d34 = b[i + 24] - b[i + 32];
			int e0 = s07 + s34, e3 = s07 - s34, e1 = s16 + s25, e2 = s16 - s25;
			b[i] = (e0 + e1) * (C4 >> 2) + 4096 >> 13;
			b[i + 32] = (e0 - e1) * (C4 >> 2) + 4096 >> 13;
			b[i + 16] = e3 * (C2 >> 2) + e2 * (C6 >> 2) + 4096 >> 13;
			b[i + 48] = e3 * (C6 >> 2) - e2 * (C2 >> 2) + 4096 >> 13;
			b[i + 8] = d07 * (C1 >> 2) + d16 * (C3 >> 2) + d25 * (C5 >> 2) + d34 * (C7 >> 2) + 4096 >> 13;
			b[i + 24] = d07 * (C3 >> 2) - d16 * (C7 >> 2) - d25 * (C1 >> 2) - d34 * (C5 >> 2) + 4096 >> 13;
			b[i + 40] = d07 * (C5 >> 2) - d16 * (C1 >> 2) + d25 * (C7 >> 2) + d34 * (C3 >> 2) + 4096 >> 13;
			b[i + 56] = d07 * (C7 >> 2) - d16 * (C5 >> 2) + d25 * (C3 >> 2) - d34 * (C1 >> 2) + 4096 >> 13;
		}
	}

	/** Inverse of {@link #fdct}; adds the result to the prediction in p. */
	static void idctAdd(int[] b, byte[] p, int o, int s) {
		for (int i = 0; i < 8; i++) {
			int a0 = b[i], a4 = b[i + 32], a2 = b[i + 16], a6 = b[i + 48], a1 = b[i + 8], a3 = b[i + 24], a5 = b[i + 40], a7 = b[i + 56];
			if ((a1 | a2 | a3 | a4 | a5 | a6 | a7) == 0) {
				int v = a0 * C4 >> 8;
				b[i] = b[i + 8] = b[i + 16] = b[i + 24] = b[i + 32] = b[i + 40] = b[i + 48] = b[i + 56] = v;
				continue;
			}
			int e0 = (a0 + a4) * C4, e1 = (a0 - a4) * C4, e2 = a2 * C2 + a6 * C6, e3 = a2 * C6 - a6 * C2;
			int s0 = e0 + e2, s3 = e0 - e2, s1 = e1 + e3, s2 = e1 - e3;
			int t0 = a1 * C1 + a3 * C3 + a5 * C5 + a7 * C7, t1 = a1 * C3 - a3 * C7 - a5 * C1 - a7 * C5;
			int t2 = a1 * C5 - a3 * C1 + a5 * C7 + a7 * C3, t3 = a1 * C7 - a3 * C5 + a5 * C3 - a7 * C1;
			b[i] = s0 + t0 >> 8; b[i + 56] = s0 - t0 >> 8;
			b[i + 8] = s1 + t1 >> 8; b[i + 48] = s1 - t1 >> 8;
			b[i + 16] = s2 + t2 >> 8; b[i + 40] = s2 - t2 >> 8;
			b[i + 24] = s3 + t3 >> 8; b[i + 32] = s3 - t3 >> 8;
		}
		for (int i = 0; i < 64; i += 8, o += s) {
			int a0 = b[i], a4 = b[i + 4], a2 = b[i + 2], a6 = b[i + 6], a1 = b[i + 1], a3 = b[i + 3], a5 = b[i + 5], a7 = b[i + 7];
			int e0 = (a0 + a4) * (C4 >> 2) + (1 << 18), e1 = (a0 - a4) * (C4 >> 2) + (1 << 18), e2 = a2 * (C2 >> 2) + a6 * (C6 >> 2), e3 = a2 * (C6 >> 2) - a6 * (C2 >> 2);
			int s0 = e0 + e2, s3 = e0 - e2, s1 = e1 + e3, s2 = e1 - e3;
			int t0 = a1 * (C1 >> 2) + a3 * (C3 >> 2) + a5 * (C5 >> 2) + a7 * (C7 >> 2), t1 = a1 * (C3 >> 2) - a3 * (C7 >> 2) - a5 * (C1 >> 2) - a7 * (C5 >> 2);
			int t2 = a1 * (C5 >> 2) - a3 * (C1 >> 2) + a5 * (C7 >> 2) + a7 * (C3 >> 2), t3 = a1 * (C7 >> 2) - a3 * (C5 >> 2) + a5 * (C3 >> 2) - a7 * (C1 >> 2);
			p[o] = clip((p[o] & 255) + (s0 + t0 >> 19));
			p[o + 7] = clip((p[o + 7] & 255) + (s0 - t0 >> 19));
			p[o + 1] = clip((p[o + 1] & 255) + (s1 + t1 >> 19));
			p[o + 6] = clip((p[o + 6] & 255) + (s1 - t1 >> 19));
			p[o + 2] = clip((p[o + 2] & 255) + (s2 + t2 >> 19));
			p[o + 5] = clip((p[o + 5] & 255) + (s2 - t2 >> 19));
			p[o + 3] = clip((p[o + 3] & 255) + (s3 + t3 >> 19));
			p[o + 4] = clip((p[o + 4] & 255) + (s3 - t3 >> 19));
		}
	}

	static byte clip(int v) { return (byte) ((v & ~255) == 0 ? v : v < 0 ? 0 : 255); }

	static final int[] ZIG = {0, 1, 8, 16, 9, 2, 3, 10, 17, 24, 32, 25, 18, 11, 4, 5, 12, 19, 26, 33, 40, 48, 41, 34, 27, 20, 13, 6, 7, 14, 21, 28,
			35, 42, 49, 56, 57, 50, 43, 36, 29, 22, 15, 23, 30, 37, 44, 51, 58, 59, 52, 45, 38, 31, 39, 46, 53, 60, 61, 54, 47, 55, 62, 63};

	/** Step sizes for one quality (q 0 = nearly perfect ... 50 = rough), in zigzag order; coefficients are 8x scaled. */
	static int[] steps(int q, boolean chroma) {
		double base = 8 * 1.6 * Math.pow(2, q / 7.0);
		int[] s = new int[64];
		for (int i = 0; i < 64; i++) {
			int z = ZIG[i], fx = z & 7, fy = z >> 3;
			double k = i == 0 ? 0.8 : 1 + (fx + fy) * (chroma ? 0.09 : 0.055); // fine detail may be a bit rougher
			s[i] = Math.max(8, (int) Math.round(base * k * (chroma ? 1.1 : 1)));
		}
		return s;
	}

	// ------------------------------------------------------------------ smoothing block edges

	/** Softens steps between blocks where they come from rough compression, not from the picture. */
	static void deblock(Pic p, int q) {
		if (q < 8) return;
		int lim = 2 + q / 4, soft = 1 + q / 8;
		int rows = p.h / 16;
		parallel(rows, r -> {
			edgesV(p.y, p.y0 + r * 16 * p.ys, p.ys, p.w, 16, lim, soft);
			edgesV(p.u, p.c0 + r * 8 * p.cs, p.cs, p.w / 2, 8, lim, soft);
			edgesV(p.v, p.c0 + r * 8 * p.cs, p.cs, p.w / 2, 8, lim, soft);
		});
		parallel(rows, r -> {
			for (int e = r == 0 ? 8 : 0; e < 16; e += 8) edgeH(p.y, p.y0 + (r * 16 + e) * p.ys, p.ys, p.w, lim, soft);
			if (r > 0) {
				edgeH(p.u, p.c0 + r * 8 * p.cs, p.cs, p.w / 2, lim, soft);
				edgeH(p.v, p.c0 + r * 8 * p.cs, p.cs, p.w / 2, lim, soft);
			}
		});
	}

	private static void edgesV(byte[] p, int o, int s, int w, int h, int lim, int soft) {
		for (int r = 0; r < h; r++, o += s) for (int x = 8; x < w; x += 8) filter(p, o + x, 1, lim, soft);
	}

	private static void edgeH(byte[] p, int o, int s, int w, int lim, int soft) {
		for (int x = 0; x < w; x++) filter(p, o + x, s, lim, soft);
	}

	private static void filter(byte[] p, int o, int d, int lim, int soft) {
		int q0 = p[o] & 255, p0 = p[o - d] & 255, df = q0 - p0;
		if (df == 0 || df > lim * 2 || -df > lim * 2) return;
		int q1 = p[o + d] & 255, p1 = p[o - 2 * d] & 255;
		if (Math.abs(p1 - p0) > lim || Math.abs(q1 - q0) > lim) return;
		int c = (df * 4 + (p1 - q1) + 4) >> 3;
		if (c > soft) c = soft; else if (c < -soft) c = -soft;
		p[o - d] = clip(p0 + c);
		p[o] = clip(q0 - c);
	}

	// ------------------------------------------------------------------ range coder models

	/** The adaptive odds for one band; both sides keep them in step. */
	static final class Models {
		final short[] skip = fill(3), intra = fill(1), mvZero = fill(2), mvLen = fill(2 * 16), cbp = fill(6 * 2);
		final short[] sig = fill(2 * 3 * 64), last = fill(2 * 64), big = fill(2 * 6), len = fill(2 * 16);

		private static short[] fill(int n) { short[] s = new short[n]; java.util.Arrays.fill(s, (short) 1024); return s; }
	}

	/** Where a coefficient sits, for picking its odds: first few exactly, then in groups. */
	static final int[] ZONE = new int[64];
	static {
		for (int i = 0; i < 64; i++) ZONE[i] = i < 12 ? i : 12 + (i - 12) / 4;
	}
}
