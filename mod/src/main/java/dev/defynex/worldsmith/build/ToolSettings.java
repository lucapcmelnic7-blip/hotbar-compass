package dev.defynex.worldsmith.build;

import dev.defynex.worldsmith.DimSettings;

import java.util.ArrayList;
import java.util.List;

/** Everything a builder has set in the build tools: blocks to place, what to replace, shape and brush settings. Saved per player. */
public class ToolSettings {
	public enum MaskMode { ANY, ONLY, EXCEPT, AIR, SOLID }
	public enum Shape { SPHERE, DOME, CUBE, CYLINDER, CONE, PYRAMID, TORUS }
	public enum BrushShape { SPHERE, CUBE, CYLINDER }
	public enum BrushMode { PLACE, ERASE, PAINT, OVERLAY, SCATTER, REPLACE, SMOOTH, RAISE, LOWER, FLATTEN }

	public static class Entry {
		public String block = "minecraft:stone";
		public int weight = 1;

		public Entry() {}

		public Entry(String block, int weight) { this.block = block; this.weight = weight; }
	}

	public List<Entry> pattern = new ArrayList<>(List.of(new Entry("minecraft:stone", 1)));
	public MaskMode mask = MaskMode.ANY;
	public List<String> maskBlocks = new ArrayList<>();

	public Shape shape = Shape.SPHERE;
	public int radius = 5, height = 8, thickness = 1;
	public boolean hollow = false, atFeet = false;

	public BrushMode brushMode = BrushMode.PLACE;
	public BrushShape brushShape = BrushShape.SPHERE;
	public int brushSize = 3, density = 25;
	public boolean brushMask = false;

	public int stackCount = 1, moveBy = 1, passes = 2;
	public boolean pasteAir = true;
	public int rotation = 0;
	public boolean flipX = false, flipZ = false;
	public String schematic = "";

	public static final int MAX_PATTERN = 8, MAX_MASK = 8;

	public ToolSettings sanitize() {
		if (pattern == null) pattern = new ArrayList<>();
		pattern.removeIf(e -> e == null || e.block == null || e.block.isBlank());
		while (pattern.size() > MAX_PATTERN) pattern.remove(pattern.size() - 1);
		for (Entry e : pattern) e.weight = clamp(e.weight, 1, 100);
		if (pattern.isEmpty()) pattern.add(new Entry("minecraft:stone", 1));
		if (maskBlocks == null) maskBlocks = new ArrayList<>();
		maskBlocks.removeIf(s -> s == null || s.isBlank());
		while (maskBlocks.size() > MAX_MASK) maskBlocks.remove(maskBlocks.size() - 1);
		if (mask == null) mask = MaskMode.ANY;
		if (shape == null) shape = Shape.SPHERE;
		if (brushMode == null) brushMode = BrushMode.PLACE;
		if (brushShape == null) brushShape = BrushShape.SPHERE;
		radius = clamp(radius, 1, 64);
		height = clamp(height, 1, 128);
		thickness = clamp(thickness, 1, 16);
		brushSize = clamp(brushSize, 1, 16);
		density = clamp(density, 1, 100);
		stackCount = clamp(stackCount, 1, 32);
		moveBy = clamp(moveBy, 1, 256);
		passes = clamp(passes, 1, 8);
		rotation = ((rotation % 360) + 360) % 360 / 90 * 90;
		if (schematic == null) schematic = "";
		schematic = cleanName(schematic);
		return this;
	}

	public static String cleanName(String s) {
		String c = s.toLowerCase(java.util.Locale.ROOT).trim().replace(' ', '_').replaceAll("[^a-z0-9_\\-]", "");
		return c.length() > 40 ? c.substring(0, 40) : c;
	}

	static int clamp(int v, int a, int b) { return Math.max(a, Math.min(b, v)); }

	public String toJson() { return DimSettings.GSON.toJson(this); }

	public static ToolSettings fromJson(String json) {
		try {
			ToolSettings t = DimSettings.GSON.fromJson(json, ToolSettings.class);
			return (t == null ? new ToolSettings() : t).sanitize();
		} catch (Exception e) {
			return new ToolSettings();
		}
	}

	/** Parses "stone:3,cobblestone" style text from commands. */
	public static List<Entry> parsePattern(String text) {
		List<Entry> out = new ArrayList<>();
		for (String part : text.split(",")) {
			String s = part.trim();
			if (s.isEmpty()) continue;
			int w = 1;
			int i = s.lastIndexOf('%');
			if (i < 0) i = s.lastIndexOf('*');
			if (i > 0) {
				try { w = Integer.parseInt(s.substring(i + 1)); } catch (Exception ignored) {}
				s = s.substring(0, i);
			}
			if (!s.contains(":")) s = "minecraft:" + s;
			out.add(new Entry(s, Math.max(1, Math.min(100, w))));
		}
		return out;
	}
}
