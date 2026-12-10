package dev.luca.deflink.util;

import dev.luca.deflink.DeflinkClient;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Runs a piece of Deflink so that a bug in it can't crash Minecraft.
 * The error is logged (at most once a minute per part) and the game carries on.
 */
public final class Safe {
	private Safe() {}

	private static final Map<String, Long> lastLog = new ConcurrentHashMap<>();

	public static void run(String part, Runnable r) {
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
		}
	}
}
