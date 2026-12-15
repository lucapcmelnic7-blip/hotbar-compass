package dev.luca.deflink.cosmetics;

import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * What makes kill effects feel alive: real block pieces that fly, spin, fall and bounce; bursts of light rays;
 * and a quick flash on your screen when a kill happens right next to you.
 */
public final class Juice {
	private Juice() {}

	private static final Random R = new Random();

	// ------------------------------------------------------------------ debris

	private static final class Piece {
		final BlockState state;
		Vec3d pos, vel;
		final float size, spinX, spinY;
		float rx, ry;
		final double floor;
		final long born = System.currentTimeMillis();
		final int life;
		boolean glowing;

		Piece(BlockState state, Vec3d pos, Vec3d vel, float size, double floor, int life) {
			this.state = state; this.pos = pos; this.vel = vel; this.size = size; this.floor = floor; this.life = life;
			spinX = (R.nextFloat() - 0.5f) * 14; spinY = (R.nextFloat() - 0.5f) * 14;
			rx = R.nextFloat() * 6; ry = R.nextFloat() * 6;
		}
	}

	private static final List<Piece> pieces = new ArrayList<>();
	private static long lastFrame = 0;

	/** Throw n pieces of a block out from a point: speed is blocks per second, up is the extra upward push. */
	public static void debris(BlockState st, Vec3d at, int n, double speed, double up, float size, boolean glowing) {
		synchronized (pieces) {
			for (int i = 0; i < n; i++) {
				double a = R.nextDouble() * Math.PI * 2, s = speed * (0.55 + R.nextDouble() * 0.6);
				Vec3d v = new Vec3d(Math.cos(a) * s, up * (0.6 + R.nextDouble() * 0.7), Math.sin(a) * s);
				Piece p = new Piece(st, at.add(0, 0.3, 0), v, size * (0.6f + R.nextFloat() * 0.6f), at.y, 1600 + R.nextInt(900));
				p.glowing = glowing;
				pieces.add(p);
			}
			while (pieces.size() > 160) pieces.remove(0);
		}
	}

	/** Throw one piece with a given velocity (blocks per second). */
	public static void piece(BlockState st, Vec3d at, Vec3d vel, float size, double floor, int lifeMs) {
		synchronized (pieces) {
			pieces.add(new Piece(st, at, vel, size, floor, lifeMs));
			while (pieces.size() > 160) pieces.remove(0);
		}
	}

	static void renderDebris(MatrixStack m, VertexConsumerProvider vcp, Vec3d cam) {
		MinecraftClient mc = MinecraftClient.getInstance();
		long now = System.currentTimeMillis();
		float dt = lastFrame == 0 ? 0.016f : Math.min(0.05f, (now - lastFrame) / 1000f);
		lastFrame = now;
		List<Piece> list;
		synchronized (pieces) {
			pieces.removeIf(p -> now - p.born > p.life);
			list = new ArrayList<>(pieces);
		}
		for (Piece p : list) {
			// physics: gravity, air drag, one bouncy hit on the ground then sliding to a stop
			p.vel = p.vel.add(0, -22 * dt, 0).multiply(1 - 0.6 * dt);
			p.pos = p.pos.add(p.vel.multiply(dt));
			if (p.pos.y < p.floor + p.size / 2) {
				p.pos = new Vec3d(p.pos.x, p.floor + p.size / 2, p.pos.z);
				p.vel = new Vec3d(p.vel.x * 0.55, Math.abs(p.vel.y) > 2 ? -p.vel.y * 0.35 : 0, p.vel.z * 0.55);
			}
			boolean resting = p.vel.lengthSquared() < 0.01;
			if (!resting) { p.rx += p.spinX * dt; p.ry += p.spinY * dt; }
			float age = (now - p.born) / (float) p.life;
			float shrink = age > 0.75f ? 1 - (age - 0.75f) / 0.25f : 1;
			if (shrink <= 0) continue;
			m.push();
			m.translate(p.pos.x - cam.x, p.pos.y - cam.y, p.pos.z - cam.z);
			m.multiply(new Quaternionf().rotationXYZ(p.rx, p.ry, 0));
			float s = p.size * shrink;
			m.scale(s, s, s);
			m.translate(-0.5, -0.5, -0.5);
			int light = p.glowing ? LightmapTextureManager.MAX_LIGHT_COORDINATE : WorldRenderer.getLightmapCoordinates(mc.world, BlockPos.ofFloored(p.pos.add(0, 0.6, 0)));
			mc.getBlockRenderManager().renderBlockAsEntity(p.state, m, vcp, light, OverlayTexture.DEFAULT_UV);
			m.pop();
		}
	}

	// ------------------------------------------------------------------ rays

	/** A burst of light rays around a point, facing the camera, turning and fading. */
	static void rays(MatrixStack m, VertexConsumer vc, int count, float length, float width, int rgb, float alpha, float turn, long seed) {
		Random r = new Random(seed);
		MatrixStack.Entry e = m.peek();
		for (int i = 0; i < count; i++) {
			double a = turn + i * Math.PI * 2 / count + r.nextDouble() * 0.2;
			float len = length * (0.6f + r.nextFloat() * 0.5f);
			float cx = (float) Math.cos(a), cy = (float) Math.sin(a), px = -cy, py = cx;
			int inner = ((int) (alpha * 255) << 24) | rgb, outer = rgb; // fades to nothing at the tip
			float w0 = width * 0.15f, w1 = width;
			vc.vertex(e, px * w0, py * w0, 0).color(inner);
			vc.vertex(e, -px * w0, -py * w0, 0).color(inner);
			vc.vertex(e, cx * len - px * w1, cy * len - py * w1, 0).color(outer);
			vc.vertex(e, cx * len + px * w1, cy * len + py * w1, 0).color(outer);
		}
	}

	static VertexConsumer rayBuffer(VertexConsumerProvider vcp) { return vcp.getBuffer(RenderLayers.lightning()); }

	// ------------------------------------------------------------------ screen flash

	private static int flashColor;
	private static long flashStart;
	private static int flashMs;
	private static float flashStrength;

	/** A short flash on screen, only if the spot is close to me. */
	public static void flash(Vec3d at, int rgb, int ms, float strength) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null) return;
		double d = mc.player.getEntityPos().distanceTo(at);
		if (d > 14) return;
		float k = (float) (1 - d / 14);
		flashColor = rgb & 0xFFFFFF;
		flashStart = System.currentTimeMillis();
		flashMs = ms;
		flashStrength = strength * k;
	}

	public static void renderFlash(DrawContext ctx) {
		if (flashStrength <= 0) return;
		float t = (System.currentTimeMillis() - flashStart) / (float) flashMs;
		if (t >= 1) { flashStrength = 0; return; }
		int a = (int) (flashStrength * (1 - t) * (1 - t) * 150);
		if (a <= 0) return;
		ctx.fill(0, 0, ctx.getScaledWindowWidth(), ctx.getScaledWindowHeight(), (a << 24) | flashColor);
	}

	/** Elastic "pop" curve: shoots past 1 and settles back (0..1 in, about 0..1.2 out). */
	public static float pop(float t) {
		if (t <= 0) return 0;
		if (t >= 1) return 1;
		return (float) (Math.pow(2, -10 * t) * Math.sin((t * 10 - 0.75) * (2 * Math.PI / 3)) + 1);
	}
}
