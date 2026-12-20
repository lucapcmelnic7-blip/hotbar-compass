package dev.defynex.purgatory.client;

import dev.defynex.purgatory.Blocks2;
import dev.defynex.purgatory.Purgatory;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/**
 * Clouds you can walk on, drawn soft: the cloud blocks themselves are invisible, and over them the client lays
 * big overlapping puffs, lit from above and sorted far to near, that drift and breathe a little.
 */
public final class CloudPuffs {
	private CloudPuffs() {}

	private static final Identifier TEX = Identifier.of(Purgatory.MOD_ID, "textures/misc/puff.png");
	private static final int MAX = 7000;

	/** x, y, z, size, tile, brightness. */
	private static final List<float[]> puffs = new ArrayList<>();
	private static int cx = Integer.MIN_VALUE, cz, age;
	private static String dim = "";

	private static boolean cloud(BlockState s) {
		return s.isOf(Blocks2.CLOUD) || s.isOf(Blocks2.CLOUD_SHADE) || s.isOf(Blocks2.MIST);
	}

	public static void tick(MinecraftClient mc) {
		if (mc.world == null || mc.player == null) { puffs.clear(); return; }
		String d = mc.world.getRegistryKey().getValue().toString();
		if (!d.equals("purgatory:sky") && !d.equals("purgatory:mountain")) { puffs.clear(); dim = d; return; }
		int px = (int) Math.floor(mc.player.getX()), pz = (int) Math.floor(mc.player.getZ());
		age++;
		if (d.equals(dim) && Math.abs(px - cx) < 10 && Math.abs(pz - cz) < 10 && age % 60 != 0) return;
		dim = d; cx = px; cz = pz;
		boolean sky = d.equals("purgatory:sky");
		// the Ridge's cloud sea is wide and flat: fewer, bigger puffs reaching much further
		int STEP = sky ? 3 : 4, RADIUS = sky ? 72 : 136;
		// where the clouds lie in each world
		int hi = sky ? 140 : 162, lo = sky ? 88 : 130;
		puffs.clear();
		BlockPos.Mutable m = new BlockPos.Mutable();
		int gx0 = Math.floorDiv(px - RADIUS, STEP), gz0 = Math.floorDiv(pz - RADIUS, STEP);
		for (int gx = gx0; gx <= gx0 + 2 * RADIUS / STEP; gx++) for (int gz = gz0; gz <= gz0 + 2 * RADIUS / STEP; gz++) {
			long h = hash(gx, gz);
			int x = gx * STEP + (int) (h & 1), z = gz * STEP + (int) ((h >> 1) & 1);
			if ((x - px) * (x - px) + (z - pz) * (z - pz) > RADIUS * RADIUS) continue;
			if (!mc.world.isChunkLoaded(x >> 4, z >> 4)) continue;
			int top = Integer.MIN_VALUE, bottom = 0;
			for (int y = hi; y >= lo; y--) {
				boolean c = cloud(mc.world.getBlockState(m.set(x, y, z)));
				if (c && top == Integer.MIN_VALUE) top = y;
				if (top != Integer.MIN_VALUE) { if (c) bottom = y; else break; }
			}
			if (top == Integer.MIN_VALUE) continue;
			float tile = (h >> 3) & 3;
			float jitter = ((h >> 8) & 255) / 255f;
			// the top surface: puffs a little above the blocks, so their soft edges cover the block edges
			if (!sky) {
				// out over the sea the puffs grow, so the far cloud reads as one soft floor
				float far = (float) Math.sqrt((x - px) * (x - px) + (z - pz) * (z - pz)) / RADIUS;
				puffs.add(new float[]{x + 0.5f, top + 0.2f + jitter * 0.8f, z + 0.5f, 7.5f + jitter * 2f + far * 5f, tile, 0.97f});
				if (puffs.size() >= MAX) break;
				continue;
			}
			puffs.add(new float[]{x + 0.5f, top + 0.55f + jitter * 0.5f, z + 0.5f, 4.6f + jitter * 1.6f, tile, 1f});
			// tall heaps get puffs down their sides too, darker lower down
			for (int y = top - 3; y > bottom + 1; y -= 3)
				puffs.add(new float[]{x + 0.5f, y + 0.5f, z + 0.5f, 4.2f + jitter, (tile + 1) % 4, 0.8f + 0.2f * (y - bottom) / Math.max(1, top - bottom)});
			if (puffs.size() >= MAX) break;
		}
	}

	private static long hash(int a, int b) {
		long h = a * 0x9E3779B97F4A7C15L ^ b * 0xC2B2AE3D27D4EB4FL;
		h ^= h >>> 31; h *= 0xBF58476D1CE4E5B9L; h ^= h >>> 27;
		return h & Long.MAX_VALUE;
	}

	public static void render(WorldRenderContext ctx) {
		if (puffs.isEmpty()) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		var camera = mc.gameRenderer.getCamera();
		Vec3d cam = camera.getCameraPos();
		float t = (mc.world.getTime() + mc.getRenderTickCounter().getTickProgress(true)) / 20f;
		// far to near, so the soft edges blend over each other properly
		List<float[]> order = new ArrayList<>(puffs);
		order.sort((a, b) -> Double.compare(d2(b, cam), d2(a, cam)));
		var rot = camera.getRotation();
		org.joml.Vector3f right = rot.transform(new org.joml.Vector3f(1, 0, 0)), up = rot.transform(new org.joml.Vector3f(0, 1, 0));
		VertexConsumer vc = ctx.consumers().getBuffer(RenderLayers.entityTranslucent(TEX));
		Matrix4f mat = ctx.matrices().peek().getPositionMatrix();
		for (float[] p : order) {
			double dist = Math.sqrt(d2(p, cam));
			// breathe: each puff swells and drifts a touch on its own rhythm
			float ph = p[0] * 0.37f + p[2] * 0.21f;
			float s = p[3] * (1f + 0.06f * (float) Math.sin(t * 0.35f + ph)) * 0.5f;
			float x = (float) (p[0] - cam.x + 0.25f * Math.sin(t * 0.12f + ph)), y = (float) (p[1] - cam.y), z = (float) (p[2] - cam.z + 0.25f * Math.cos(t * 0.1f + ph));
			// fade the very nearest puffs so you can see your feet
			float a = (float) Math.min(1, Math.max(0.12, (dist - 1.2) / 3.5));
			float b = p[5];
			int tile = (int) p[4];
			float u0 = (tile % 2) * 0.5f, v0 = (tile / 2) * 0.5f, u1 = u0 + 0.5f, v1 = v0 + 0.5f;
			float rx = right.x * s, ry = right.y * s, rz = right.z * s, ux = up.x * s, uy = up.y * s, uz = up.z * s;
			put(vc, mat, x - rx - ux, y - ry - uy, z - rz - uz, u0, v1, b * 0.92f, a);
			put(vc, mat, x + rx - ux, y + ry - uy, z + rz - uz, u1, v1, b * 0.92f, a);
			put(vc, mat, x + rx + ux, y + ry + uy, z + rz + uz, u1, v0, b, a);
			put(vc, mat, x - rx + ux, y - ry + uy, z - rz + uz, u0, v0, b, a);
		}
	}

	private static double d2(float[] p, Vec3d c) {
		double dx = p[0] - c.x, dy = p[1] - c.y, dz = p[2] - c.z;
		return dx * dx + dy * dy + dz * dz;
	}

	private static void put(VertexConsumer vc, Matrix4f m, float x, float y, float z, float u, float v, float b, float a) {
		vc.vertex(m, x, y, z).color(b, b, Math.min(1f, b * 1.02f), a).texture(u, v).overlay(OverlayTexture.DEFAULT_UV).light(0xF000F0).normal(0, 1, 0);
	}
}
