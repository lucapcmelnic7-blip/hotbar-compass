package dev.luca.deflink.pvp.train;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** The bots: invented characters, each with a playstyle, a skin and habits of its own. */
public enum Cast {
	EMBER("Ember", Play.RUSHER, 0xFFFF7A3D, "Runs in before the countdown is over. Loves crit chains.", "CRITS", "CRITS", "WIND_BURST"),
	BRUTUS("Brutus", Play.RUSHER, 0xFFC8463C, "Big swings, no patience. Trades hits and thinks that's fair.", "RUSH", "TRADE", "BAIT"),
	SABLE("Sable", Play.COUNTER, 0xFF8A7BE8, "Says nothing, waits, and hits right after you.", "SELECT", "SELECT", "GUARD"),
	QUILL("Quill", Play.COUNTER, 0xFF5AB0C8, "Lets you hit first on purpose. Then comes the p-crit.", "TRADE", "SELECT", "GUARD"),
	WREN("Wren", Play.SPACER, 0xFF7CC66A, "Light feet. You swing, and it isn't there any more.", "SPACE", "SPACE", "SHOOT"),
	HALCYON("Halcyon", Play.SPACER, 0xFF4F8FE8, "Counts blocks: 2.9 is close enough.", "SPACE", "CRITS", "SHOOT"),
	JINX("Jinx", Play.TRICKSTER, 0xFFE05AC0, "Never the same thing twice. Watch the pearls.", "FAKE", "CRITS", "BAIT"),
	MIRAGE("Mirage", Play.TRICKSTER, 0xFFE8C24A, "Half of what it does is a fake. Which half?", "FAKE", "FAKE", "BAIT"),
	BASALT("Basalt", Play.TURTLE, 0xFF8D93A0, "All the time in the world, and a shield.", "SPACE", "RESET", "GUARD"),
	MOSS("Moss", Play.TURTLE, 0xFF6E9A54, "Gives ground, eats early, and is still there after five minutes.", "SELECT", "RESET", "GUARD");

	public final String name, about;
	public final Play play;
	public final int color;
	final String[] likes;
	public final UUID id;
	Cast(String n, Play p, int c, String a, String... likes) { name = n; play = p; color = c; about = a; this.likes = likes; id = UUID.nameUUIDFromBytes(("deflink:bot:" + n).getBytes(StandardCharsets.UTF_8)); }

	private static final Set<String> IDS = new HashSet<>();
	static {
		for (Cast c : values()) IDS.add(c.id.toString().replace("-", ""));
		IDS.add(UUID.nameUUIDFromBytes("deflink:training-bot".getBytes(StandardCharsets.UTF_8)).toString().replace("-", "")); // the one from 2.4
	}
	public static boolean is(String uuid) { return IDS.contains(uuid.replace("-", "")); }
	public static Cast by(UUID id) { for (Cast c : values()) if (c.id.equals(id)) return c; return null; }
	public String texture() { return "textures/bot/" + name.toLowerCase(java.util.Locale.ROOT) + ".png"; }
}
