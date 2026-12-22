package dev.luca.deflink.video;

/** Adaptive binary range coder, writing side (the scheme LZMA uses). */
final class RangeOut {
	private byte[] buf = new byte[4096];
	private int n;
	private long low;
	private int range = -1;
	private int cache;
	private long pend = 1;

	private void put(int b) {
		if (n == buf.length) buf = java.util.Arrays.copyOf(buf, n * 2);
		buf[n++] = (byte) b;
	}

	private void shift() {
		if (low < 0xFF000000L || low > 0xFFFFFFFFL) {
			int carry = (int) (low >>> 32), c = cache;
			do { put(c + carry); c = 0xFF; } while (--pend != 0);
			cache = (int) (low >>> 24) & 0xFF;
		}
		pend++;
		low = (low & 0x00FFFFFFL) << 8;
	}

	void bit(short[] m, int i, int bit) {
		int p = m[i], bound = (range >>> 11) * p;
		if (bit == 0) { range = bound; m[i] = (short) (p + (2048 - p >> 5)); }
		else { low += bound & 0xFFFFFFFFL; range -= bound; m[i] = (short) (p - (p >> 5)); }
		while ((range & 0xFF000000) == 0) { range <<= 8; shift(); }
	}

	void raw(int v, int bits) {
		while (--bits >= 0) {
			range >>>= 1;
			if ((v >>> bits & 1) != 0) low += range & 0xFFFFFFFFL;
			while ((range & 0xFF000000) == 0) { range <<= 8; shift(); }
		}
	}

	/** v >= 0: length in adaptive unary, then the rest as plain bits. */
	void number(short[] m, int o, int max, int v) {
		v++;
		int len = 31 - Integer.numberOfLeadingZeros(v);
		for (int i = 0; i < len; i++) bit(m, o + Math.min(i, max - 1), 1);
		bit(m, o + Math.min(len, max - 1), 0);
		if (len > 0) raw(v & (1 << len) - 1, len);
	}

	byte[] finish() {
		for (int i = 0; i < 5; i++) shift();
		return java.util.Arrays.copyOf(buf, n);
	}
}
