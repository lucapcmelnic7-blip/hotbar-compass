package dev.luca.deflink.cosmetics;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/** Whole-body effects: glowing outline, sprint afterimages, glowing footprints, soul shadow. */
public final class BodyFx {
	private BodyFx() {}

	private static final Random R = new Random();

	// ------------------------------------------------------------------ outline

	/** The outline colour for this player (0 = none). Only when you can actually see them, so it never shows through walls. */
	public static int outline(PlayerEntity p) {
		Profile pr = Cosmetics.of(p.getUuid());
		if (pr == null || !"outline".equals(pr.get(Catalog.Slot.BODY)) || p.isInvisible()) return 0;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null) return 0;
		if (p != mc.player && (p.squaredDistanceTo(mc.player) > 32 * 32 || !mc.player.canSee(p))) return 0;
		float h = (System.currentTimeMillis() % 4000) / 4000f;
		return MathHelper.hsvToRgb(h, 0.55f, 1f) & 0xFFFFFF;
	}

	// ------------------------------------------------------------------ per tick

	private static final Map<UUID, double[]> LAST_STEP = new HashMap<>();
	private static final Map<UUID, Boolean> FOOT = new HashMap<>();

	static void tick(MinecraftClient mc, PlayerEntity p, String fx, int tick) {
		if (fx.isEmpty()) return;
		switch (fx) {
			case "footprints" -> {
				if (!p.isOnGround() && !(Math.abs(CosmeticParticles.vel(p).y) < 0.01 && !mc.world.isAir(p.getBlockPos().down()) && p.getY() - Math.floor(p.getY()) < 0.05)) return;
				double[] l = LAST_STEP.get(p.getUuid());
				double dx = l == null ? 99 : p.getX() - l[0], dz = l == null ? 99 : p.getZ() - l[1];
				if (dx * dx + dz * dz < 0.55 * 0.55) return;
				LAST_STEP.put(p.getUuid(), new double[]{p.getX(), p.getZ()});
				boolean left = FOOT.merge(p.getUuid(), true, (a, b) -> !a);
				float yaw = (float) Math.toRadians(p.getBodyYaw());
				double side = left ? 0.13 : -0.13;
				double x = p.getX() + Math.cos(yaw) * side, z = p.getZ() + Math.sin(yaw) * side;
				float hue = (System.currentTimeMillis() % 6000) / 6000f;
				SoftFx.P d = SoftFx.decal(SoftFx.FOOT, x, p.getY() + 0.02, z, yaw + (float) Math.PI, 0.16f, 4.5f,
						MathHelper.hsvToRgb(0.5f + hue * 0.2f, 0.6f, 1f), true);
				d.size1 = 0.13f;
				SoftFx.add(SoftFx.DOT, x, p.getY() + 0.05, z).size(0.22f, 0.05f).life(0.5f).col(0x60E0FF).a(0.6f);
			}
			case "soul_shadow" -> {
				if (tick % 3 == 0) {
					double a = R.nextDouble() * Math.PI * 2, r = 0.2 + R.nextDouble() * 0.35;
					SoftFx.add(SoftFx.SOUL, p.getX() + Math.cos(a) * r, p.getY() + 0.05, p.getZ() + Math.sin(a) * r).vel(0, 0.025 + R.nextDouble() * 0.02, 0)
							.size(0.12f, 0.05f).life(1.1f).col(0x60D8FF).fade(0x2050A0);
				}
				if (tick % 5 == 0) {
					double a = R.nextDouble() * Math.PI * 2;
					SoftFx.add(SoftFx.SMOKE, p.getX() + Math.cos(a) * 0.3, p.getY() + 0.1, p.getZ() + Math.sin(a) * 0.3).vel(0, 0.008, 0)
							.size(0.2f, 0.45f).life(1.4f).col(0x0A0A14).lit().a(0.4f).spin(0.02f);
				}
			}
			case "ghosts" -> {
				if (p.isSprinting() && tick % 2 == 0 && p instanceof AbstractClientPlayerEntity cp) addGhost(cp);
			}
			default -> {}
		}
	}

	// ------------------------------------------------------------------ afterimages

	private record Ghost(boolean mine, Vec3d pos, float bodyYaw, float headYaw, float pitch, float limb, float amp, Identifier skin, long t, int color) {}

	private static final List<Ghost> GHOSTS = new ArrayList<>();

	/** Screenshot test: leave an afterimage now. */
	public static void testGhost(AbstractClientPlayerEntity p) { addGhost(p); }

	private static void addGhost(AbstractClientPlayerEntity p) {
		float hue = (System.currentTimeMillis() % 3000) / 3000f;
		Ghost g = new Ghost(p == MinecraftClient.getInstance().player, p.getEntityPos(), p.getBodyYaw(), p.getHeadYaw(), p.getPitch(), p.limbAnimator.getAnimationProgress(),
				p.limbAnimator.getAmplitude(1), p.getSkin().body().texturePath(), System.currentTimeMillis(), MathHelper.hsvToRgb(0.5f + hue * 0.25f, 0.5f, 1f));
		synchronized (GHOSTS) {
			if (GHOSTS.size() > 40) GHOSTS.remove(0);
			GHOSTS.add(g);
		}
	}

	// ------------------------------------------------------------------ per frame

	public static void render(MatrixStack m, VertexConsumerProvider vcp, Vec3d cam) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null) return;
		long now = System.currentTimeMillis();
		int full = LightmapTextureManager.MAX_LIGHT_COORDINATE;
		// soul shadows: a dark pool under the feet that breathes
		float td = mc.getRenderTickCounter().getTickProgress(false);
		for (PlayerEntity p : mc.world.getPlayers()) {
			Profile pr = Cosmetics.of(p.getUuid());
			if (pr == null || !"soul_shadow".equals(pr.get(Catalog.Slot.BODY)) || p.isInvisible()) continue;
			if (p.squaredDistanceTo(mc.player) > 48 * 48) continue;
			Vec3d pos = p.getLerpedPos(td);
			float pulse = 0.85f + 0.15f * (float) Math.sin(now / 300.0);
			VertexConsumer vc = vcp.getBuffer(RenderLayers.entityTranslucent(SoftFx.TEX));
			flat(m, vc, pos.subtract(cam).add(0, 0.015, 0), 0.75f * pulse, SoftFx.SHADOW, 0xC0000000, net.minecraft.client.render.WorldRenderer.getLightmapCoordinates(mc.world, p.getBlockPos()), now / 2000f);
			VertexConsumer g = vcp.getBuffer(RenderLayers.eyes(SoftFx.TEX));
			int k = (int) (90 * pulse);
			flat(m, g, pos.subtract(cam).add(0, 0.02, 0), 0.62f * pulse, SoftFx.RUNE, 0xFF000000 | (k / 3 << 16) | (k << 8) | k, full, -now / 1500f);
		}
		List<Ghost> list;
		synchronized (GHOSTS) {
			GHOSTS.removeIf(gh -> now - gh.t > 450);
			list = new ArrayList<>(GHOSTS);
		}
		boolean firstPerson = mc.options.getPerspective().isFirstPerson();
		for (Ghost gh : list) {
			// never in your own face: your afterimages only show in F5, and none right at the camera
			if (gh.mine && firstPerson) continue;
			if (gh.pos.add(0, 1, 0).squaredDistanceTo(cam) < 2.2 * 2.2) continue;
			float a = 1 - (now - gh.t) / 450f;
			int col = ((int) (a * a * 150) << 24) | (gh.color & 0xFFFFFF);
			VertexConsumer vc = vcp.getBuffer(RenderLayers.entityTranslucentEmissive(gh.skin));
			m.push();
			m.translate(gh.pos.x - cam.x, gh.pos.y - cam.y, gh.pos.z - cam.z);
			m.multiply(new Quaternionf().rotationY((float) Math.toRadians(180 - gh.bodyYaw)));
			m.scale(-0.9375f, -0.9375f, 0.9375f);
			m.translate(0, -1.501f, 0);
			drawPlayer(m, vc, gh, col, full);
			m.pop();
		}
	}

	private static void flat(MatrixStack m, VertexConsumer vc, Vec3d c, float s, int sprite, int argb, int light, float rot) {
		float u0 = (sprite % 4) / 4f, v0 = (sprite / 4) / 4f, u1 = u0 + 0.25f, v1 = v0 + 0.25f;
		float cs = (float) Math.cos(rot) * s, sn = (float) Math.sin(rot) * s;
		MatrixStack.Entry e = m.peek();
		float x = (float) c.x, y = (float) c.y, z = (float) c.z;
		SoftFx.vert(vc, e, x - cs + sn, y, z - sn - cs, u0, v0, argb, light);
		SoftFx.vert(vc, e, x - cs - sn, y, z - sn + cs, u0, v1, argb, light);
		SoftFx.vert(vc, e, x + cs - sn, y, z + sn + cs, u1, v1, argb, light);
		SoftFx.vert(vc, e, x + cs + sn, y, z + sn - cs, u1, v0, argb, light);
		// and the other side, so it shows from any angle
		SoftFx.vert(vc, e, x + cs + sn, y, z + sn - cs, u1, v0, argb, light);
		SoftFx.vert(vc, e, x + cs - sn, y, z + sn + cs, u1, v1, argb, light);
		SoftFx.vert(vc, e, x - cs - sn, y, z - sn + cs, u0, v1, argb, light);
		SoftFx.vert(vc, e, x - cs + sn, y, z - sn - cs, u0, v0, argb, light);
	}

	private static void drawPlayer(MatrixStack m, VertexConsumer vc, Ghost g, int col, int light) {
		float swing = (float) Math.cos(g.limb * 0.6662f) * g.amp;
		float head = g.headYaw - g.bodyYaw;
		// head, body, arms, legs (standard skin layout)
		part(m, vc, 0, 0, 0, g.pitch, head, -4, -8, -4, 8, 8, 8, 0, 0, col, light);
		part(m, vc, 0, 0, 0, 0, 0, -4, 0, -2, 8, 12, 4, 16, 16, col, light);
		part(m, vc, -5, 2, 0, swing * 1.0f * 57.3f * 0.8f, 0, -3, -2, -2, 4, 12, 4, 40, 16, col, light);
		part(m, vc, 5, 2, 0, -swing * 1.0f * 57.3f * 0.8f, 0, -1, -2, -2, 4, 12, 4, 32, 48, col, light);
		part(m, vc, -1.9f, 12, 0, -swing * 1.4f * 57.3f * 0.8f, 0, -2, 0, -2, 4, 12, 4, 0, 16, col, light);
		part(m, vc, 1.9f, 12, 0, swing * 1.4f * 57.3f * 0.8f, 0, -2, 0, -2, 4, 12, 4, 16, 48, col, light);
	}

	private static void part(MatrixStack m, VertexConsumer vc, float px, float py, float pz, float pitch, float yaw,
							 float x, float y, float z, float w, float h, float d, int u, int v, int col, int light) {
		m.push();
		m.translate(px / 16f, py / 16f, pz / 16f);
		m.multiply(new Quaternionf().rotationYXZ((float) Math.toRadians(yaw), (float) Math.toRadians(pitch), 0));
		MatrixStack.Entry e = m.peek();
		float x0 = x / 16f, y0 = y / 16f, z0 = z / 16f, x1 = (x + w) / 16f, y1 = (y + h) / 16f, z1 = (z + d) / 16f;
		// u,v layout: top (u+d, v), bottom (u+d+w, v), right (u, v+d), front (u+d, v+d), left (u+d+w, v+d), back (u+d+w+d, v+d)
		face(vc, e, x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0, u + d, v + d, w, h, col, light, 0, 0, -1);           // front (-z)
		face(vc, e, x1, y0, z1, x0, y0, z1, x0, y1, z1, x1, y1, z1, u + d + w + d, v + d, w, h, col, light, 0, 0, 1);  // back
		face(vc, e, x0, y0, z1, x0, y0, z0, x0, y1, z0, x0, y1, z1, u, v + d, d, h, col, light, -1, 0, 0);             // right side (-x)
		face(vc, e, x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0, u + d + w, v + d, d, h, col, light, 1, 0, 0);      // left side
		face(vc, e, x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0, u + d, v, w, d, col, light, 0, -1, 0);             // top
		face(vc, e, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, u + d + w, v, w, d, col, light, 0, 1, 0);          // bottom
		m.pop();
	}

	private static void face(VertexConsumer vc, MatrixStack.Entry e, float ax, float ay, float az, float bx, float by, float bz,
							 float cx, float cy, float cz, float dx, float dy, float dz, float u, float v, float w, float h, int col, int light,
							 float nx, float ny, float nz) {
		float u0 = u / 64f, v0 = v / 64f, u1 = (u + w) / 64f, v1 = (v + h) / 64f;
		vc.vertex(e, ax, ay, az).color(col).texture(u0, v0).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, nx, ny, nz);
		vc.vertex(e, bx, by, bz).color(col).texture(u1, v0).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, nx, ny, nz);
		vc.vertex(e, cx, cy, cz).color(col).texture(u1, v1).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, nx, ny, nz);
		vc.vertex(e, dx, dy, dz).color(col).texture(u0, v1).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, nx, ny, nz);
	}
}
