package dev.luca.deflink.team;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.luca.deflink.net.Wire;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Team projects: "beacon, 164 iron blocks". What the team already has is counted by itself: every chest someone looked
 * into, plus the inventories teammates share, all on the server the project is on.
 */
public final class Projects {
	private Projects() {}

	public record Goal(Item item, int want) {}

	public static List<Goal> goals(JsonObject d) {
		List<Goal> l = new ArrayList<>();
		if (d.has("goals") && d.get("goals").isJsonArray()) for (JsonElement e : d.getAsJsonArray("goals")) {
			Identifier id = Identifier.tryParse(Wire.str(e.getAsJsonObject(), "i", ""));
			if (id != null && Registries.ITEM.containsId(id)) l.add(new Goal(Registries.ITEM.get(id), Math.max(1, Wire.num(e.getAsJsonObject(), "n", 1))));
		}
		return l;
	}

	private static final Map<String, Integer> HAVE = new HashMap<>();
	private static long haveAt;
	private static String haveSrv = "";

	/** How many of an item the team has on a server (counted at most twice a second). */
	public static int have(Item item, String srv) {
		long now = System.currentTimeMillis();
		if (now - haveAt > 500 || !srv.equals(haveSrv)) { haveAt = now; haveSrv = srv; count(srv); }
		return HAVE.getOrDefault(Registries.ITEM.getId(item).toString(), 0);
	}

	private static void count(String srv) {
		HAVE.clear();
		TeamStore ts = TeamStore.get();
		MinecraftClient mc = MinecraftClient.getInstance();
		for (TeamStore.Stash s : ts.stash.values()) if (dev.luca.deflink.hud.TeamHud.sameServer(s.server, srv)) s.items.forEach((k, v) -> HAVE.merge(k, v, Integer::sum));
		for (MateState ms : ts.mates()) {
			if (ms.uuid.equals(ts.myUuid()) || ms.offline || ms.inventory == null || !dev.luca.deflink.hud.TeamHud.sameServer(ms.server, srv)) continue;
			for (ItemStack st : ms.inventory) if (!st.isEmpty()) HAVE.merge(Registries.ITEM.getId(st.getItem()).toString(), st.getCount(), Integer::sum);
		}
		if (mc.player != null && dev.luca.deflink.hud.TeamHud.sameServer(StateSender.currentServer(mc), srv)) {
			var inv = mc.player.getInventory();
			for (int i = 0; i < inv.size(); i++) StashTracker.add(HAVE, inv.getStack(i));
		}
	}

	/** 0..1 over all goals. */
	public static float progress(JsonObject d) {
		if (Wire.bool(d, "done")) return 1f;
		List<Goal> g = goals(d);
		if (g.isEmpty()) return 0;
		float s = 0;
		for (Goal x : g) s += Math.min(1f, have(x.item(), Wire.str(d, "srv", "")) / (float) x.want());
		return s / g.size();
	}

	private static long checkAt;

	/** Everything there? One teammate (the first online) ticks it off, so it's announced once. */
	static void tick() {
		long now = System.currentTimeMillis();
		if (now - checkAt < 4000) return;
		checkAt = now;
		TeamStore ts = TeamStore.get();
		String first = null;
		for (TeamStore.Member m : ts.members.values()) if (m.online && (first == null || m.uuid.compareTo(first) < 0)) first = m.uuid;
		if (!ts.myUuid().equals(first)) return;
		for (Docs.Doc d : Docs.of("project")) {
			if (Wire.bool(d.d(), "done") || goals(d.d()).isEmpty() || progress(d.d()) < 1f) continue;
			finish(d, true);
		}
	}

	public static void finish(Docs.Doc d, boolean done) {
		JsonObject n = d.d().deepCopy();
		n.addProperty("done", done);
		Docs.put("project", d.id(), n);
		if (done) TeamStore.get().sendChat("team", "project", "Project finished: " + Wire.str(d.d(), "title", ""), null);
	}

	public static void create(String title, List<Goal> goals) {
		JsonObject d = new JsonObject();
		d.addProperty("title", title.isBlank() ? "Project" : title.trim());
		d.addProperty("srv", StateSender.currentServer(MinecraftClient.getInstance()));
		d.add("goals", json(goals));
		Docs.put("project", Docs.newId(), d);
	}

	public static JsonArray json(List<Goal> goals) {
		JsonArray a = new JsonArray();
		for (Goal g : goals) {
			JsonObject o = new JsonObject();
			o.addProperty("i", Registries.ITEM.getId(g.item()).toString());
			o.addProperty("n", g.want());
			a.add(o);
		}
		return a;
	}

	/** "164 iron blocks, 3 beacons" or "beacon: 164 iron block" -> the goals (words that aren't items are left out). */
	public static List<Goal> parse(String text) {
		List<Goal> out = new ArrayList<>();
		for (String part : text.split("[,;:+&\\n]| and ")) {
			String p = part.trim().toLowerCase(Locale.ROOT);
			if (p.isEmpty()) continue;
			int n = 1;
			var num = java.util.regex.Pattern.compile("(\\d+)\\s*(stacks?|k|x)?").matcher(p);
			if (num.find()) {
				try { n = Integer.parseInt(num.group(1)); } catch (NumberFormatException e) { continue; }
				if (num.group(2) != null && num.group(2).startsWith("stack")) n *= 64;
				else if ("k".equals(num.group(2))) n *= 1000;
				p = (p.substring(0, num.start()) + p.substring(num.end())).trim();
			}
			Item it = find(p.replaceFirst("^(x|of)\\s+", ""));
			if (it != null) out.add(new Goal(it, Math.max(1, Math.min(1_000_000, n))));
		}
		return out;
	}

	/** An item by its name, singular or plural, exact first. */
	public static Item find(String name) {
		name = name.trim().toLowerCase(Locale.ROOT);
		if (name.isEmpty()) return null;
		List<String> tries = new ArrayList<>(List.of(name));
		if (name.endsWith("ies")) tries.add(name.substring(0, name.length() - 3) + "y");
		if (name.endsWith("ves")) tries.add(name.substring(0, name.length() - 3) + "f");
		if (name.endsWith("es")) tries.add(name.substring(0, name.length() - 2));
		if (name.endsWith("s")) tries.add(name.substring(0, name.length() - 1));
		for (String t : tries) {
			Identifier id = Identifier.tryParse(t.replace(' ', '_').replace("minecraft:", ""));
			if (id != null && Registries.ITEM.containsId(id) && Registries.ITEM.get(id) != Items.AIR) return Registries.ITEM.get(id);
		}
		// "blocks of iron" and "iron blocks" are the same thing; else the shortest name that has all the words
		Item best = null;
		int len = 999;
		for (String t : tries) {
			String[] words = t.replace(" of ", " ").split("\\s+");
			for (Item it : Registries.ITEM) {
				String path = Registries.ITEM.getId(it).getPath().replace('_', ' '), shown = it.getName().getString().toLowerCase(Locale.ROOT);
				boolean all = true;
				for (String w : words) if (!(" " + path + " ").contains(" " + w + " ") && !(" " + shown + " ").contains(" " + w + " ")) { all = false; break; }
				if (all && path.length() < len && it != Items.AIR) { best = it; len = path.length(); }
			}
			if (best != null) return best;
		}
		return null;
	}
}
