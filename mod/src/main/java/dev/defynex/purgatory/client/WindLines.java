package dev.defynex.purgatory.client;

import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.random.Random;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The wind made visible: thin white lines that slide through the air with the wind, bending and now and then curling
 * into a loop. Each is drawn as a real line: a thin ribbon that fades in at its tail and out at its head.
 */
final class WindLines {
	private WindLines() {}

	private static final class Line {
		double x, y, z, t;
		final double dx, dz, wob, wobSpeed, rise, loopAt, speed;
		final int life;
		int age;
		final ArrayDeque<double[]> trail = new ArrayDeque<>();

		Line(double x, double y, double z, double dx, double dz, Random r) {
			this.x = x; this.y = y; this.z = z;
			this.dx = dx; this.dz = dz;
			wob = 0.6 + r.nextDouble() * 1.4;
			wobSpeed = 0.12 + r.nextDouble() * 0.12;
			rise = (r.nextDouble() - 0.5) * 0.04;
			loopAt = r.nextDouble() < 0.35 ? 12 + r.nextInt(20) : -1;
			speed = 0.55 + r.nextDouble() * 0.35;
			life = 45 + r.nextInt(40);
		}
	}

	private static final List<Line> lines = new ArrayList<>();
	/** How many points of path a line keeps behind its head (3 a tick). */
	private static final int TRAIL = 42;

	static void clear() { lines.clear(); }

	/** density: lines started per tick on average (more in a gust). */
	static void tick(ClientWorld w, ClientPlayerEntity p, double windX, double windZ, double density, Random r) {
		double len = Math.hypot(windX, windZ);
		double ux = len < 1e-3 ? 1 : windX / len, uz = len < 1e-3 ? 0 : windZ / len;
		if (r.nextDouble() < density && lines.size() < 40) {
			// start upwind of the player, off to one side, so the line crosses the view
			double side = (r.nextDouble() - 0.5) * 36, back = 14 + r.nextDouble() * 12;
			lines.add(new Line(p.getX() - ux * back - uz * side, p.getY() + 1 + r.nextDouble() * 9, p.getZ() - uz * back + ux * side, ux, uz, r));
		}
		for (Iterator<Line> it = lines.iterator(); it.hasNext(); ) {
			Line l = it.next();
			if (++l.age > l.life || l.x * 0 != 0) { it.remove(); continue; }
			// three motes per tick along the path keep the line continuous
			for (int k = 0; k < 3; k++) {
				l.t += 1 / 3.0;
				double sideways = Math.sin(l.t * l.wobSpeed * 6.28) * l.wob * 0.06;
				double vx = l.dx * l.speed / 3 - l.dz * sideways, vz = l.dz * l.speed / 3 + l.dx * sideways, vy = l.rise / 3;
				if (l.loopAt > 0 && l.t > l.loopAt && l.t < l.loopAt + 10) {
					// one full curl: forward motion turns into a circle in the vertical plane
					double a = (l.t - l.loopAt) / 10 * Math.PI * 2;
					vx = l.dx * Math.cos(a) * l.speed / 3;
					vz = l.dz * Math.cos(a) * l.speed / 3;
					vy = Math.sin(a) * l.speed / 3;
				}
				l.x += vx; l.y += vy; l.z += vz;
				l.trail.addLast(new double[]{l.x, l.y, l.z});
				if (l.trail.size() > TRAIL) l.trail.removeFirst();
			}
		}
	}

	/** Draws every line as a ribbon turned to face the camera. */
	static void render(WorldRenderContext ctx) {
		if (lines.isEmpty()) return;
		Vec3d cam = MinecraftClient.getInstance().gameRenderer.getCamera().getCameraPos();
		VertexConsumer vc = ctx.consumers().getBuffer(RenderLayers.debugQuads());
		Matrix4f mat = ctx.matrices().peek().getPositionMatrix();
		for (Line l : lines) {
			int n = l.trail.size();
			if (n < 3) continue;
			double[][] pts = l.trail.toArray(new double[0][]);
			// the whole line fades in as it starts and out as it dies
			double life = Math.min(1, Math.min(l.age / 8.0, (l.life - l.age) / 12.0));
			if (life <= 0) continue;
			for (int i = 0; i < n - 1; i++) {
				double[] a = pts[i], b = pts[i + 1];
				float a0 = alpha(i, n, life), a1 = alpha(i + 1, n, life);
				if (a0 <= 0.003f && a1 <= 0.003f) continue;
				double ax = a[0] - cam.x, ay = a[1] - cam.y, az = a[2] - cam.z, bx = b[0] - cam.x, by = b[1] - cam.y, bz = b[2] - cam.z;
				// sideways = segment x (camera -> segment), so the ribbon faces you
				double sx = bx - ax, sy = by - ay, sz = bz - az;
				double mx = (ax + bx) / 2, my = (ay + by) / 2, mz = (az + bz) / 2;
				double cx = sy * mz - sz * my, cy = sz * mx - sx * mz, cz = sx * my - sy * mx;
				double cl = Math.sqrt(cx * cx + cy * cy + cz * cz);
				if (cl < 1e-6) continue;
				double wdt = 0.022 + 0.004 * Math.sqrt(mx * mx + my * my + mz * mz) / 10; // a touch wider far off, so it never vanishes
				cx = cx / cl * wdt; cy = cy / cl * wdt; cz = cz / cl * wdt;
				vc.vertex(mat, (float) (ax - cx), (float) (ay - cy), (float) (az - cz)).color(1f, 1f, 1f, a0);
				vc.vertex(mat, (float) (ax + cx), (float) (ay + cy), (float) (az + cz)).color(1f, 1f, 1f, a0);
				vc.vertex(mat, (float) (bx + cx), (float) (by + cy), (float) (bz + cz)).color(1f, 1f, 1f, a1);
				vc.vertex(mat, (float) (bx - cx), (float) (by - cy), (float) (bz - cz)).color(1f, 1f, 1f, a1);
			}
		}
	}

	/** Soft at the tail, strongest just behind the head, soft again at the very tip. */
	private static float alpha(int i, int n, double life) {
		double t = i / (double) (n - 1);
		double shape = Math.pow(t, 1.4) * Math.min(1, (1 - t) * 6);
		return (float) (shape * life * 0.8);
	}
}
