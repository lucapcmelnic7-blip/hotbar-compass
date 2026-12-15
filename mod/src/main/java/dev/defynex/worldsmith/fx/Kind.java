package dev.defynex.worldsmith.fx;

import java.util.ArrayList;
import java.util.List;

/** Every kind of effect node, its category, and the settings it has (the editor builds its rows from these). */
public enum Kind {
	// ---------------------------------------------------------------- triggers: something happens -> send a signal
	ZONE_ENTER(Cat.TRIGGER, "Player enters zone", true, Param.REPEAT, Param.COOLDOWN),
	ZONE_LEAVE(Cat.TRIGGER, "Player leaves zone", true, Param.REPEAT, Param.COOLDOWN),
	ZONE_INSIDE(Cat.TRIGGER, "While inside zone", true, Param.INTERVAL),
	SNEAK_IN_ZONE(Cat.TRIGGER, "Crouches in zone", true, Param.REPEAT, Param.COOLDOWN),
	HOLD_ITEM_IN_ZONE(Cat.TRIGGER, "Holds an item in zone", true, Param.ITEM, Param.REPEAT, Param.COOLDOWN),
	STAND_ON(Cat.TRIGGER, "Stands on this block", false, Param.REPEAT, Param.COOLDOWN),
	CLICK(Cat.TRIGGER, "Right-clicks this block", false, Param.REPEAT, Param.COOLDOWN),
	LOOK_AT(Cat.TRIGGER, "Looks at this block", false, Param.RANGE, Param.LOOK_TIME, Param.REPEAT, Param.COOLDOWN),
	REDSTONE(Cat.TRIGGER, "Block gets redstone power", false),
	TIMER(Cat.TRIGGER, "Every few seconds", false, Param.INTERVAL, Param.ONLY_WITH_PLAYERS),
	RANDOM(Cat.TRIGGER, "Random chance", false, Param.CHANCE),
	ENTER_DIMENSION(Cat.TRIGGER, "Player arrives in this dimension", false, Param.REPEAT),
	TIME_INSIDE(Cat.TRIGGER, "Player has been here a while", false, Param.SECONDS),
	TIME_OF_DAY(Cat.TRIGGER, "At a time of day", false, Param.TIME),

	// ---------------------------------------------------------------- logic: signal in -> maybe signal out
	ONCE(Cat.LOGIC, "Only the first time", false),
	ONCE_PER_PLAYER(Cat.LOGIC, "Once for each player", false),
	COUNTER(Cat.LOGIC, "After N signals", false, Param.COUNT, Param.RESET),
	DELAY(Cat.LOGIC, "Wait, then pass on", false, Param.SECONDS),
	COOLDOWN(Cat.LOGIC, "Not too often", false, Param.SECONDS),
	CHANCE(Cat.LOGIC, "Pass on by chance", false, Param.CHANCE),
	TOGGLE(Cat.LOGIC, "Alternate A / B", false, Param.OUTPUT2),
	RANDOM_PICK(Cat.LOGIC, "Pick a random output", false, Param.OUTPUT2, Param.OUTPUT3),
	BOTH(Cat.LOGIC, "Two signals close together", false, Param.INPUT2, Param.WINDOW),
	RELAY(Cat.LOGIC, "Pass on to another channel", false),

	// ---------------------------------------------------------------- actions: signal in -> do something
	SHOW_BLOCKS(Cat.ACTION, "Show blocks", true, Param.STYLE, Param.SPEED),
	HIDE_BLOCKS(Cat.ACTION, "Hide blocks", true, Param.STYLE, Param.SPEED),
	TOGGLE_BLOCKS(Cat.ACTION, "Show / hide blocks", true, Param.STYLE, Param.SPEED),
	SET_BLOCKS(Cat.ACTION, "Fill with a block", true, Param.BLOCK),
	TELEPORT(Cat.ACTION, "Teleport", false, Param.WHO, Param.DESTINATION, Param.TX, Param.TY, Param.TZ, Param.FADE),
	SEND_BACK(Cat.ACTION, "Send back where they came from", false, Param.WHO),
	CHECKPOINT(Cat.ACTION, "Set checkpoint here", false, Param.WHO),
	KILL(Cat.ACTION, "Kill", false, Param.WHO),
	DAMAGE(Cat.ACTION, "Damage", false, Param.WHO, Param.AMOUNT),
	HEAL(Cat.ACTION, "Heal", false, Param.WHO, Param.AMOUNT),
	PUSH(Cat.ACTION, "Push / launch", false, Param.WHO, Param.VX, Param.VY, Param.VZ),
	EFFECT(Cat.ACTION, "Give an effect", false, Param.WHO, Param.EFFECT, Param.LEVEL, Param.SECONDS),
	CLEAR_EFFECTS(Cat.ACTION, "Clear effects", false, Param.WHO),
	SOUND(Cat.ACTION, "Play a sound", false, Param.WHO, Param.SOUND, Param.VOLUME, Param.PITCH, Param.AT_BLOCK),
	MUSIC(Cat.ACTION, "Change music", false, Param.WHO, Param.MUSIC),
	TITLE(Cat.ACTION, "Show a title", false, Param.WHO, Param.TEXT, Param.SUBTEXT),
	MESSAGE(Cat.ACTION, "Message", false, Param.WHO, Param.TEXT, Param.ACTIONBAR),
	FADE(Cat.ACTION, "Fade to black", false, Param.WHO, Param.SECONDS),
	SHAKE(Cat.ACTION, "Camera shake", false, Param.WHO, Param.STRENGTH, Param.SECONDS),
	TINT(Cat.ACTION, "Tint the screen", false, Param.WHO, Param.COLOR, Param.STRENGTH, Param.SECONDS),
	PARTICLES(Cat.ACTION, "Burst of particles", false, Param.PARTICLE, Param.AMOUNT, Param.SPREAD),
	LIGHTNING(Cat.ACTION, "Lightning (looks only)", false),
	GIVE_ITEM(Cat.ACTION, "Give an item", false, Param.WHO, Param.ITEM, Param.COUNT),
	TAKE_ITEM(Cat.ACTION, "Take an item", false, Param.WHO, Param.ITEM, Param.COUNT),
	COMMAND(Cat.ACTION, "Run a command", false, Param.COMMAND);

	public enum Cat { TRIGGER, LOGIC, ACTION }

	public final Cat cat;
	public final String title;
	public final boolean zone;
	public final List<Param> params;

	Kind(Cat cat, String title, boolean zone, Param... params) {
		this.cat = cat;
		this.title = title;
		this.zone = zone;
		this.params = List.of(params);
	}

	public static List<Kind> of(Cat c) {
		List<Kind> out = new ArrayList<>();
		for (Kind k : values()) if (k.cat == c) out.add(k);
		return out;
	}

	/** A setting of a node: what it's called, what sort of value, its default and range. */
	public enum Param {
		REPEAT("repeat", "Fires", Type.CHOICE, "EVERY_TIME", "EVERY_TIME,ONCE_PER_PLAYER,ONCE_EVER"),
		COOLDOWN("cooldown", "Cooldown (s)", Type.NUMBER, "1", "0,600"),
		INTERVAL("interval", "Every (s)", Type.NUMBER, "5", "0.1,3600"),
		ITEM("item", "Item", Type.ITEM, "minecraft:torch", ""),
		RANGE("range", "Range (blocks)", Type.NUMBER, "16", "1,128"),
		LOOK_TIME("look", "Look for (s)", Type.NUMBER, "1", "0,30"),
		ONLY_WITH_PLAYERS("players", "Only if players inside", Type.BOOL, "true", ""),
		CHANCE("chance", "Chance (% per second)", Type.NUMBER, "10", "0,100"),
		SECONDS("seconds", "Seconds", Type.NUMBER, "3", "0,3600"),
		TIME("time", "Time of day", Type.NUMBER, "13000", "0,23999"),
		COUNT("count", "Count", Type.NUMBER, "3", "1,1000"),
		RESET("reset", "Start again after", Type.BOOL, "false", ""),
		OUTPUT2("out2", "Second output channel", Type.TEXT, "", ""),
		OUTPUT3("out3", "Third output channel", Type.TEXT, "", ""),
		INPUT2("in2", "Second input channel", Type.TEXT, "", ""),
		WINDOW("window", "Within (s)", Type.NUMBER, "3", "0.1,60"),
		STYLE("style", "Style", Type.CHOICE, "FADE", "INSTANT,FADE,CRUMBLE"),
		SPEED("speed", "Blocks per tick", Type.NUMBER, "4", "1,500"),
		BLOCK("block", "Block", Type.BLOCK, "minecraft:air", ""),
		WHO("who", "Who", Type.CHOICE, "TRIGGERER", "TRIGGERER,EVERYONE_INSIDE,NEAREST"),
		DESTINATION("dest", "Dimension (blank = this one)", Type.TEXT, "", ""),
		TX("x", "X", Type.NUMBER, "0", "-30000000,30000000"),
		TY("y", "Y", Type.NUMBER, "64", "-64,320"),
		TZ("z", "Z", Type.NUMBER, "0", "-30000000,30000000"),
		FADE("fade", "Fade to black", Type.BOOL, "true", ""),
		AMOUNT("amount", "Amount", Type.NUMBER, "4", "0,1000"),
		VX("vx", "Push X", Type.NUMBER, "0", "-10,10"),
		VY("vy", "Push up", Type.NUMBER, "1.2", "-10,10"),
		VZ("vz", "Push Z", Type.NUMBER, "0", "-10,10"),
		EFFECT("effect", "Effect", Type.EFFECT, "minecraft:blindness", ""),
		LEVEL("level", "Level", Type.NUMBER, "1", "1,10"),
		SOUND("sound", "Sound", Type.SOUND, "minecraft:block.bell.use", ""),
		VOLUME("volume", "Volume", Type.NUMBER, "1", "0,4"),
		PITCH("pitch", "Pitch", Type.NUMBER, "1", "0.5,2"),
		AT_BLOCK("at", "From this block (else at player)", Type.BOOL, "true", ""),
		MUSIC("music", "Music (blank = stop)", Type.MUSIC, "", ""),
		TEXT("text", "Text", Type.TEXT, "", ""),
		SUBTEXT("sub", "Small text", Type.TEXT, "", ""),
		ACTIONBAR("bar", "Above the hotbar", Type.BOOL, "true", ""),
		STRENGTH("strength", "Strength", Type.NUMBER, "0.5", "0,1"),
		COLOR("color", "Colour", Type.COLOR, "8B0000", ""),
		PARTICLE("particle", "Particle", Type.PARTICLE, "minecraft:soul", ""),
		SPREAD("spread", "Spread (blocks)", Type.NUMBER, "1", "0,16"),
		COMMAND("command", "Command (@p = the player)", Type.TEXT, "say hi @p", "");

		public enum Type { NUMBER, BOOL, TEXT, CHOICE, ITEM, BLOCK, EFFECT, SOUND, MUSIC, PARTICLE, COLOR }

		public final String key, label, def, range;
		public final Type type;

		Param(String key, String label, Type type, String def, String range) {
			this.key = key;
			this.label = label;
			this.type = type;
			this.def = def;
			this.range = range;
		}

		public double min() { return range.isEmpty() ? 0 : Double.parseDouble(range.split(",")[0]); }
		public double max() { return range.isEmpty() ? 1 : Double.parseDouble(range.split(",")[1]); }
		public String[] choices() { return range.split(","); }
	}
}
