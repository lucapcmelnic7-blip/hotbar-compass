package dev.luca.deflink.team;

import net.minecraft.client.MinecraftClient;

/**
 * What I'm up to ("Building"), over my head and in the lists of my team. Kept until the game closes, so nobody is
 * "Building" for a week. Without one, "AFK" shows by itself after five quiet minutes.
 */
public final class Status {
	private Status() {}

	public static final String DND = "Don't disturb";
	/** Ready-made ones: text, item. */
	public static final String[][] READY = {
			{"Building", "minecraft:bricks"}, {"Mining", "minecraft:iron_pickaxe"}, {"Exploring", "minecraft:compass"},
			{"Fighting", "minecraft:iron_sword"}, {"Farming", "minecraft:wheat"}, {"Need help", "minecraft:golden_apple"},
			{"Bored", "minecraft:clock"}, {"AFK", "minecraft:red_bed"}, {DND, "minecraft:barrier"}};
	public static final int MAX = 24;

	private static String mine = "";
	private static long active = System.currentTimeMillis();
	private static float yaw, pitch;

	public static void set(String s) { mine = clean(s); active = System.currentTimeMillis(); }

	/** What I chose, or "". */
	public static String chosen() { return mine; }

	/** What the others see right now. */
	public static String shown() { return !mine.isEmpty() ? mine : System.currentTimeMillis() - active > 300_000 ? "AFK" : ""; }

	/** No popups and questions while this is on. */
	public static boolean quiet() { return mine.equals(DND); }

	/** Plain text of one short line. */
	public static String clean(String s) {
		if (s == null) return "";
		s = s.replaceAll("[\\p{Cntrl}\\p{Cf}§]", "").trim();
		return s.length() > MAX ? s.substring(0, MAX).trim() : s;
	}

	public static int color(String s) {
		return switch (s) { case DND -> 0xFFFF7A6B; case "AFK" -> 0xFFA9ACB8; case "Need help" -> 0xFFFFC24A; default -> 0xFF9FE3B4; };
	}

	/** Item id for a ready-made one, or a name tag. */
	public static String icon(String s) {
		for (String[] r : READY) if (r[0].equals(s)) return r[1];
		return "minecraft:name_tag";
	}

	/** Looking around, pressing something or being in a menu that changes = here. (Being pushed by water isn't.) */
	public static void tick(MinecraftClient mc) {
		if (mc.player == null) { active = System.currentTimeMillis(); return; }
		var o = mc.options;
		boolean busy = mc.player.getYaw() != yaw || mc.player.getPitch() != pitch || o.forwardKey.isPressed() || o.backKey.isPressed() || o.leftKey.isPressed()
				|| o.rightKey.isPressed() || o.jumpKey.isPressed() || o.sneakKey.isPressed() || mc.mouse.getX() != mx || mc.mouse.getY() != my;
		yaw = mc.player.getYaw();
		pitch = mc.player.getPitch();
		mx = mc.mouse.getX();
		my = mc.mouse.getY();
		if (busy) active = System.currentTimeMillis();
	}

	private static double mx, my;
}
