package dev.luca.deflink.cosmetics;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Deflink's own smooth particles (like Essential's): soft glowing sprites that move every frame (not every tick),
 * grow, shrink, spin, twinkle and fade, plus decals on the ground and ribbons. Used by trails, wings, body effects.
 */
public final class SoftFx {
	private SoftFx() {}

	public static final Identifier TEX = Identifier.of("deflink", "textures/fx/soft.png");
	public static final int DOT = 0, STAR = 1, RING = 2, SMOKE = 3, FLAME = 4, FEATHER = 5, PETAL = 6, COIN = 7, HEART = 8,
			SNOW = 9, STREAK = 10, FOOT = 11, SHADOW = 12, SOUL = 13, RAINBOW = 14, RUNE = 15,
			ZED = 16, NOTE = 17, POP = 18, DROP = 19, BOLT = 23;
	static final Random R = new Random();

	public static final class P {
		boolean dead;
		public double x, y, z, vx, vy, vz;
		public float age, life = 1, size0 = 0.1f, size1 = 0.1f, gravity, drag = 0.98f, roll, spin, twinkle;
		public int sprite = DOT, color = 0xFFFFFF, color1 = -1;
		public float alpha = 1;
		public boolean glow = true, decal, bounce, splat;
		public float yaw; // for decals
		public Runnable onLand;

		public P vel(double a, double b, double c) { vx = a; vy = b; vz = c; return this; }
		public P size(float a, float b) { size0 = a; size1 = b; return this; }
		public P life(float s) { life = s; return this; }
		public P col(int c) { color = c & 0xFFFFFF; return this; }
		public P fade(int c) { color1 = c & 0xFFFFFF; return this; }
		public P grav(float g) { gravity = g; return this; }
		public P drag(float d) { drag = d; return this; }
		public P spin(float s) { spin = s; roll = R.nextFloat() * 6.28f; return this; }
		public P lit() { glow = false; return this; }
		public P tw(float t) { twinkle = t; return this; }
		public P a(float al) { alpha = al; return this; }
	}

	private static final List<P> LIST = new ArrayList<>();
	/** Particle budget: fewer when the game is struggling, so effects never cost frames. */
	private static volatile int cap = 1200;

	private static long last;

	public static P add(int sprite, double x, double y, double z) {
		P p = new P();
		p.sprite = sprite;
		p.x = x; p.y = y; p.z = z;
		synchronized (LIST) {
			if (LIST.size() >= cap) return p; // full: drop new ones (cheap) instead of shifting the whole list
			LIST.add(p);
		}
		return p;
	}

	/** A flat decal lying on the ground (footprints, shadows). */
	public static P decal(int sprite, double x, double y, double z, float yaw, float size, float life, int color, boolean glow) {
		P p = add(sprite, x, y, z).size(size, size).life(life).col(color);
		p.decal = true;
		p.yaw = yaw;
		p.glow = glow;
		p.drag = 1;
		return p;
	}

	public static int count() { synchronized (LIST) { return LIST.size(); } }

	private static float clamp01(float f) { return f < 0 ? 0 : f > 1 ? 1 : f; }

	private static int lerpRgb(int a, int b, float t) {
		int r = (int) (((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
		int g = (int) (((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
		int bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * t);
		return (r << 16) | (g << 8) | bl;
	}

	public static void render(MatrixStack m, VertexConsumerProvider vcp, Vec3d cam) {
		MinecraftClient mc = MinecraftClient.getInstance();
		long now = System.nanoTime();
		float dt = last == 0 ? 0 : Math.min(0.1f, (now - last) / 1e9f);
		last = now;
		if (mc.isPaused()) dt = 0;
		int fps = mc.getCurrentFps();
		cap = fps < 40 ? 250 : fps < 80 ? 600 : 1200;
		if (mc.world == null) { synchronized (LIST) { LIST.clear(); } return; }
		final float dtf = dt;
		dev.luca.deflink.util.Safe.run("fx: ribbons", () -> Ribbons.render(m, vcp, cam, dtf));
		List<P> list;
		synchronized (LIST) {
			list = new ArrayList<>(LIST);
		}
		if (list.isEmpty()) return;
		Camera camera = mc.gameRenderer.getCamera();
		Quaternionf rot = camera.getRotation();
		Vector3f right = new Vector3f(1, 0, 0).rotate(rot), up = new Vector3f(0, 1, 0).rotate(rot);
		VertexConsumer glow = vcp.getBuffer(RenderLayers.eyes(TEX));
		boolean anyDead = false;
		Vector3f fwd = new Vector3f(0, 0, -1).rotate(rot);
		List<P> lit = new ArrayList<>();
		float step = dt * 20; // in ticks
		for (P p : list) {
			p.age += dt;
			if (p.age >= p.life) { p.dead = true; anyDead = true; continue; }
			if (step > 0) {
				p.vy -= p.gravity * step;
				float d = (float) Math.pow(p.drag, step);
				p.vx *= d; p.vy *= d; p.vz *= d;
				double ny = p.y + p.vy * step;
				if ((p.bounce || p.splat || p.onLand != null) && p.vy < 0) {
					BlockPos bp = BlockPos.ofFloored(p.x, ny, p.z);
					var shape = mc.world.getBlockState(bp).getCollisionShape(mc.world, bp);
					if (!shape.isEmpty()) {
						double top = bp.getY() + shape.getMax(net.minecraft.util.math.Direction.Axis.Y);
						if (ny < top) {
							ny = top + 0.01;
							if (p.onLand != null) { Runnable r = p.onLand; p.onLand = null; r.run(); }
							if (p.splat) { p.dead = true; anyDead = true; continue; }
							p.vy = -p.vy * 0.35;
							p.vx *= 0.6; p.vz *= 0.6;
						}
					}
				}
				p.x += p.vx * step; p.y = ny; p.z += p.vz * step;
				p.roll += p.spin * step;
			}
			// not drawn when far away or behind the camera (still simulated)
			double dx = p.x - cam.x, dy = p.y - cam.y, dz = p.z - cam.z;
			double d2 = dx * dx + dy * dy + dz * dz;
			if (d2 > 64 * 64 || (d2 > 4 && dx * fwd.x + dy * fwd.y + dz * fwd.z < 0)) continue;
			if (!p.glow) { lit.add(p); continue; }
			draw(m, glow, p, cam, right, up, true);
		}
		if (!lit.isEmpty()) {
			VertexConsumer vc = vcp.getBuffer(RenderLayers.entityTranslucent(TEX));
			for (P p : lit) draw(m, vc, p, cam, right, up, false);
		}
		if (anyDead) synchronized (LIST) { LIST.removeIf(q -> q.dead); }
	}

	private static void draw(MatrixStack m, VertexConsumer vc, P p, Vec3d cam, Vector3f right, Vector3f up, boolean glow) {
		float t = p.age / p.life;
		float size = p.size0 + (p.size1 - p.size0) * t;
		if (p.twinkle > 0) size *= 1 - p.twinkle * 0.5f * (1 + (float) Math.sin(p.age * 18 + p.roll * 3));
		// fade in quickly, out smoothly
		float a = p.alpha * clamp01(t / 0.08f) * clamp01((1 - t) / 0.35f);
		int rgb = p.color1 >= 0 ? lerpRgb(p.color, p.color1, t) : p.color;
		float u0 = (p.sprite % 4) / 4f, v0 = (p.sprite / 4) / 4f, u1 = u0 + 0.25f, v1 = v0 + 0.25f;
		float cx = (float) (p.x - cam.x), cy = (float) (p.y - cam.y), cz = (float) (p.z - cam.z);
		// right at the lens a particle fills the whole screen: skip it, and thin out the ones just past it
		float d2 = cx * cx + cy * cy + cz * cz;
		if (d2 < 0.6f * 0.6f) return;
		if (d2 < 1.2f * 1.2f) a *= (float) (Math.sqrt(d2) - 0.6) / 0.6f;
		MatrixStack.Entry e = m.peek();
		int argb;
		int light = LightmapTextureManager.MAX_LIGHT_COORDINATE;
		if (glow) {
			// the glowing layer adds light: fade by darkening
			int r = (int) (((rgb >> 16) & 255) * a), g = (int) (((rgb >> 8) & 255) * a), b = (int) ((rgb & 255) * a);
			argb = 0xFF000000 | (r << 16) | (g << 8) | b;
		} else {
			argb = ((int) (a * 255) << 24) | rgb;
			MinecraftClient mc = MinecraftClient.getInstance();
			light = mc.world == null ? light : net.minecraft.client.render.WorldRenderer.getLightmapCoordinates(mc.world, BlockPos.ofFloored(p.x, p.y, p.z));
		}
		float rx, ry, rz, ux, uy, uz;
		if (p.decal) {
			float c = (float) Math.cos(p.yaw), s = (float) Math.sin(p.yaw);
			rx = c * size; ry = 0; rz = s * size;
			ux = -s * size; uy = 0; uz = c * size;
		} else if (p.sprite == STREAK) {
			// stretched along its motion as seen on screen
			float vx = (float) p.vx, vy = (float) p.vy, vz = (float) p.vz;
			float sr = vx * right.x + vy * right.y + vz * right.z, su = vx * up.x + vy * up.y + vz * up.z;
			float ang = (float) Math.atan2(su, sr);
			float len = size * (1.5f + Math.min(4f, (float) Math.sqrt(vx * vx + vy * vy + vz * vz) * 12));
			float c = (float) Math.cos(ang), s = (float) Math.sin(ang);
			rx = (right.x * c + up.x * s) * len; ry = (right.y * c + up.y * s) * len; rz = (right.z * c + up.z * s) * len;
			ux = (-right.x * s + up.x * c) * size * 0.5f; uy = (-right.y * s + up.y * c) * size * 0.5f; uz = (-right.z * s + up.z * c) * size * 0.5f;
		} else {
			float c = (float) Math.cos(p.roll), s = (float) Math.sin(p.roll);
			float flip = p.sprite == COIN ? (float) Math.cos(p.roll * 2.3f) : 1; // coins turn over as they fly
			rx = (right.x * c + up.x * s) * size * flip; ry = (right.y * c + up.y * s) * size * flip; rz = (right.z * c + up.z * s) * size * flip;
			ux = (-right.x * s + up.x * c) * size; uy = (-right.y * s + up.y * c) * size; uz = (-right.z * s + up.z * c) * size;
		}
		vert(vc, e, cx - rx - ux, cy - ry - uy, cz - rz - uz, u0, v1, argb, light);
		vert(vc, e, cx + rx - ux, cy + ry - uy, cz + rz - uz, u1, v1, argb, light);
		vert(vc, e, cx + rx + ux, cy + ry + uy, cz + rz + uz, u1, v0, argb, light);
		vert(vc, e, cx - rx + ux, cy - ry + uy, cz - rz + uz, u0, v0, argb, light);
		if (p.decal) {
			vert(vc, e, cx - rx + ux, cy - ry + uy, cz - rz + uz, u0, v0, argb, light);
			vert(vc, e, cx + rx + ux, cy + ry + uy, cz + rz + uz, u1, v0, argb, light);
			vert(vc, e, cx + rx - ux, cy + ry - uy, cz + rz - uz, u1, v1, argb, light);
			vert(vc, e, cx - rx - ux, cy - ry - uy, cz - rz - uz, u0, v1, argb, light);
		}
	}

	/** v runs 0..1 over the first four rows of the sheet, 1..2 over the rest. */
	static void vert(VertexConsumer vc, MatrixStack.Entry e, float x, float y, float z, float u, float v, int argb, int light) {
		vc.vertex(e, x, y, z).color(argb).texture(u, v * 0.5f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, 0, 1, 0);
	}
}
