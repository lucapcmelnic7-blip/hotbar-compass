package dev.luca.deflink.cosmetics;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/** The rainbow trail: a soft ribbon that follows the path you walked and fades out behind you. */
final class Ribbons {
	private Ribbons() {}

	private record Pt(Vec3d pos, long t) {}

	private static final Map<UUID, ArrayDeque<Pt>> TRAILS = new HashMap<>();
	private static final long KEEP = 900;

	static void render(MatrixStack m, VertexConsumerProvider vcp, Vec3d cam, float dt) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null || mc.player == null) { TRAILS.clear(); return; }
		long now = System.currentTimeMillis();
		float td = mc.getRenderTickCounter().getTickProgress(false);
		for (PlayerEntity p : mc.world.getPlayers()) {
			Profile pr = Cosmetics.of(p.getUuid());
			if (pr == null || !"rainbow".equals(pr.get(Catalog.Slot.TRAIL)) || p.isInvisible() || p.squaredDistanceTo(mc.player) > 64 * 64) continue;
			Vec3d pos = p.getLerpedPos(td);
			ArrayDeque<Pt> q = TRAILS.computeIfAbsent(p.getUuid(), k -> new ArrayDeque<>());
			if (q.isEmpty() || q.peekLast().pos.squaredDistanceTo(pos) > 0.0025) q.addLast(new Pt(pos, now));
		}
		VertexConsumer vc = null;
		for (Iterator<Map.Entry<UUID, ArrayDeque<Pt>>> it = TRAILS.entrySet().iterator(); it.hasNext(); ) {
			ArrayDeque<Pt> q = it.next().getValue();
			while (!q.isEmpty() && now - q.peekFirst().t > KEEP) q.removeFirst();
			if (q.size() < 2) { if (q.isEmpty()) it.remove(); continue; }
			if (vc == null) vc = vcp.getBuffer(RenderLayers.eyes(SoftFx.TEX));
			Pt[] pts = q.toArray(new Pt[0]);
			MatrixStack.Entry e = m.peek();
			int light = LightmapTextureManager.MAX_LIGHT_COORDINATE;
			// the ribbon always turns its face to the camera (so it never shows edge-on)
			int n = pts.length;
			float[][] side = new float[n][3];
			for (int i = 0; i < n; i++) {
				Vec3d p0 = pts[Math.max(0, i - 1)].pos, p1 = pts[Math.min(n - 1, i + 1)].pos;
				double tx = p1.x - p0.x, ty = p1.y - p0.y, tz = p1.z - p0.z;
				double vx = pts[i].pos.x - cam.x, vy = pts[i].pos.y + 0.55 - cam.y, vz = pts[i].pos.z - cam.z;
				double sx = ty * vz - tz * vy, sy = tz * vx - tx * vz, sz = tx * vy - ty * vx;
				double l = Math.sqrt(sx * sx + sy * sy + sz * sz);
				if (l < 1e-6) { sx = 0; sy = 1; sz = 0; l = 1; }
				side[i][0] = (float) (sx / l); side[i][1] = (float) (sy / l); side[i][2] = (float) (sz / l);
			}
			for (int i = 0; i < n - 1; i++) {
				Pt a = pts[i], b = pts[i + 1];
				float fa = 1 - (now - a.t) / (float) KEEP, fb = 1 - (now - b.t) / (float) KEEP;
				float wa = 0.32f * fa, wb = 0.32f * fb;
				float ha = 0.55f + (float) Math.sin(a.t * 0.008) * 0.08f, hb = 0.55f + (float) Math.sin(b.t * 0.008) * 0.08f;
				int ca = shade(fa), cb = shade(fb);
				float ua = 0.5f + 0.25f * (i / (float) n), ub = 0.5f + 0.25f * ((i + 1) / (float) n);
				float ax = (float) (a.pos.x - cam.x), ay = (float) (a.pos.y - cam.y) + ha, az = (float) (a.pos.z - cam.z);
				float bx = (float) (b.pos.x - cam.x), by = (float) (b.pos.y - cam.y) + hb, bz = (float) (b.pos.z - cam.z);
				// never through the camera (your own trail in first person, or someone running into you)
				if (ax * ax + (ay - 0.1f) * (ay - 0.1f) + az * az < 1.6f || bx * bx + (by - 0.1f) * (by - 0.1f) + bz * bz < 1.6f) continue;
				float[] sa = side[i], sb = side[i + 1];
				float[][] qd = {{ax - sa[0] * wa, ay - sa[1] * wa, az - sa[2] * wa}, {bx - sb[0] * wb, by - sb[1] * wb, bz - sb[2] * wb},
						{bx + sb[0] * wb, by + sb[1] * wb, bz + sb[2] * wb}, {ax + sa[0] * wa, ay + sa[1] * wa, az + sa[2] * wa}};
				float[] us = {ua, ub, ub, ua}, vs = {1f, 1f, 0.75f, 0.75f};
				int[] cs = {ca, cb, cb, ca};
				for (int k = 0; k < 4; k++) SoftFx.vert(vc, e, qd[k][0], qd[k][1], qd[k][2], us[k], vs[k], cs[k], light);
				for (int k = 3; k >= 0; k--) SoftFx.vert(vc, e, qd[k][0], qd[k][1], qd[k][2], us[k], vs[k], cs[k], light);
			}
		}
	}

	private static int shade(float f) {
		int k = (int) (Math.max(0, Math.min(1, f)) * 235);
		return 0xFF000000 | (k << 16) | (k << 8) | k;
	}
}
