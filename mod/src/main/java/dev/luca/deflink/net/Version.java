package dev.luca.deflink.net;

import java.nio.file.Path;

/** This Deflink: its version and jar file (set when the game starts; tests leave the defaults). */
public final class Version {
	private Version() {}

	public static volatile String value = "dev";
	/** The jar we're running from, or null (development). */
	public static volatile Path jar;

	/**
	 * Whether a new version may come straight from the host's PC. Only in the build passed around between friends: in the one
	 * for everybody, the host can be a stranger, and nobody should be able to hand you a mod file.
	 */
	public static volatile boolean hostUpdates;
	/** Where the mod can be downloaded, or "". */
	public static volatile String page = "";

	/** Is a newer than b? Compares numbers piece by piece ("2.10.0" > "2.9.3"). */
	public static boolean newer(String a, String b) {
		String[] x = a.split("[^0-9]+"), y = b.split("[^0-9]+");
		for (int i = 0; i < Math.max(x.length, y.length); i++) {
			int p = i < x.length && !x[i].isEmpty() ? num(x[i]) : 0, q = i < y.length && !y[i].isEmpty() ? num(y[i]) : 0;
			if (p != q) return p > q;
		}
		return false;
	}

	private static int num(String s) {
		try { return Integer.parseInt(s.length() > 8 ? s.substring(0, 8) : s); } catch (Exception e) { return 0; }
	}
}
