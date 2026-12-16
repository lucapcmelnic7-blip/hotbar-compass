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
			for (int i = 0; i < pts.length - 1; i++) {
				Pt a = pts[i], b = pts[i + 1];
				float fa = 1 - (now - a.t) / (float) KEEP, fb = 1 - (now - b.t) / (float) KEEP;
				float wa = 0.45f * fa, wb = 0.45f * fb;
				float ha = 0.55f + (float) Math.sin(a.t * 0.008) * 0.06f, hb = 0.55f + (float) Math.sin(b.t * 0.008) * 0.06f;
				int ca = shade(fa), cb = shade(fb);
				float ua = 0.5f + 0.25f * (i / (float) pts.length), ub = 0.5f + 0.25f * ((i + 1) / (float) pts.length);
				float ax = (float) (a.pos.x - cam.x), ay = (float) (a.pos.y - cam.y), az = (float) (a.pos.z - cam.z);
				float bx = (float) (b.pos.x - cam.x), by = (float) (b.pos.y - cam.y), bz = (float) (b.pos.z - cam.z);
				for (int side = 0; side < 2; side++) {
					float[] y0 = {ay + ha - wa, by + hb - wb}, y1 = {ay + ha + wa, by + hb + wb};
					if (side == 0) {
						SoftFx.vert(vc, e, ax, y0[0], az, ua, 1f, ca, light);
						SoftFx.vert(vc, e, bx, y0[1], bz, ub, 1f, cb, light);
						SoftFx.vert(vc, e, bx, y1[1], bz, ub, 0.75f, cb, light);
						SoftFx.vert(vc, e, ax, y1[0], az, ua, 0.75f, ca, light);
					} else {
						SoftFx.vert(vc, e, ax, y1[0], az, ua, 0.75f, ca, light);
						SoftFx.vert(vc, e, bx, y1[1], bz, ub, 0.75f, cb, light);
						SoftFx.vert(vc, e, bx, y0[1], bz, ub, 1f, cb, light);
						SoftFx.vert(vc, e, ax, y0[0], az, ua, 1f, ca, light);
					}
				}
			}
		}
	}

	private static int shade(float f) {
		int k = (int) (Math.max(0, Math.min(1, f)) * 235);
		return 0xFF000000 | (k << 16) | (k << 8) | k;
	}
}
