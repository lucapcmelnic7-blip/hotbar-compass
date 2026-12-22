package dev.luca.deflink.video;

/** Packs pictures. Not thread-safe: one encoder per stream, one picture at a time. See {@link Codec}. */
public final class Encoder extends Codec {
	private Pic cur, ref, rec;
	private int[] mvx, mvy;             // this picture's motion, one per block (half pixels)
	private byte[] tiny, tinyRef;       // 1/16 size, to find big camera moves
	private int tw, th;
	private int frameNo;
	private int q = 22;
	private double debt;                // bits sent over (+) or under (-) the target
	private boolean wantKey = true;
	private int globalX, globalY;

	/** Bytes per second to aim for, and how rough it may get at most (0..50). */
	public volatile int targetBytes = 1_000_000;
	public volatile int fps = 30, bestQ = 12, worstQ = 40;

	/** The next picture stands on its own (someone new is watching, or lost track). */
	public void key() { wantKey = true; }
	public int quality() { return q; }

	/** argb: w*h pixels. w and h should be multiples of 2; the picture is extended to multiples of 16. */
	public byte[] encode(int[] argb, int w, int h) { return encode(argb, w, h, false, false); }

	/** @param abgr red and blue are swapped (as the graphics card gives them) @param upsideDown first row is the bottom one */
	public byte[] encode(int[] argb, int w, int h, boolean abgr, boolean upsideDown) {
		int pw = (w + 15) / 16 * 16, ph = (h + 15) / 16 * 16;
		if (cur == null || cur.w != pw || cur.h != ph) {
			cur = new Pic(pw, ph); ref = new Pic(pw, ph); rec = new Pic(pw, ph);
			mvx = new int[pw / 16 * (ph / 16)];
			mvy = new int[mvx.length];
			tw = pw / 16; th = ph / 16;
			tiny = new byte[tw * th + 8];
			tinyRef = new byte[tw * th + 8];
			wantKey = true;
		}
		toYuv(argb, w, h, abgr ? 0 : 16, upsideDown);
		shrink();
		boolean key = wantKey;
		wantKey = false;
		if (key) { java.util.Arrays.fill(mvx, 0); java.util.Arrays.fill(mvy, 0); globalX = globalY = 0; }
		else findCamera();
		int useQ = key ? Math.max(bestQ, Math.min(worstQ, q + 2)) : q;
		int rows = ph / 16, bands = (rows + BAND - 1) / BAND;
		byte[][] out = new byte[bands][];
		int[] sy = steps(useQ, false), sc = steps(useQ, true);
		parallel(bands, b -> out[b] = new Band(b * BAND, Math.min(rows, (b + 1) * BAND), key, sy, sc, useQ).run());
		deblock(rec, useQ);
		rec.pad();
		Pic t = ref; ref = rec; rec = t;
		byte[] tt = tinyRef; tinyRef = tiny; tiny = tt;
		// file it: type, size, quality, number, then every band with its length
		int size = 14;
		for (byte[] o : out) size += 4 + o.length;
		java.nio.ByteBuffer bb = java.nio.ByteBuffer.allocate(size);
		bb.put((byte) (key ? 'K' : 'P')).put((byte) 1).putShort((short) w).putShort((short) h).put((byte) useQ).put((byte) bands).putInt(frameNo++).putShort((short) 0);
		for (byte[] o : out) bb.putInt(o.length).put(o);
		steer(size, key);
		return bb.array();
	}

	/** Picks the quality for the next picture from how big this one came out. */
	private void steer(int size, boolean key) {
		double per = targetBytes / (double) Math.max(1, fps);
		if (key) { debt = Math.min(per * 4, size - per); return; } // a full picture is allowed to be big; pay it back slowly
		debt = Math.max(-per * 6, Math.min(per * 12, debt * 0.97 + size - per));
		double aim = Math.max(per * 0.35, per - debt / 10);
		double ratio = size / aim;
		int step = ratio > 2.5 ? 4 : ratio > 1.5 ? 2 : ratio > 1.08 ? 1 : ratio < 0.5 ? -2 : ratio < 0.85 ? -1 : 0;
		q = Math.max(bestQ, Math.min(worstQ, q + step));
	}

	private void toYuv(int[] argb, int w, int h, int rs0, boolean flip) {
		int bs0 = 16 - rs0;
		int pw = cur.w, ph = cur.h;
		byte[] y = cur.y, u = cur.u, v = cur.v;
		parallel(ph / 16, br -> {
			for (int r = br * 16; r < br * 16 + 16; r += 2) {
				int l0 = Math.min(r, h - 1), l1 = Math.min(r + 1, h - 1);
				int r0 = (flip ? h - 1 - l0 : l0) * w, r1 = (flip ? h - 1 - l1 : l1) * w;
				int o0 = cur.y0 + r * cur.ys, o1 = o0 + cur.ys, c = cur.c0 + r / 2 * cur.cs;
				for (int x = 0; x < pw; x += 2, c++) {
					int xa = Math.min(x, w - 1), xb = Math.min(x + 1, w - 1);
					int a = argb[r0 + xa], b = argb[r0 + xb], d = argb[r1 + xa], e = argb[r1 + xb];
					y[o0 + x] = luma(a, rs0, bs0); y[o0 + x + 1] = luma(b, rs0, bs0); y[o1 + x] = luma(d, rs0, bs0); y[o1 + x + 1] = luma(e, rs0, bs0);
					int rs = (a >> rs0 & 255) + (b >> rs0 & 255) + (d >> rs0 & 255) + (e >> rs0 & 255);
					int gs = (a >> 8 & 255) + (b >> 8 & 255) + (d >> 8 & 255) + (e >> 8 & 255);
					int bs = (a >> bs0 & 255) + (b >> bs0 & 255) + (d >> bs0 & 255) + (e >> bs0 & 255);
					u[c] = clip((-11059 * rs - 21709 * gs + 32768 * bs + (1 << 17) >> 18) + 128);
					v[c] = clip((32768 * rs - 27439 * gs - 5329 * bs + (1 << 17) >> 18) + 128);
				}
			}
		});
	}

	private static byte luma(int c, int r, int b) { return (byte) (19595 * (c >> r & 255) + 38470 * (c >> 8 & 255) + 7471 * (c >> b & 255) + 32768 >> 16); }

	private void shrink() {
		for (int by = 0, i = 0; by < th; by++) for (int bx = 0; bx < tw; bx++, i++) {
			int o = cur.y0 + by * 16 * cur.ys + bx * 16, s = 0;
			for (int r = 2; r < 16; r += 4) for (int c = 2; c < 16; c += 4) s += cur.y[o + r * cur.ys + c] & 255;
			tiny[i] = (byte) (s >> 4);
		}
	}

	/** When you turn, the whole picture slides: find by how much, on the tiny copy. */
	private void findCamera() {
		int best = Integer.MAX_VALUE, bx = 0, by = 0;
		for (int dy = -7; dy <= 7; dy++) for (int dx = -14; dx <= 14; dx++) {
			if (Math.abs(dx) >= tw - 4 || Math.abs(dy) >= th - 4) continue;
			int s = 0, n = 0;
			int x0 = Math.max(0, -dx), x1 = Math.min(tw, tw - dx), y0 = Math.max(0, -dy), y1 = Math.min(th, th - dy);
			for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x += 1) s += Math.abs((tiny[y * tw + x] & 255) - (tinyRef[(y + dy) * tw + x + dx] & 255));
			n = (y1 - y0) * (x1 - x0);
			int cost = (int) (s * 256L / n) + (Math.abs(dx) + Math.abs(dy)) * 6;
			if (cost < best) { best = cost; bx = dx; by = dy; }
		}
		globalX = bx * 32;
		globalY = by * 32;
	}

	/** Sum of differences of two 16x16 blocks, 8 pixels at a time; stops early when it can't win any more. */
	private static int sad(byte[] a, int ao, int as, byte[] b, int bo, int bs, int stop) {
		int sum = 0;
		for (int q = 0; q < 2; q++) {
			long acc = 0;
			for (int r = 0; r < 8; r++, ao += as, bo += bs) acc += diff((long) LONG.get(a, ao), (long) LONG.get(b, bo)) + diff((long) LONG.get(a, ao + 8), (long) LONG.get(b, bo + 8));
			sum += (int) (acc * 0x0001000100010001L >>> 48);
			if (sum >= stop) return sum;
		}
		return sum;
	}

	private static final long LO = 0x00FF00FF00FF00FFL, HI = 0x0100010001000100L, ONE = 0x0001000100010001L;

	private static long diff(long x, long y) { return half(x & LO, y & LO) + half(x >>> 8 & LO, y >>> 8 & LO); }

	private static long half(long x, long y) {
		long d = (x | HI) - y, neg = ONE - (d >>> 8 & ONE);
		return ((d & LO) ^ (neg << 8) - neg) + neg;
	}

	/** One band of the picture: a few rows of blocks, packed on one core. */
	private final class Band {
		final int from, to;
		final boolean key;
		final int[] sy, sc;
		final int lambda;
		final RangeOut out = new RangeOut();
		final Models m = new Models();
		final int[] b = new int[64], lv = new int[64];
		final int[][] levels = new int[6][64];
		final int[] lastAt = new int[6];
		final byte[] half = new byte[256 + 8];
		final int bw = cur.w / 16;
		int bestX, bestY, bestCost;

		Band(int from, int to, boolean key, int[] sy, int[] sc, int q) {
			this.from = from; this.to = to; this.key = key; this.sy = sy; this.sc = sc;
			this.lambda = Math.max(2, sy[1] / 12);
		}

		byte[] run() {
			for (int by = from; by < to; by++) {
				boolean leftSkip = false;
				for (int bx = 0; bx < bw; bx++) leftSkip = block(bx, by, leftSkip);
			}
			return out.finish();
		}

		private void tryAt(int yo, int x, int y, int mx, int my, int px, int py) {
			mx = clampX(mx, x, cur.w) & ~1; my = clampY(my, y, cur.h) & ~1;
			if (mx == bestX && my == bestY) return;
			int c = lambda * (bits(mx - px) + bits(my - py));
			if (c >= bestCost) return;
			c += sad(cur.y, yo, cur.ys, ref.y, ref.y0 + (y + (my >> 1)) * ref.ys + x + (mx >> 1), ref.ys, bestCost - c);
			if (c < bestCost) { bestCost = c; bestX = mx; bestY = my; }
		}

		private int bits(int v) { return v == 0 ? 1 : 3 + 2 * (31 - Integer.numberOfLeadingZeros(Math.abs(v))); }

		private boolean block(int bx, int by, boolean leftSkip) {
			int x = bx * 16, y = by * 16, i = by * bw + bx;
			int yo = cur.y0 + y * cur.ys + x, co = cur.c0 + y / 2 * cur.cs + x / 2;
			boolean top = by > from;
			int px = 0, py = 0;
			boolean intra = key;
			if (!key) {
				// the best guess of this block's motion: like its neighbours
				int lx = bx > 0 ? mvx[i - 1] : 0, ly = bx > 0 ? mvy[i - 1] : 0;
				if (top) {
					int ux = mvx[i - bw], uy = mvy[i - bw], rx = bx + 1 < bw ? mvx[i - bw + 1] : 0, ry = bx + 1 < bw ? mvy[i - bw + 1] : 0;
					px = med(lx, ux, rx); py = med(ly, uy, ry);
				} else { px = lx; py = ly; }
				px = clampX(px, x, cur.w); py = clampY(py, y, cur.h);
				int oldX = mvx[i], oldY = mvy[i];
				bestX = bestY = Integer.MIN_VALUE; bestCost = Integer.MAX_VALUE;
				tryAt(yo, x, y, px, py, px, py);
				tryAt(yo, x, y, 0, 0, px, py);
				tryAt(yo, x, y, lx, ly, px, py);
				if (top) tryAt(yo, x, y, mvx[i - bw], mvy[i - bw], px, py);
				tryAt(yo, x, y, oldX, oldY, px, py);
				if (globalX != 0 || globalY != 0) tryAt(yo, x, y, globalX, globalY, px, py);
				if (bestCost > 700) {
					// look around in smaller and smaller steps
					for (int st = bestCost > 2600 ? 16 : 4; st >= 2; st >>= 1) {
						for (int k = 0; k < 6; k++) {
							int cx = bestX, cy = bestY;
							tryAt(yo, x, y, cx - st, cy, px, py); tryAt(yo, x, y, cx + st, cy, px, py);
							tryAt(yo, x, y, cx, cy - st, px, py); tryAt(yo, x, y, cx, cy + st, px, py);
							if (st >= 8) {
								tryAt(yo, x, y, cx - st, cy - st, px, py); tryAt(yo, x, y, cx + st, cy + st, px, py);
								tryAt(yo, x, y, cx + st, cy - st, px, py); tryAt(yo, x, y, cx - st, cy + st, px, py);
							}
							if (cx == bestX && cy == bestY) break;
						}
					}
				}
				// half a pixel further?
				if (bestCost > 350) {
					int cx = bestX, cy = bestY, fx = cx, fy = cy;
					for (int k = 0; k < 8; k++) {
						int hx = clampX(cx + DX[k], x, cur.w), hy = clampY(cy + DY[k], y, cur.h);
						predict(ref.y, ref.ys, ref.y0 + y * ref.ys + x, hx, hy, half, 0, 16, 16);
						int c = lambda * (bits(hx - px) + bits(hy - py));
						if (c >= bestCost) continue;
						c += sad(cur.y, yo, cur.ys, half, 0, 16, bestCost - c);
						if (c < bestCost) { bestCost = c; fx = hx; fy = hy; }
					}
					bestX = fx; bestY = fy;
				}
				if (bestCost > 3000 && flat(yo) * 5 < bestCost * 4) intra = true;
			}
			int ryo = rec.y0 + y * rec.ys + x, rco = rec.c0 + y / 2 * rec.cs + x / 2;
			if (!intra) {
				predict(ref.y, ref.ys, ref.y0 + y * ref.ys + x, bestX, bestY, rec.y, ryo, rec.ys, 16);
				predict(ref.u, ref.cs, ref.c0 + y / 2 * ref.cs + x / 2, bestX >> 1, bestY >> 1, rec.u, rco, rec.cs, 8);
				predict(ref.v, ref.cs, ref.c0 + y / 2 * ref.cs + x / 2, bestX >> 1, bestY >> 1, rec.v, rco, rec.cs, 8);
				int cbp = 0;
				for (int k = 0; k < 4; k++) {
					int d = (k & 1) * 8, e = (k >> 1) * 8;
					if (quant(cur.y, yo + e * cur.ys + d, cur.ys, rec.y, ryo + e * rec.ys + d, rec.ys, sy, k, false)) cbp |= 1 << k;
				}
				if (quant(cur.u, co, cur.cs, rec.u, rco, rec.cs, sc, 4, false)) cbp |= 16;
				if (quant(cur.v, co, cur.cs, rec.v, rco, rec.cs, sc, 5, false)) cbp |= 32;
				int sctx = (leftSkip ? 1 : 0) + (top && skipped[i - bw] ? 1 : 0);
				boolean skip = cbp == 0 && bestX == px && bestY == py;
				out.bit(m.skip, sctx, skip ? 1 : 0);
				skipped[i] = skip;
				mvx[i] = bestX; mvy[i] = bestY;
				if (skip) return true;
				out.bit(m.intra, 0, 0);
				motion(bestX - px, 0);
				motion(bestY - py, 1);
				for (int k = 0; k < 6; k++) out.bit(m.cbp, k * 2, cbp >> k & 1);
				for (int k = 0; k < 6; k++) if ((cbp >> k & 1) != 0) {
					coeffs(levels[k], lastAt[k], k < 4 ? 0 : 1);
					add(levels[k], lastAt[k], k < 4 ? sy : sc, k, ryo, rco);
				}
				return false;
			}
			if (!key) {
				out.bit(m.skip, (leftSkip ? 1 : 0) + (top && skipped[i - bw] ? 1 : 0), 0);
				skipped[i] = false;
				out.bit(m.intra, 0, 1);
			}
			mvx[i] = mvy[i] = 0;
			for (int k = 0; k < 6; k++) {
				byte[] src = k < 4 ? cur.y : k == 4 ? cur.u : cur.v, dst = k < 4 ? rec.y : k == 4 ? rec.u : rec.v;
				int ss = k < 4 ? cur.ys : cur.cs, d = k < 4 ? (k & 1) * 8 + (k >> 1) * 8 * ss : 0;
				int so = (k < 4 ? yo : co) + d, o = (k < 4 ? ryo : rco) + d;
				fillIntra(dst, o, ss, k < 4 ? x + (k & 1) * 8 : x / 2, k < 4 ? (k >> 1) == 1 || top : top);
				boolean any = quant(src, so, ss, dst, o, ss, k < 4 ? sy : sc, k, true);
				out.bit(m.cbp, k * 2 + 1, any ? 1 : 0);
				if (!any) continue;
				coeffs(levels[k], lastAt[k], k < 4 ? 0 : 1);
				add(levels[k], lastAt[k], k < 4 ? sy : sc, k, ryo, rco);
			}
			return false;
		}

		/** How flat the block is: high = better guessed from the last picture than drawn anew. */
		private int flat(int o) {
			int s = 0;
			for (int r = 0; r < 16; r += 1) for (int c = 0; c < 16; c += 2) s += cur.y[o + r * cur.ys + c] & 255;
			int mean = s >> 7, d = 0;
			for (int r = 0; r < 16; r += 1) for (int c = 0; c < 16; c += 2) d += Math.abs((cur.y[o + r * cur.ys + c] & 255) - mean);
			return d * 2;
		}

		private void add(int[] lev, int last, int[] st, int k, int ryo, int rco) {
			java.util.Arrays.fill(b, 0);
			for (int n = 0; n <= last; n++) b[ZIG[n]] = lev[n] * st[n];
			if (k < 4) idctAdd(b, rec.y, ryo + (k & 1) * 8 + (k >> 1) * 8 * rec.ys, rec.ys);
			else idctAdd(b, k == 4 ? rec.u : rec.v, rco, rec.cs);
		}

		/** Residual -> levels[k]. False = nothing worth sending. */
		private boolean quant(byte[] src, int so, int ss, byte[] pred, int po, int ps, int[] st, int k, boolean in) {
			int any = 0;
			for (int r = 0, n = 0; r < 8; r++, so += ss, po += ps) for (int c = 0; c < 8; c++, n++) {
				int d = (src[so + c] & 255) - (pred[po + c] & 255);
				b[n] = d;
				any += d < 0 ? -d : d;
			}
			if (any < st[1] >> 2) return false;
			fdct(b);
			int[] lev = levels[k];
			int last = -1, weight = 0;
			for (int n = 0; n < 64; n++) {
				int v = b[ZIG[n]], s = st[n], a = v < 0 ? -v : v;
				int l = (a + (n == 0 ? s / 2 : in ? s * 3 / 8 : s * 5 / 16)) / s;
				lev[n] = v < 0 ? -l : l;
				if (l != 0) { last = n; weight += l > 1 ? 9 : n < 6 ? 4 : 2; }
			}
			lastAt[k] = last;
			return last >= 0 && (in || weight >= 4); // a lone speck costs more than it shows
		}

		private void motion(int d, int axis) {
			out.bit(m.mvZero, axis, d == 0 ? 0 : 1);
			if (d == 0) return;
			out.raw(d < 0 ? 1 : 0, 1);
			out.number(m.mvLen, axis * 16, 16, Math.abs(d) - 1);
		}

		private void coeffs(int[] lev, int last, int pl) {
			int near = 0; // how lively the last coefficients were
			for (int n = 0; n <= last; n++) {
				int l = lev[n], z = ZONE[n];
				if (n == 63) { value(l, pl, near); break; }
				if (l == 0) { out.bit(m.sig, (pl * 3 + near) * 64 + z, 0); near = near > 0 ? near - 1 : 0; continue; }
				out.bit(m.sig, (pl * 3 + near) * 64 + z, 1);
				value(l, pl, near);
				near = Math.abs(l) > 1 ? 2 : Math.max(1, near);
				out.bit(m.last, pl * 64 + z, n == last ? 1 : 0);
			}
		}

		private void value(int l, int pl, int near) {
			int a = Math.abs(l);
			// at the very last position a zero can't be skipped, so it is written as such
			out.bit(m.big, pl * 6 + near, a > 1 ? 1 : 0);
			if (a > 1) out.number(m.len, pl * 16, 16, a - 2);
			else if (a == 0) throw new IllegalStateException();
			out.raw(l < 0 ? 1 : 0, 1);
		}
	}

	private static final int[] DX = {-1, 0, 1, -1, 1, -1, 0, 1}, DY = {-1, -1, -1, 0, 0, 1, 1, 1};

	private boolean[] skipped = new boolean[512 * 512];

	static int med(int a, int b, int c) { return Math.max(Math.min(a, b), Math.min(Math.max(a, b), c)); }

	/** A block with no last picture to go by: starts from the average of the pixels above and to the left. */
	static void fillIntra(byte[] p, int o, int s, int x, boolean top) {
		int sum = 0, n = 0;
		if (x > 0) { for (int r = 0; r < 8; r++) sum += p[o + r * s - 1] & 255; n += 8; }
		if (top) { for (int c = 0; c < 8; c++) sum += p[o - s + c] & 255; n += 8; }
		byte v = (byte) (n == 0 ? 128 : (sum + n / 2) / n);
		for (int r = 0; r < 8; r++) java.util.Arrays.fill(p, o + r * s, o + r * s + 8, v);
	}
}
