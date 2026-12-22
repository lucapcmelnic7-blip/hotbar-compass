package dev.luca.deflink.video;

import java.nio.ByteBuffer;

/** Unpacks pictures made by {@link Encoder}. One decoder per stream. */
public final class Decoder extends Codec {
	private Pic ref, rec;
	private int[] mvx, mvy;
	private boolean[] skipped;
	private int next = -1;
	public int width, height;

	/** @return true if the picture was unpacked; false = we lost track, ask the sender for a full picture. */
	public boolean decode(byte[] d) {
		if (d.length < 14 || d[1] != 1 || d[0] != 'K' && d[0] != 'P') return false;
		ByteBuffer bb = ByteBuffer.wrap(d);
		boolean key = bb.get() == 'K';
		bb.get();
		int w = bb.getShort() & 0xFFFF, h = bb.getShort() & 0xFFFF, q = bb.get() & 0xFF, bands = bb.get() & 0xFF, no = bb.getInt();
		bb.getShort();
		if (w < 16 || h < 16 || w > 4096 || h > 2304 || q > 60) return false;
		int pw = (w + 15) / 16 * 16, ph = (h + 15) / 16 * 16, rows = ph / 16;
		if (bands != (rows + BAND - 1) / BAND) return false;
		if (!key && (ref == null || no != next || ref.w != pw || ref.h != ph)) return false;
		if (ref == null || ref.w != pw || ref.h != ph) {
			ref = new Pic(pw, ph); rec = new Pic(pw, ph);
			mvx = new int[pw / 16 * rows]; mvy = new int[mvx.length]; skipped = new boolean[mvx.length];
		}
		int[] at = new int[bands], len = new int[bands];
		for (int i = 0; i < bands; i++) {
			if (bb.remaining() < 4) return false;
			len[i] = bb.getInt();
			at[i] = bb.position();
			if (len[i] < 0 || len[i] > bb.remaining()) return false;
			bb.position(at[i] + len[i]);
		}
		int[] sy = steps(q, false), sc = steps(q, true);
		try {
			parallel(bands, b -> new Band(b * BAND, Math.min(rows, (b + 1) * BAND), key, sy, sc, new RangeIn(d, at[b], len[b])).run());
		} catch (RuntimeException e) {
			next = -1;
			return false;
		}
		deblock(rec, q);
		rec.pad();
		Pic t = ref; ref = rec; rec = t;
		width = w; height = h;
		next = no + 1;
		return true;
	}

	/** The current picture as ABGR pixels (what Minecraft's images use), w*h, written into out. */
	public void toAbgr(int[] out) {
		int w = width, h = height;
		Pic p = ref;
		parallel((h + 15) / 16, br -> {
			for (int r = br * 16; r < Math.min(h, br * 16 + 16); r++) {
				int yo = p.y0 + r * p.ys, co = p.c0 + r / 2 * p.cs, o = r * w;
				for (int x = 0; x < w; x++) {
					int y = (p.y[yo + x] & 255) << 16, u = (p.u[co + (x >> 1)] & 255) - 128, v = (p.v[co + (x >> 1)] & 255) - 128;
					int rr = y + 91881 * v + 32768 >> 16, g = y - 22554 * u - 46802 * v + 32768 >> 16, b = y + 116130 * u + 32768 >> 16;
					rr = (rr & ~255) == 0 ? rr : rr < 0 ? 0 : 255;
					g = (g & ~255) == 0 ? g : g < 0 ? 0 : 255;
					b = (b & ~255) == 0 ? b : b < 0 ? 0 : 255;
					out[o + x] = 0xFF000000 | b << 16 | g << 8 | rr;
				}
			}
		});
	}

	private final class Band {
		final int from, to;
		final boolean key;
		final int[] sy, sc;
		final RangeIn in;
		final Models m = new Models();
		final int[] b = new int[64];
		final int bw = ref.w / 16;

		Band(int from, int to, boolean key, int[] sy, int[] sc, RangeIn in) {
			this.from = from; this.to = to; this.key = key; this.sy = sy; this.sc = sc; this.in = in;
		}

		void run() {
			for (int by = from; by < to; by++) {
				boolean left = false;
				for (int bx = 0; bx < bw; bx++) left = block(bx, by, left);
			}
		}

		private boolean block(int bx, int by, boolean leftSkip) {
			int x = bx * 16, y = by * 16, i = by * bw + bx;
			boolean top = by > from;
			int ryo = rec.y0 + y * rec.ys + x, rco = rec.c0 + y / 2 * rec.cs + x / 2;
			if (!key) {
				int lx = bx > 0 ? mvx[i - 1] : 0, ly = bx > 0 ? mvy[i - 1] : 0, px = lx, py = ly;
				if (top) {
					px = Encoder.med(lx, mvx[i - bw], bx + 1 < bw ? mvx[i - bw + 1] : 0);
					py = Encoder.med(ly, mvy[i - bw], bx + 1 < bw ? mvy[i - bw + 1] : 0);
				}
				px = clampX(px, x, ref.w); py = clampY(py, y, ref.h);
				boolean skip = in.bit(m.skip, (leftSkip ? 1 : 0) + (top && skipped[i - bw] ? 1 : 0)) == 1;
				skipped[i] = skip;
				if (skip || in.bit(m.intra, 0) == 0) {
					int mx = px, my = py;
					if (!skip) { mx += motion(0); my += motion(1); }
					mx = clampX(mx, x, ref.w); my = clampY(my, y, ref.h);
					mvx[i] = mx; mvy[i] = my;
					predict(ref.y, ref.ys, ref.y0 + y * ref.ys + x, mx, my, rec.y, ryo, rec.ys, 16);
					predict(ref.u, ref.cs, ref.c0 + y / 2 * ref.cs + x / 2, mx >> 1, my >> 1, rec.u, rco, rec.cs, 8);
					predict(ref.v, ref.cs, ref.c0 + y / 2 * ref.cs + x / 2, mx >> 1, my >> 1, rec.v, rco, rec.cs, 8);
					if (skip) return true;
					int cbp = 0;
					for (int k = 0; k < 6; k++) cbp |= in.bit(m.cbp, k * 2) << k;
					for (int k = 0; k < 6; k++) if ((cbp >> k & 1) != 0) residual(k, ryo, rco);
					return false;
				}
			}
			mvx[i] = mvy[i] = 0;
			for (int k = 0; k < 6; k++) {
				if (k < 4) Encoder.fillIntra(rec.y, ryo + (k & 1) * 8 + (k >> 1) * 8 * rec.ys, rec.ys, x + (k & 1) * 8, (k >> 1) == 1 || top);
				else Encoder.fillIntra(k == 4 ? rec.u : rec.v, rco, rec.cs, x / 2, top);
				if (in.bit(m.cbp, k * 2 + 1) == 1) residual(k, ryo, rco);
			}
			return false;
		}

		private int motion(int axis) {
			if (in.bit(m.mvZero, axis) == 0) return 0;
			int neg = in.raw(1), v = Math.min(8192, in.number(m.mvLen, axis * 16, 16)) + 1;
			return neg == 1 ? -v : v;
		}

		private void residual(int k, int ryo, int rco) {
			int pl = k < 4 ? 0 : 1, near = 0;
			int[] st = pl == 0 ? sy : sc;
			java.util.Arrays.fill(b, 0);
			for (int n = 0; n < 64; n++) {
				int z = ZONE[n];
				if (n < 63 && in.bit(m.sig, (pl * 3 + near) * 64 + z) == 0) { near = near > 0 ? near - 1 : 0; continue; }
				int a = in.bit(m.big, pl * 6 + near) == 1 ? Math.min(4000, in.number(m.len, pl * 16, 16)) + 2 : 1;
				b[ZIG[n]] = (in.raw(1) == 1 ? -a : a) * st[n];
				near = a > 1 ? 2 : Math.max(1, near);
				if (n == 63 || in.bit(m.last, pl * 64 + z) == 1) break;
			}
			if (k < 4) idctAdd(b, rec.y, ryo + (k & 1) * 8 + (k >> 1) * 8 * rec.ys, rec.ys);
			else idctAdd(b, k == 4 ? rec.u : rec.v, rco, rec.cs);
		}
	}
}
