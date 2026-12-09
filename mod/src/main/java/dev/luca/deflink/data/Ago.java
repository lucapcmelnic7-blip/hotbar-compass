package dev.luca.deflink.data;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

public final class Ago {
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM HH:mm");

	private Ago() {}

	public static String of(long ts) {
		long s = Math.max(0, (System.currentTimeMillis() - ts) / 1000);
		if (s < 60) return "just now";
		if (s < 3600) return (s / 60) + "m ago";
		if (s < 86400) return (s / 3600) + "h ago";
		return (s / 86400) + "d ago";
	}

	/** "14:05" for today, "3 Dec 14:05" for older messages. */
	public static String clock(long ts) {
		var zone = ZoneId.systemDefault();
		var t = Instant.ofEpochMilli(ts).atZone(zone);
		return t.toLocalDate().equals(LocalDate.now(zone)) ? TIME.format(t) : DATE.format(t);
	}
}
