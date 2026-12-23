package dev.luca.deflink.pvp.train;

/** How a bot likes to fight. Independent of how good it is. */
public enum Play {
	RUSHER("Rusher", "minecraft:blaze_powder", "Always on you. Crit chains, no backing off, fights on when it's nearly dead."),
	COUNTER("Counter", "minecraft:clock", "Waits for your swing and hits right after it. Punishes with crits off your own knockback."),
	SPACER("Spacer", "minecraft:rabbit_foot", "Stays at the very edge of reach, steps in to hit and out again."),
	TRICKSTER("Trickster", "minecraft:ender_eye", "Fakes, sudden stops and rhythm changes. Uses the odd techs."),
	TURTLE("Turtle", "minecraft:shield", "Safe first: gives ground, blocks, eats early and waits for your mistake.");

	public final String name, icon, about;
	Play(String n, String i, String a) { name = n; icon = i; about = a; }
	static Play of(int i) { return values()[Math.floorMod(i, values().length)]; }
}
