package dev.luca.deflink.video;

/** Adaptive binary range coder, reading side. Reading past the end gives zeros, never an exception. */
final class RangeIn {
	private final byte[] b;
	private int p;
	private final int end;
	private int range = -1, code;

	RangeIn(byte[] b, int from, int len) {
		this.b = b;
		this.p = from + 1;
		this.end = from + len;
		for (int i = 0; i < 4; i++) code = code << 8 | next();
	}

	private int next() { return p < end ? b[p++] & 0xFF : 0; }

	int bit(short[] m, int i) {
		int pr = m[i], bound = (range >>> 11) * pr, bit;
		if (Integer.compareUnsigned(code, bound) < 0) { range = bound; m[i] = (short) (pr + (2048 - pr >> 5)); bit = 0; }
		else { code -= bound; range -= bound; m[i] = (short) (pr - (pr >> 5)); bit = 1; }
		while ((range & 0xFF000000) == 0) { range <<= 8; code = code << 8 | next(); }
		return bit;
	}

	int raw(int bits) {
		int v = 0;
		while (--bits >= 0) {
			range >>>= 1;
			if (Integer.compareUnsigned(code, range) >= 0) { code -= range; v = v << 1 | 1; } else v <<= 1;
			while ((range & 0xFF000000) == 0) { range <<= 8; code = code << 8 | next(); }
		}
		return v;
	}

	int number(short[] m, int o, int max) {
		int len = 0;
		while (len < 20 && bit(m, o + Math.min(len, max - 1)) == 1) len++;
		return (1 << len | (len > 0 ? raw(len) : 0)) - 1;
	}
}
