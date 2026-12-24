package dev.luca.deflink.team;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.luca.deflink.net.Wire;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Polls ("which base?") and events ("raid at 20:00", with who's coming and a reminder). */
public final class Polls {
	private Polls() {}

	/** When the event is, on my clock (0 = just a poll). */
	public static long at(Docs.Doc d) { long t = Wire.lng(d.d(), "at", 0); return t == 0 ? 0 : Docs.mine(t); }

	public static List<String> options(Docs.Doc d) {
		List<String> l = new ArrayList<>();
		if (d.d().has("opts")) for (JsonElement e : d.d().getAsJsonArray("opts")) l.add(e.getAsString());
		return l;
	}

	/** Who voted for each option. */
	public static List<List<String>> votes(Docs.Doc d) {
		List<List<String>> l = new ArrayList<>();
		for (String ignored : options(d)) l.add(new ArrayList<>());
		if (d.d().has("votes")) for (var e : d.d().getAsJsonObject("votes").entrySet()) {
			int o = e.getValue().getAsInt();
			if (o >= 0 && o < l.size()) l.get(o).add(e.getKey());
		}
		return l;
	}

	public static int myVote(Docs.Doc d) {
		return d.d().has("votes") ? Wire.num(d.d().getAsJsonObject("votes"), TeamStore.get().myUuid(), -1) : -1;
	}

	public static void create(String q, List<String> opts, long at) {
		JsonObject d = new JsonObject();
		d.addProperty("q", q.length() > 120 ? q.substring(0, 120) : q);
		JsonArray a = new JsonArray();
		if (at > 0) { for (String s : new String[]{"I'm in", "Maybe", "Can't"}) a.add(s); d.addProperty("at", at - System.currentTimeMillis() + Docs.now()); }
		else for (String s : opts) if (!s.isBlank() && a.size() < 6) a.add(s.trim().length() > 40 ? s.trim().substring(0, 40) : s.trim());
		if (a.size() < 2) { a = new JsonArray(); a.add("Yes"); a.add("No"); }
		d.add("opts", a);
		String id = Docs.newId();
		Docs.put("poll", id, d);
		JsonObject x = new JsonObject();
		x.addProperty("poll", id);
		TeamStore.get().sendChat("team", "poll", (at > 0 ? "Event: " : "Poll: ") + q + (at > 0 ? "  ·  " + when(at) : ""), x);
	}

	/** The poll a chat message is about, or null if it's gone. Messages from before 2.6 only have its text. */
	public static Docs.Doc of(TeamStore.ChatMsg c) {
		String id = Wire.str(c.raw, "poll", "");
		if (!id.isEmpty()) return Docs.get("poll", id);
		for (Docs.Doc d : Docs.of("poll")) if (d.by().equals(c.from) && c.text.startsWith((at(d) > 0 ? "Event: " : "Poll: ") + Wire.str(d.d(), "q", "?"))) return d;
		return null;
	}

	/** Still waiting for my answer. */
	public static int open() {
		int n = 0;
		long now = System.currentTimeMillis();
		for (Docs.Doc d : Docs.of("poll")) { long at = at(d); if (myVote(d) < 0 && (at > 0 ? at > now : now - Docs.mine(d.time()) < 3L * 86_400_000)) n++; }
		return n;
	}

	/** "20:00", "8pm", "in 30 min", "tomorrow 18:30" -> the time on my clock, 0 = not understood. */
	public static long parseTime(String s) {
		s = s.trim().toLowerCase(Locale.ROOT);
		if (s.isEmpty()) return 0;
		long now = System.currentTimeMillis();
		var in = java.util.regex.Pattern.compile("^(?:in\\s+)?(\\d{1,3})\\s*(m|min|mins|minutes?|h|hours?)$").matcher(s);
		if (in.find()) return now + Long.parseLong(in.group(1)) * (in.group(2).startsWith("h") ? 3_600_000L : 60_000L);
		boolean tomorrow = s.contains("tomorrow");
		var t = java.util.regex.Pattern.compile("(\\d{1,2})(?:[:.](\\d{2}))?\\s*(am|pm)?").matcher(s);
		if (!t.find()) return 0;
		int h = Integer.parseInt(t.group(1)), m = t.group(2) == null ? 0 : Integer.parseInt(t.group(2));
		if ("pm".equals(t.group(3)) && h < 12) h += 12;
		if ("am".equals(t.group(3)) && h == 12) h = 0;
		if (h > 23 || m > 59) return 0;
		LocalDateTime d = LocalDateTime.now().with(LocalTime.of(h, m));
		if (tomorrow || !d.isAfter(LocalDateTime.now())) d = d.plusDays(1);
		return d.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
	}

	public static String when(long at) {
		LocalDateTime d = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(at), ZoneId.systemDefault());
		String hm = d.format(DateTimeFormatter.ofPattern("HH:mm"));
		long days = java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(), d.toLocalDate());
		return days == 0 ? "today " + hm : days == 1 ? "tomorrow " + hm : days == -1 ? "yesterday " + hm : d.format(DateTimeFormatter.ofPattern("d MMM HH:mm", Locale.ENGLISH));
	}

	/** "in 2h 5m", "now", "over". */
	public static String until(long at) {
		long s = (at - System.currentTimeMillis()) / 1000;
		if (s < -3600) return "over";
		if (s <= 0) return "now";
		if (s < 60) return "in " + s + "s";
		long m = s / 60;
		return m < 60 ? "in " + m + " min" : m < 1440 ? "in " + m / 60 + "h " + m % 60 + "m" : "in " + m / 1440 + " days";
	}

	static void arrived(Docs.Doc d) {
		TeamStore ts = TeamStore.get();
		List<String> o = options(d);
		String q = Wire.str(d.d(), "q", "?");
		long at = at(d);
		if (Quiet.hours() || Status.quiet()) { Quiet.missed(); return; }
		if (!Quiet.fighting()) Warnings.playId("minecraft:block.note_block.chime");
		if (o.size() >= 2 && (at > 0 || o.size() == 2))
			ts.ask(at > 0 ? d.name() + ": " + q : d.name() + " asks: " + q, at > 0 ? when(at) + "  (" + until(at) + ")" : "You can change your answer in the chat.",
					at > 0 ? "minecraft:clock" : "minecraft:writable_book", o.get(0), at > 0 ? o.get(2) : o.get(1),
					() -> Docs.vote(d.id(), 0), () -> Docs.vote(d.id(), at > 0 ? 2 : 1));
		else ts.toast(d.name() + " asks: " + q, "Vote in the chat", "minecraft:writable_book", dev.luca.deflink.ui.Theme.ACC, null);
	}

	private static final Set<String> REMINDED = new HashSet<>();

	/** Reminders: 10 minutes before and when it starts, for everyone who didn't say no. */
	static void tick() {
		long now = System.currentTimeMillis();
		for (Docs.Doc d : Docs.of("poll")) {
			long at = at(d);
			if (at == 0 || now > at + 120_000 || myVote(d) == 2) continue;
			String q = Wire.str(d.d(), "q", "");
			if (now >= at && REMINDED.add(d.id() + "0")) {
				REMINDED.add(d.id() + "10");
				TeamStore.get().toast(q + " starts now", votes(d).get(0).size() + " coming", "minecraft:clock", 0xFFFFD24A, null);
				if (!Quiet.now()) Warnings.playId("minecraft:block.bell.use");
			} else if (now >= at - 600_000 && now < at && REMINDED.add(d.id() + "10")) {
				TeamStore.get().toast(q + " " + until(at), votes(d).get(0).size() + " coming", "minecraft:clock", 0xFFFFD24A, null);
				if (!Quiet.now()) Warnings.playId("minecraft:block.note_block.chime");
			}
		}
	}
}
