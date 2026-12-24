package dev.luca.deflink.team;

import dev.luca.deflink.config.Config;
import net.minecraft.client.MinecraftClient;

import java.time.LocalTime;

/**
 * Quiet hours: while you sleep nothing pops up or rings, while you fight the chat keeps still. What came in meanwhile is told
 * in one line afterwards. Warnings about teammates in danger always come through.
 */
public final class Quiet {
	private Quiet() {}

	private static int missed;
	private static boolean was;

	/** Between two times of the day, in half hours; may go over midnight. */
	static boolean between(int half, int from, int to) { return from == to ? false : from < to ? half >= from && half < to : half >= from || half < to; }

	/** The sleeping hours I set. */
	public static boolean hours() {
		Config c = Config.get();
		if (!c.quietHours) return false;
		LocalTime t = LocalTime.now();
		return between(t.getHour() * 2 + t.getMinute() / 30, c.quietFrom, c.quietTo);
	}

	/** In a real fight, or training. */
	public static boolean fighting() { return Config.get().quietFight && dev.luca.deflink.pvp.Fights.recording(); }

	/** No sounds and popups from the chat right now. */
	public static boolean now() { return hours() || fighting() || Status.quiet(); }

	/** Something came in while it was quiet. */
	static void missed() { missed++; }

	static void tick() {
		boolean q = now();
		if (was && !q && missed > 0 && MinecraftClient.getInstance().player != null) {
			TeamStore.get().toast(missed == 1 ? "1 new message" : missed + " new messages", "came in while it was quiet", "minecraft:writable_book", dev.luca.deflink.ui.Theme.ACC, null);
			missed = 0;
		}
		if (!q) missed = 0;
		was = q;
	}

	/** "23:30" for 47. */
	public static String clock(int half) { return half / 2 % 24 / 10 + "" + half / 2 % 24 % 10 + (half % 2 == 0 ? ":00" : ":30"); }

	/** For a button. */
	public static String summary() {
		Config c = Config.get();
		return c.quietHours ? clock(c.quietFrom) + " to " + clock(c.quietTo) : c.quietFight ? "in fights" : "off";
	}
}
