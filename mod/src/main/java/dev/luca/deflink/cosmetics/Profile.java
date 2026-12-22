package dev.luca.deflink.cosmetics;

import com.google.gson.JsonObject;
import dev.luca.deflink.net.Wire;

import java.util.EnumMap;
import java.util.Map;

/** What one player is wearing. Sent as small JSON. */
public final class Profile {
	public final Map<Catalog.Slot, String> worn = new EnumMap<>(Catalog.Slot.class);
	/** Chosen main / accent colours (RGB) per slot; missing = the cosmetic's own colours. */
	public final Map<Catalog.Slot, int[]> colors = new EnumMap<>(Catalog.Slot.class);

	public int[] colors(Catalog.Slot s) { return colors.get(s); }
	/** Custom cape picture: hash, frames, ms per frame. */
	public String capeHash = "";
	public int capeFrames = 1, capeMs = 100;
	/** What the pet is called (shown to its owner and their team only). */
	public String petName = "";
	public long time;

	public String get(Catalog.Slot s) { return worn.getOrDefault(s, ""); }

	public boolean any() { return !worn.isEmpty(); }

	/** At most 16 plain characters. */
	public static String cleanName(String s) {
		s = s == null ? "" : s.replaceAll("[^\\p{L}\\p{N} ._'!?&+-]", "").trim();
		return s.length() > 16 ? s.substring(0, 16).trim() : s;
	}

	public JsonObject toJson() {
		JsonObject o = new JsonObject();
		o.addProperty("v", 1);
		for (Map.Entry<Catalog.Slot, String> e : worn.entrySet()) o.addProperty(e.getKey().name().toLowerCase(java.util.Locale.ROOT), e.getValue());
		if (!colors.isEmpty()) {
			JsonObject c = new JsonObject();
			for (Map.Entry<Catalog.Slot, int[]> e : colors.entrySet()) {
				com.google.gson.JsonArray a = new com.google.gson.JsonArray();
				a.add(e.getValue()[0]);
				a.add(e.getValue()[1]);
				c.add(e.getKey().name().toLowerCase(java.util.Locale.ROOT), a);
			}
			o.add("col", c);
		}
		if (!capeHash.isEmpty()) {
			o.addProperty("ch", capeHash);
			o.addProperty("cf", capeFrames);
			o.addProperty("cd", capeMs);
		}
		if (!petName.isEmpty()) o.addProperty("pn", petName);
		o.addProperty("t", time);
		return o;
	}

	public static Profile fromJson(JsonObject o) {
		Profile p = new Profile();
		for (Catalog.Slot s : Catalog.Slot.values()) {
			String v = Wire.str(o, s.name().toLowerCase(java.util.Locale.ROOT), "");
			// only things that exist (a bad or newer id is just ignored)
			if (!v.isEmpty() && Catalog.find(s, v) != null) p.worn.put(s, v);
		}
		if (o.has("col") && o.get("col").isJsonObject()) {
			for (Catalog.Slot s : Catalog.Slot.values()) {
				var c = o.getAsJsonObject("col").get(s.name().toLowerCase(java.util.Locale.ROOT));
				if (c == null || !c.isJsonArray() || c.getAsJsonArray().size() != 2) continue;
				try {
					int a = c.getAsJsonArray().get(0).getAsInt(), b = c.getAsJsonArray().get(1).getAsInt();
					p.colors.put(s, new int[]{a < 0 ? -1 : a & 0xFFFFFF, b < 0 ? -1 : b & 0xFFFFFF});
				} catch (Exception ignored) {}
			}
		}
		String h = Wire.str(o, "ch", "");
		if (h.matches("[0-9a-f]{24}")) {
			p.capeHash = h;
			p.capeFrames = Math.max(1, Math.min(32, Wire.num(o, "cf", 1)));
			p.capeMs = Math.max(30, Math.min(1000, Wire.num(o, "cd", 100)));
		}
		p.petName = cleanName(Wire.str(o, "pn", ""));
		p.time = Wire.lng(o, "t", 0);
		return p;
	}
}
