package dev.luca.deflink.team;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.luca.deflink.net.Wire;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.math.Vec3d;

import java.util.List;

/** Weekly titles ("Top Killer", "Lava Magnet"...): handed out by the host every Monday, shown above heads all week. */
public final class Awards {
	private Awards() {}

	public record Title(String title, String line, String group) {}

	/** Title, counter, unit: what the current week's race is about (same list as the host's). */
	public static final String[][] RACES = {
			{"Top Killer", "kills", "kills", "minecraft:diamond_sword"}, {"Totem Master", "pops", "totems popped", "minecraft:totem_of_undying"},
			{"Top Collector", "deposited", "items put away", "minecraft:chest"}, {"Builder", "placed", "blocks placed", "minecraft:bricks"},
			{"Miner", "mined", "blocks mined", "minecraft:iron_pickaxe"}, {"Explorer", "dist", "blocks travelled", "minecraft:compass"},
			{"Most Deaths", "deaths", "deaths", "minecraft:skeleton_skull"}, {"Lava Magnet", "lava", "burnt to death", "minecraft:lava_bucket"},
			{"Chatterbox", "msgs", "messages", "minecraft:writable_book"}};

	private static int version = -1;
	private static final java.util.Map<String, Title> NOW = new java.util.HashMap<>();

	/** The title someone holds this week, or null. */
	public static Title of(String uuid) {
		if (version != Docs.version) {
			version = Docs.version;
			NOW.clear();
			List<Docs.Doc> l = Docs.of("award");
			if (!l.isEmpty() && System.currentTimeMillis() - l.get(0).time() < 9L * 86_400_000L)
				for (JsonElement e : winners(l.get(0))) {
					JsonObject o = e.getAsJsonObject();
					NOW.putIfAbsent(Wire.str(o, "uuid", ""), new Title(Wire.str(o, "title", ""), Wire.str(o, "line", ""), Wire.str(o, "group", "")));
				}
		}
		return NOW.get(uuid);
	}

	public static int color(String group) {
		return switch (group) { case "funny" -> 0xFFFFB347; case "skill" -> 0xFFFF7A7A; default -> 0xFF8FD0FF; };
	}

	public static JsonArray winners(Docs.Doc d) { return d.d().has("winners") ? d.d().getAsJsonArray("winners") : new JsonArray(); }

	static void arrived(Docs.Doc d) {
		TeamStore ts = TeamStore.get();
		version = -1;
		for (JsonElement e : winners(d)) {
			JsonObject o = e.getAsJsonObject();
			if (Wire.str(o, "uuid", "").equals(ts.myUuid())) ts.toast("You are this week's " + Wire.str(o, "title", ""), "You " + Wire.str(o, "line", ""), "minecraft:nether_star", 0xFFFFD24A, null);
		}
		ts.toast("The week's awards are out", "Deflink > Awards", "minecraft:nether_star", 0xFFFFD24A, null);
		Warnings.playId("minecraft:ui.toast.challenge_complete");
	}

	// ------------------------------------------------------------------ counting

	private static Vec3d lastPos;
	private static double walked;
	private static int minuteTicks;

	public static void tick(MinecraftClient mc) {
		ClientPlayerEntity p = mc.player;
		if (p == null || mc.world == null) { lastPos = null; return; }
		if (++minuteTicks >= 1200) { minuteTicks = 0; Docs.count("mins", 1); }
		Vec3d at = p.getEntityPos();
		if (lastPos != null) {
			double d = Math.hypot(at.x - lastPos.x, at.z - lastPos.z);
			if (d < 8) walked += d; // more than that is a teleport
			if (walked >= 50) { Docs.count("dist", (int) walked); walked -= (int) walked; }
		}
		lastPos = at;
	}
}
