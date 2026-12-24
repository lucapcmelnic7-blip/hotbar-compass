package dev.luca.deflink.ui;

/** The little calculator in the chat: "=12*64". */
final class Calc {
	private final String s;
	private int i;
	private Calc(String s) { this.s = s; }

	/** "768  (12 stacks)", or null if it isn't a sum. */
	static String answer(String t) {
		t = t.trim();
		if (t.length() < 3 || t.charAt(0) != '=') return null;
		try {
			Calc c = new Calc(t.substring(1).replace(" ", "").replace(',', '.').replace('x', '*').replace('×', '*').replace(':', '/').replace('÷', '/'));
			double v = c.sum();
			if (c.i < c.s.length() || Double.isNaN(v) || Double.isInfinite(v) || Math.abs(v) > 1e15) return null;
			if (!c.s.matches(".*\\d[-+*/^%].*")) return null; // just a number
			String n = v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(Math.round(v * 10_000) / 10_000.0);
			if (v == Math.rint(v) && v >= 64 && v < 1e9) {
				long a = (long) v;
				n += "  (" + a / 64 + (a < 128 ? " stack" : " stacks") + (a % 64 > 0 ? " + " + a % 64 : "") + ")";
			}
			return n;
		} catch (RuntimeException e) { return null; }
	}

	private boolean eat(char c) { if (i < s.length() && s.charAt(i) == c) { i++; return true; } return false; }

	private double sum() { double v = times(); while (true) if (eat('+')) v += times(); else if (eat('-')) v -= times(); else return v; }
	private double times() { double v = power(); while (true) if (eat('*')) v *= power(); else if (eat('/')) v /= power(); else if (eat('%')) v %= power(); else return v; }
	private double power() { double v = unit(); return eat('^') ? Math.pow(v, power()) : v; }
	private double unit() {
		if (eat('-')) return -unit();
		if (eat('(')) { double v = sum(); if (!eat(')')) throw new IllegalArgumentException(); return v; }
		int a = i;
		while (i < s.length() && (Character.isDigit(s.charAt(i)) || s.charAt(i) == '.')) i++;
		return Double.parseDouble(s.substring(a, i));
	}
}
