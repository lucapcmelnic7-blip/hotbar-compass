package dev.luca.deflink.cosmetics;

import com.google.gson.JsonObject;
import dev.luca.deflink.net.Wire;

import java.util.EnumMap;
import java.util.Map;

/** What one player is wearing. Sent as small JSON. */
public final class Profile {
	public final Map<Catalog.Slot, String> worn = new EnumMap<>(Catalog.Slot.class);
	/** Custom cape picture: hash, frames, ms per frame. */
	public String capeHash = "";
	public int capeFrames = 1, capeMs = 100;
	public long time;

	public String get(Catalog.Slot s) { return worn.getOrDefault(s, ""); }

	public boolean any() { return !worn.isEmpty(); }

	public JsonObject toJson() {
		JsonObject o = new JsonObject();
		o.addProperty("v", 1);
		for (Map.Entry<Catalog.Slot, String> e : worn.entrySet()) o.addProperty(e.getKey().name().toLowerCase(java.util.Locale.ROOT), e.getValue());
		if (!capeHash.isEmpty()) {
			o.addProperty("ch", capeHash);
			o.addProperty("cf", capeFrames);
			o.addProperty("cd", capeMs);
		}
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
		String h = Wire.str(o, "ch", "");
		if (h.matches("[0-9a-f]{24}")) {
			p.capeHash = h;
			p.capeFrames = Math.max(1, Math.min(32, Wire.num(o, "cf", 1)));
			p.capeMs = Math.max(30, Math.min(1000, Wire.num(o, "cd", 100)));
		}
		p.time = Wire.lng(o, "t", 0);
		return p;
	}
}
