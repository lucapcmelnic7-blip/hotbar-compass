package dev.luca.deflink.util;

import dev.luca.deflink.DeflinkClient;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Runs a piece of Deflink so that a bug in it can't crash Minecraft.
 * The error is logged (at most once a minute per part) and the game carries on.
 * It also times every part, so a slow one shows up in the log and in /deflink perf.
 */
public final class Safe {
	private Safe() {}

	private static final Map<String, Long> lastLog = new ConcurrentHashMap<>();

	/** Per part: calls, total ns, worst ns (this 10 s window) and the last window's numbers for /deflink perf. */
	private static final class Stat {
		long calls, total, worst;
		long lastCalls, lastTotal, lastWorst;
	}

	private static final Map<String, Stat> STATS = new ConcurrentHashMap<>();
	private static long windowStart = System.currentTimeMillis();
	private static long lastSlowLog;

	public static void run(String part, Runnable r) {
		long t0 = System.nanoTime();
		try {
			r.run();
		} catch (Throwable t) {
			if (t instanceof VirtualMachineError vm) throw vm; // out of memory etc: nothing sane to do
			long now = System.currentTimeMillis();
			Long last = lastLog.get(part);
			if (last == null || now - last > 60_000) {
				lastLog.put(part, now);
				DeflinkClient.LOGGER.error("Deflink: error in {} (the game keeps running)", part, t);
			}
		} finally {
			long dt = System.nanoTime() - t0;
			Stat s = STATS.computeIfAbsent(part, k -> new Stat());
			s.calls++;
			s.total += dt;
			if (dt > s.worst) s.worst = dt;
			roll();
		}
	}

	private static void roll() {
		long now = System.currentTimeMillis();
		if (now - windowStart < 10_000) return;
		double secs = (now - windowStart) / 1000.0;
		windowStart = now;
		List<String> slow = new ArrayList<>();
		for (Map.Entry<String, Stat> e : STATS.entrySet()) {
			Stat s = e.getValue();
			double msPerSec = s.total / 1e6 / secs;
			if (msPerSec > 20 || s.worst > 50_000_000L)
				slow.add(String.format("%s %.1f ms/s (worst %.0f ms)", e.getKey(), msPerSec, s.worst / 1e6));
			s.lastCalls = s.calls; s.lastTotal = s.total; s.lastWorst = s.worst;
			s.calls = s.total = s.worst = 0;
		}
		if (!slow.isEmpty() && now - lastSlowLog > 60_000) {
			lastSlowLog = now;
			DeflinkClient.LOGGER.warn("Deflink is slow in: {}", String.join(", ", slow));
		}
	}

	/** The last 10 seconds, slowest first: "part: x ms/s, worst y ms". */
	public static List<String> report() {
		List<Map.Entry<String, Stat>> l = new ArrayList<>(STATS.entrySet());
		l.sort((a, b) -> Long.compare(b.getValue().lastTotal, a.getValue().lastTotal));
		List<String> out = new ArrayList<>();
		for (Map.Entry<String, Stat> e : l) {
			Stat s = e.getValue();
			if (s.lastCalls == 0) continue;
			out.add(String.format("%s: %.2f ms/s, worst %.1f ms", e.getKey(), s.lastTotal / 1e6 / 10.0, s.lastWorst / 1e6));
		}
		return out;
	}
}
