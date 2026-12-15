package dev.defynex.worldsmith.fx;

import java.util.*;

/** One effect: a trigger, a logic step or an action, attached to a block or a zone in a dimension. */
public class Node {
	public int id;
	public Kind kind = Kind.ZONE_ENTER;
	public String label = "";
	/** Triggers send on this channel; logic and actions listen on it. */
	public String channel = "";
	/** Logic nodes send here. */
	public String output = "";
	public int x, y, z, x2, y2, z2;
	public boolean enabled = true;
	public Map<String, String> p = new HashMap<>();

	// ---- state, saved too
	public boolean done = false;
	public Set<String> fired = new HashSet<>();
	public int counter = 0;
	public boolean flip = false;
	public boolean hidden = false;
	/** Captured blocks for show/hide: "dx,dy,dz|minecraft:stone[axis=y]". */
	public List<String> snapshot = new ArrayList<>();

	public String get(Kind.Param prm) {
		String v = p.get(prm.key);
		return v == null || v.isEmpty() && prm.type != Kind.Param.Type.TEXT && prm.type != Kind.Param.Type.MUSIC ? prm.def : v;
	}

	public double num(Kind.Param prm) {
		try {
			double v = Double.parseDouble(get(prm));
			if (Double.isNaN(v)) return Double.parseDouble(prm.def);
			return Math.max(prm.min(), Math.min(prm.max(), v));
		} catch (Exception e) {
			try { return Double.parseDouble(prm.def); } catch (Exception e2) { return 0; }
		}
	}

	public boolean bool(Kind.Param prm) { return Boolean.parseBoolean(get(prm)); }

	public int minX() { return Math.min(x, x2); }
	public int minY() { return Math.min(y, y2); }
	public int minZ() { return Math.min(z, z2); }
	public int maxX() { return Math.max(x, x2); }
	public int maxY() { return Math.max(y, y2); }
	public int maxZ() { return Math.max(z, z2); }

	public boolean contains(double px, double py, double pz) {
		return px >= minX() && px < maxX() + 1 && py >= minY() && py < maxY() + 1 && pz >= minZ() && pz < maxZ() + 1;
	}

	public long volume() {
		return (long) (maxX() - minX() + 1) * (maxY() - minY() + 1) * (maxZ() - minZ() + 1);
	}

	public void sanitize() {
		if (kind == null) kind = Kind.ZONE_ENTER;
		if (label == null) label = "";
		if (channel == null) channel = "";
		if (output == null) output = "";
		channel = clean(channel);
		output = clean(output);
		if (p == null) p = new HashMap<>();
		if (fired == null) fired = new HashSet<>();
		if (snapshot == null) snapshot = new ArrayList<>();
		if (!kind.zone) { x2 = x; y2 = y; z2 = z; }
		if (label.length() > 40) label = label.substring(0, 40);
		for (String k : new ArrayList<>(p.keySet())) {
			String v = p.get(k);
			if (v == null) p.remove(k);
			else if (v.length() > 256) p.put(k, v.substring(0, 256));
		}
	}

	public static String clean(String c) {
		String s = c.toLowerCase(Locale.ROOT).trim().replace(' ', '_').replaceAll("[^a-z0-9_.\\-]", "");
		return s.length() > 32 ? s.substring(0, 32) : s;
	}
}
