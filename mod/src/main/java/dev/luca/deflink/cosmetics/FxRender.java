package dev.luca.deflink.cosmetics;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Shapes drawn in the world for kill effects and emotes, so they don't depend on particles alone:
 * shockwave rings on the ground, blood splats, bright flashes, light pillars and lightning bolts.
 */
public final class FxRender {
	private FxRender() {}

	public enum Kind { RING, SPLAT, GLOW, PILLAR, BOLT }

	record Fx(Kind kind, Vec3d pos, long start, int ms, int color, float size, long seed) {}

	private static final List<Fx> FX = new ArrayList<>();
	private static final Identifier RING = Identifier.of("deflink", "textures/fx/ring.png");
	private static final Identifier GLOW = Identifier.of("deflink", "textures/fx/glow.png");
	private static final Identifier SPLAT = Identifier.of("deflink", "textures/fx/splat.png");

	public static void add(Kind k, Vec3d pos, int ms, int rgb, float size) {
		synchronized (FX) {
			if (FX.size() > 64) FX.remove(0);
			FX.add(new Fx(k, pos, System.currentTimeMillis(), ms, rgb & 0xFFFFFF, size, new Random().nextLong()));
		}
	}

	public static void render(WorldRenderContext ctx) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null) { synchronized (FX) { FX.clear(); } return; }
		if (dev.luca.deflink.config.Config.get().panicHidden) return;
		MatrixStack m = ctx.matrices();
		VertexConsumerProvider vcp = ctx.consumers();
		if (m == null || vcp == null) return;
		Vec3d cam = mc.gameRenderer.getCamera().getCameraPos();
		float camYaw = mc.gameRenderer.getCamera().getYaw();
		long now = System.currentTimeMillis();
		List<Fx> list;
		synchronized (FX) {
			FX.removeIf(f -> now - f.start > f.ms);
			list = new ArrayList<>(FX);
		}
		int light = LightmapTextureManager.MAX_LIGHT_COORDINATE;
		for (Fx f : list) {
			float t = (now - f.start) / (float) f.ms; // 0..1
			m.push();
			m.translate(f.pos.x - cam.x, f.pos.y - cam.y, f.pos.z - cam.z);
			switch (f.kind) {
				case RING -> {
					// grows fast, then fades
					float r = f.size * (float) (1 - Math.pow(1 - t, 3));
					int a = (int) (230 * (1 - t));
					m.translate(0, 0.06, 0);
					flat(m, vcp.getBuffer(RenderLayers.text(RING)), r, (a << 24) | f.color, light);
				}
				case SPLAT -> {
					float grow = Math.min(1f, t * 8f);
					float r = f.size * (0.4f + 0.6f * grow);
					int a = (int) (220 * (t < 0.7f ? 1 : (1 - t) / 0.3f));
					m.translate(0, 0.03, 0);
					m.multiply(new Quaternionf().rotationY((f.seed & 1023) / 163f));
					flat(m, vcp.getBuffer(RenderLayers.text(SPLAT)), r, (a << 24) | f.color, light);
				}
				case GLOW -> {
					float s = f.size * (0.6f + 0.6f * t);
					float b = 1 - t;
					m.multiply(mc.gameRenderer.getCamera().getRotation());
					quad(m, vcp.getBuffer(RenderLayers.eyes(GLOW)), -s, -s, s, s, dim(f.color, b), light);
				}
				case PILLAR -> {
					float b = t < 0.15f ? t / 0.15f : (1 - t) / 0.85f;
					float w = f.size * (1 - t * 0.6f);
					// face the camera around the vertical axis only
					m.multiply(new Quaternionf().rotationY((float) Math.toRadians(-camYaw)));
					quad(m, vcp.getBuffer(RenderLayers.eyes(GLOW)), -w, 0, w, 12, dim(f.color, b), light);
				}
				case BOLT -> {
					float b = t < 0.6f ? (((now / 60) & 1) == 0 ? 1f : 0.55f) : (1 - t) / 0.4f;
					bolt(m, vcp.getBuffer(RenderLayers.lightning()), f.seed, f.size, dim(f.color, b));
				}
			}
			m.pop();
		}
		dev.luca.deflink.util.Safe.run("fx: kill effects", () -> KillEffects.render(m, vcp, cam));
		dev.luca.deflink.util.Safe.run("fx: particles+ribbons", () -> SoftFx.render(m, vcp, cam));
		dev.luca.deflink.util.Safe.run("fx: body", () -> BodyFx.render(m, vcp, cam));
	}

	private static int dim(int rgb, float b) {
		b = Math.max(0, Math.min(1, b));
		int r = (int) (((rgb >> 16) & 255) * b), g = (int) (((rgb >> 8) & 255) * b), bl = (int) ((rgb & 255) * b);
		return 0xFF000000 | (r << 16) | (g << 8) | bl;
	}

	/** A flat square on the ground (both sides). */
	private static void flat(MatrixStack m, VertexConsumer vc, float r, int argb, int light) {
		MatrixStack.Entry e = m.peek();
		vc.vertex(e, -r, 0, -r).color(argb).texture(0, 0).light(light);
		vc.vertex(e, -r, 0, r).color(argb).texture(0, 1).light(light);
		vc.vertex(e, r, 0, r).color(argb).texture(1, 1).light(light);
		vc.vertex(e, r, 0, -r).color(argb).texture(1, 0).light(light);
		vc.vertex(e, r, 0, -r).color(argb).texture(1, 0).light(light);
		vc.vertex(e, r, 0, r).color(argb).texture(1, 1).light(light);
		vc.vertex(e, -r, 0, r).color(argb).texture(0, 1).light(light);
		vc.vertex(e, -r, 0, -r).color(argb).texture(0, 0).light(light);
	}

	/** An upright square (entity vertex format, used for glowing layers). */
	private static void quad(MatrixStack m, VertexConsumer vc, float x0, float y0, float x1, float y1, int argb, int light) {
		MatrixStack.Entry e = m.peek();
		v(vc, e, x0, y0, 0, 1, argb, light);
		v(vc, e, x1, y0, 1, 1, argb, light);
		v(vc, e, x1, y1, 1, 0, argb, light);
		v(vc, e, x0, y1, 0, 0, argb, light);
		v(vc, e, x0, y1, 0, 0, argb, light);
		v(vc, e, x1, y1, 1, 0, argb, light);
		v(vc, e, x1, y0, 1, 1, argb, light);
		v(vc, e, x0, y0, 0, 1, argb, light);
	}

	private static void v(VertexConsumer vc, MatrixStack.Entry e, float x, float y, float u, float vv, int argb, int light) {
		vc.vertex(e, x, y, 0).color(argb).texture(u, vv).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, 0, 0, 1);
	}

	/** A jagged lightning bolt from the sky down to the spot, with a couple of side branches. */
	private static void bolt(MatrixStack m, VertexConsumer vc, long seed, float height, int argb) {
		Random r = new Random(seed);
		MatrixStack.Entry e = m.peek();
		float x = 0, z = 0;
		float step = height / 14f;
		for (int i = 0; i < 14; i++) {
			float y0 = height - i * step, y1 = y0 - step;
			float nx = i == 13 ? 0 : x + (r.nextFloat() - 0.5f) * 1.2f, nz = i == 13 ? 0 : z + (r.nextFloat() - 0.5f) * 1.2f;
			seg(vc, e, x, y0, z, nx, y1, nz, 0.16f, argb);
			seg(vc, e, x, y0, z, nx, y1, nz, 0.06f, 0xFFFFFFFF);
			if (i > 2 && i < 11 && r.nextInt(4) == 0) {
				float bx = nx, bz = nz, by = y1;
				for (int k = 0; k < 4; k++) {
					float ex = bx + (r.nextFloat() - 0.5f) * 1.6f, ez = bz + (r.nextFloat() - 0.5f) * 1.6f;
					seg(vc, e, bx, by, bz, ex, by - step * 0.8f, ez, 0.07f, argb);
					bx = ex; bz = ez; by -= step * 0.8f;
				}
			}
			x = nx; z = nz;
		}
	}

	/** One bolt segment as two crossed quads, so it looks solid from every side. */
	private static void seg(VertexConsumer vc, MatrixStack.Entry e, float x0, float y0, float z0, float x1, float y1, float z1, float w, int c) {
		vc.vertex(e, x0 - w, y0, z0).color(c);
		vc.vertex(e, x0 + w, y0, z0).color(c);
		vc.vertex(e, x1 + w, y1, z1).color(c);
		vc.vertex(e, x1 - w, y1, z1).color(c);
		vc.vertex(e, x0, y0, z0 - w).color(c);
		vc.vertex(e, x0, y0, z0 + w).color(c);
		vc.vertex(e, x1, y1, z1 + w).color(c);
		vc.vertex(e, x1, y1, z1 - w).color(c);
	}
}
