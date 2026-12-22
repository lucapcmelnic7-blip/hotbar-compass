package dev.luca.deflink.chunk;

import dev.luca.deflink.mixin.SpriteContentsAccessor;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Draws a shared chunk in 3D with the real block textures, on the CPU (a tiny software renderer:
 * only the block faces you can see, with a depth buffer and simple shading).
 */
public final class ChunkView {
	private static final int T = 16;
	/** Texture pixels per block id + face (0 top, 1 bottom, 2 side); null entry = no texture (use map colour). */
	private static final Map<String, int[]> TEX = new HashMap<>();

	private final ChunkShare.Grid g;
	/** Per palette entry: top, bottom, side textures, and whether the block lets you see through it. */
	private final int[][][] faces;
	private final boolean[] seeThrough;

	public ChunkView(ChunkShare.Grid grid) {
		this.g = grid;
		int n = grid.palette().size();
		faces = new int[n][][];
		seeThrough = new boolean[n];
		for (int i = 1; i < n; i++) {
			String id = grid.palette().get(i);
			faces[i] = new int[][]{texture(id, 0), texture(id, 1), texture(id, 2)};
			seeThrough[i] = id.contains("glass") || id.contains("leaves") || id.contains("water") || id.contains("ice") && !id.contains("packed")
					|| !fullBlock(id);
		}
	}

	private static boolean fullBlock(String id) {
		String p = id.substring(id.indexOf(':') + 1);
		for (String s : new String[]{"slab", "stairs", "fence", "wall", "door", "torch", "flower", "grass", "fern", "sapling", "carpet", "rail",
				"button", "pressure_plate", "sign", "lantern", "chain", "bars", "pane", "vine", "ladder", "lever", "redstone_wire", "snow",
				"bush", "mushroom", "tulip", "orchid", "dandelion", "poppy", "allium", "azure", "daisy", "cornflower", "lily", "kelp", "seagrass",
				"bed", "banner", "head", "skull", "candle", "pot", "rod", "dripstone", "amethyst_cluster", "bud", "roots", "sprouts", "coral"}) {
			if (p.contains(s) && !p.equals("grass_block") && !p.equals("snow_block") && !p.endsWith("_block")) return false;
		}
		return true;
	}

	// ------------------------------------------------------------------ textures

	private static int[] texture(String id, int face) {
		String key = id + "#" + face;
		if (TEX.containsKey(key)) return TEX.get(key);
		int[] t = findTexture(id, face);
		TEX.put(key, t);
		return t;
	}

	private static int[] findTexture(String id, int face) {
		Identifier bid = Identifier.tryParse(id);
		if (bid == null) return null;
		String ns = bid.getNamespace(), p = bid.getPath();
		String[] tries;
		switch (p) {
			case "grass_block" -> tries = face == 0 ? new String[]{"grass_block_top"} : face == 1 ? new String[]{"dirt"} : new String[]{"grass_block_side"};
			case "water" -> tries = new String[]{"water_still"};
			case "lava" -> tries = new String[]{"lava_still"};
			case "dirt_path" -> tries = face == 0 ? new String[]{"dirt_path_top"} : new String[]{"dirt_path_side", "dirt"};
			case "podzol", "mycelium" -> tries = face == 0 ? new String[]{p + "_top"} : face == 1 ? new String[]{"dirt"} : new String[]{p + "_side"};
			default -> tries = face == 0 ? new String[]{p + "_top", p} : face == 1 ? new String[]{p + "_bottom", p + "_top", p} : new String[]{p + "_side", p, p + "_front"};
		}
		for (String name : tries) {
			int[] t = load(Identifier.of(ns, "textures/block/" + name + ".png"));
			if (t != null) return tint(p, name, t);
		}
		// stairs, slabs, fences...: the texture Minecraft uses for the block's particles
		try {
			Block b = Registries.BLOCK.get(bid);
			BlockState st = b.getDefaultState();
			var sprite = MinecraftClient.getInstance().getBlockRenderManager().getModels().getModelParticleSprite(st);
			Identifier sid = ((SpriteContentsAccessor) sprite.getContents()).deflink$id();
			int[] t = load(Identifier.of(sid.getNamespace(), "textures/" + sid.getPath() + ".png"));
			if (t != null) return tint(p, sid.getPath(), t);
		} catch (Throwable ignored) {}
		return null;
	}

	/** Grass, leaves and water are grey in the files (biomes colour them); give them a normal colour. */
	private static int[] tint(String block, String tex, int[] t) {
		int c = -1;
		if (tex.equals("grass_block_top") || block.equals("short_grass") || block.equals("tall_grass") || block.contains("fern") || block.equals("vine")) c = 0x79C05A;
		else if (block.contains("leaves") && !block.contains("cherry") && !block.contains("azalea") && !block.contains("pale")) c = block.contains("birch") ? 0x80A755 : block.contains("spruce") ? 0x619961 : 0x59AE30;
		else if (block.equals("water")) c = 0x3F76E4;
		else if (block.equals("lily_pad")) c = 0x208030;
		if (c == -1) return t;
		int[] o = new int[t.length];
		int r = (c >> 16) & 0xFF, gg = (c >> 8) & 0xFF, b = c & 0xFF;
		for (int i = 0; i < t.length; i++) {
			int p = t[i];
			o[i] = (p & 0xFF000000) | ((((p >> 16) & 0xFF) * r / 255) << 16) | ((((p >> 8) & 0xFF) * gg / 255) << 8) | ((p & 0xFF) * b / 255);
		}
		return o;
	}

	/** First 16x16 frame of a texture (animated ones are strips), as ARGB. */
	private static int[] load(Identifier id) {
		try {
			Optional<net.minecraft.resource.Resource> r = MinecraftClient.getInstance().getResourceManager().getResource(id);
			if (r.isEmpty()) return null;
			try (InputStream in = r.get().getInputStream(); NativeImage img = NativeImage.read(in)) {
				int w = img.getWidth();
				int[] out = new int[T * T];
				for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) out[y * T + x] = img.getColorArgb(x * w / T, y * w / T);
				return out;
			}
		} catch (Exception e) {
			return null;
		}
	}

	private static int mapColor(String id) {
		try {
			Block b = Registries.BLOCK.get(Identifier.of(id));
			return 0xFF000000 | b.getDefaultMapColor().color;
		} catch (Throwable t) {
			return 0xFF808080;
		}
	}

	// ------------------------------------------------------------------ drawing

	/**
	 * Renders the chunk. yaw/pitch in degrees, zoom 1 = fits. Returns ARGB pixels (w*h).
	 * Orthographic, centered on the middle of the chunk.
	 */
	public int[] render(int w, int h, float yawDeg, float pitchDeg, float zoom, int bg) {
		int[] color = new int[w * h];
		float[] depth = new float[w * h];
		java.util.Arrays.fill(color, bg);
		java.util.Arrays.fill(depth, Float.MAX_VALUE);
		double yaw = Math.toRadians(yawDeg), pitch = Math.toRadians(pitchDeg);
		float cy = (float) Math.cos(yaw), sy = (float) Math.sin(yaw), cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch);
		float cxW = g.w() / 2f, cyW = g.h() / 2f, czW = g.d() / 2f;
		float scale = zoom * Math.min(w, h) / (float) Math.max(26, Math.hypot(g.w(), g.d()) * 0.9 + g.h() * 0.35);
		// bounds of what's actually there, so the view centres on blocks and not empty air
		int minY = g.h(), maxY = 0;
		for (int y = 0; y < g.h(); y++) for (int i = 0; i < g.w() * g.d(); i++) if (g.blocks()[y * g.w() * g.d() + i] != 0) { minY = Math.min(minY, y); maxY = Math.max(maxY, y); break; }
		if (minY <= maxY) cyW = (minY + maxY + 1) / 2f;
		float[] sx = new float[4], syy = new float[4], sz = new float[4];
		// face directions: +y, -y, +x, -x, +z, -z
		int[][] dirs = {{0, 1, 0}, {0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};
		float[] shade = {1f, 0.5f, 0.75f, 0.75f, 0.88f, 0.88f};
		for (int y = 0; y < g.h(); y++) {
			for (int z = 0; z < g.d(); z++) {
				for (int x = 0; x < g.w(); x++) {
					int b = g.at(x, y, z);
					if (b == 0) continue;
					for (int f = 0; f < 6; f++) {
						int[] d = dirs[f];
						int nb = g.at(x + d[0], y + d[1], z + d[2]);
						if (nb != 0 && !seeThrough[nb] && !seeThrough[b]) continue; // hidden face
						if (nb == b && seeThrough[b]) continue; // inside a glass/water body
						// normal toward camera? (backface cull)
						float nx = d[0] * cy - d[2] * sy, nz0 = d[0] * sy + d[2] * cy;
						float nz = d[1] * sp + nz0 * cp;
						if (nz > 0.001f) continue;
						float[][] q = corners(x, y, z, f);
						for (int k = 0; k < 4; k++) {
							float px = q[k][0] - cxW, py = q[k][1] - cyW, pz = q[k][2] - czW;
							float rx = px * cy - pz * sy, rz = px * sy + pz * cy;
							float ry = py * cp - rz * sp, rz2 = py * sp + rz * cp;
							sx[k] = w / 2f + rx * scale;
							syy[k] = h / 2f - ry * scale;
							sz[k] = rz2;
						}
						int[] tex = faces[b] == null ? null : faces[b][f == 0 ? 0 : f == 1 ? 1 : 2];
						int flat = tex == null ? mapColor(g.palette().get(b)) : 0;
						quad(color, depth, w, h, sx, syy, sz, tex, flat, shade[f]);
					}
				}
			}
		}
		// where the person who shared it was standing
		if (g.markX() >= 0) {
			float px = g.markX() + 0.5f - cxW, py = g.markY() + 2.3f - cyW, pz = g.markZ() + 0.5f - czW;
			float rx = px * cy - pz * sy, rz = px * sy + pz * cy;
			float ry = py * cp - rz * sp;
			int mx = (int) (w / 2f + rx * scale), my = (int) (h / 2f - ry * scale);
			int r = Math.max(2, (int) (scale * 0.3f));
			for (int yy = -r; yy <= r; yy++) for (int xx = -r; xx <= r; xx++) {
				int X = mx + xx, Y = my + yy - r;
				if (X >= 0 && Y >= 0 && X < w && Y < h && Math.abs(xx) <= r - Math.abs(yy) / 2) color[Y * w + X] = dev.luca.deflink.ui.Theme.ACC;
			}
		}
		return color;
	}

	/** The 4 corners of a block face, in order matching texture u/v (0,0)(1,0)(1,1)(0,1). */
	private static float[][] corners(int x, int y, int z, int f) {
		return switch (f) {
			case 0 -> new float[][]{{x, y + 1, z}, {x + 1, y + 1, z}, {x + 1, y + 1, z + 1}, {x, y + 1, z + 1}};
			case 1 -> new float[][]{{x, y, z + 1}, {x + 1, y, z + 1}, {x + 1, y, z}, {x, y, z}};
			case 2 -> new float[][]{{x + 1, y + 1, z + 1}, {x + 1, y + 1, z}, {x + 1, y, z}, {x + 1, y, z + 1}};
			case 3 -> new float[][]{{x, y + 1, z}, {x, y + 1, z + 1}, {x, y, z + 1}, {x, y, z}};
			case 4 -> new float[][]{{x, y + 1, z + 1}, {x + 1, y + 1, z + 1}, {x + 1, y, z + 1}, {x, y, z + 1}};
			default -> new float[][]{{x + 1, y + 1, z}, {x, y + 1, z}, {x, y, z}, {x + 1, y, z}};
		};
	}

	private static final float[][] UV = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};

	private static void quad(int[] col, float[] dep, int w, int h, float[] x, float[] y, float[] z, int[] tex, int flat, float shade) {
		tri(col, dep, w, h, x, y, z, 0, 1, 2, tex, flat, shade);
		tri(col, dep, w, h, x, y, z, 0, 2, 3, tex, flat, shade);
	}

	private static void tri(int[] col, float[] dep, int w, int h, float[] x, float[] y, float[] z, int a, int b, int c, int[] tex, int flat, float shade) {
		float minX = Math.min(x[a], Math.min(x[b], x[c])), maxX = Math.max(x[a], Math.max(x[b], x[c]));
		float minY = Math.min(y[a], Math.min(y[b], y[c])), maxY = Math.max(y[a], Math.max(y[b], y[c]));
		int x0 = Math.max(0, (int) Math.floor(minX)), x1 = Math.min(w - 1, (int) Math.ceil(maxX));
		int y0 = Math.max(0, (int) Math.floor(minY)), y1 = Math.min(h - 1, (int) Math.ceil(maxY));
		float den = (y[b] - y[c]) * (x[a] - x[c]) + (x[c] - x[b]) * (y[a] - y[c]);
		if (Math.abs(den) < 1e-6f) return;
		float inv = 1f / den;
		for (int py = y0; py <= y1; py++) {
			float fy = py + 0.5f;
			for (int px = x0; px <= x1; px++) {
				float fx = px + 0.5f;
				float w0 = ((y[b] - y[c]) * (fx - x[c]) + (x[c] - x[b]) * (fy - y[c])) * inv;
				float w1 = ((y[c] - y[a]) * (fx - x[c]) + (x[a] - x[c]) * (fy - y[c])) * inv;
				float w2 = 1 - w0 - w1;
				if (w0 < -0.001f || w1 < -0.001f || w2 < -0.001f) continue;
				float zz = w0 * z[a] + w1 * z[b] + w2 * z[c];
				int i = py * w + px;
				if (zz >= dep[i]) continue;
				int p;
				if (tex != null) {
					float u = w0 * UV[a][0] + w1 * UV[b][0] + w2 * UV[c][0];
					float v = w0 * UV[a][1] + w1 * UV[b][1] + w2 * UV[c][1];
					int tx = Math.min(T - 1, Math.max(0, (int) (u * T))), ty = Math.min(T - 1, Math.max(0, (int) (v * T)));
					p = tex[ty * T + tx];
					if ((p >>> 24) < 128) continue; // see-through pixel (glass, leaves)
				} else p = flat;
				dep[i] = zz;
				int r = (int) (((p >> 16) & 0xFF) * shade), gg = (int) (((p >> 8) & 0xFF) * shade), bb = (int) ((p & 0xFF) * shade);
				col[i] = 0xFF000000 | (r << 16) | (gg << 8) | bb;
			}
		}
	}
}
