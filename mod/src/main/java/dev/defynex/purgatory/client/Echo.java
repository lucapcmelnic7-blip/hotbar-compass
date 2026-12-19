package dev.defynex.purgatory.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The Hollow is pitch black. Every sound sends out a ring of light that runs along the walls,
 * floor and ceiling around it and fades, so you only see the cave by making noise.
 */
public final class Echo {
	private Echo() {}

	private static final int RAYS = 700;
	private static final Vec3d[] DIRS = new Vec3d[RAYS];
	static {
		double g = Math.PI * (3 - Math.sqrt(5));
		for (int i = 0; i < RAYS; i++) {
			double y = 1 - (i + 0.5) * 2.0 / RAYS, r = Math.sqrt(1 - y * y), a = g * i;
			DIRS[i] = new Vec3d(Math.cos(a) * r, y, Math.sin(a) * r);
		}
	}

	private static final class Ring {
		final List<double[]> hits = new ArrayList<>(); // x, y, z, distance
		double r = 0, max;
	}

	private static final List<Ring> rings = new ArrayList<>();
	private static long lastPing;

	/** A sound at (x, y, z): louder sounds reach further. */
	public static void ping(Vec3d at, float loudness) {
		MinecraftClient mc = MinecraftClient.getInstance();
		ClientWorld w = mc.world;
		if (w == null || mc.player == null) return;
		if (at.squaredDistanceTo(mc.player.getEntityPos()) > 30 * 30) return;
		long now = w.getTime();
		if (now - lastPing < 5 && rings.size() > 0) return;
		lastPing = now;
		if (rings.size() >= 6) rings.remove(0);
		Ring ring = new Ring();
		ring.max = Math.max(6, Math.min(18, 10 * loudness));
		BlockPos.Mutable m = new BlockPos.Mutable();
		for (Vec3d d : DIRS) {
			for (double t = 0.5; t <= ring.max; t += 0.5) {
				double x = at.x + d.x * t, y = at.y + d.y * t, z = at.z + d.z * t;
				m.set(x, y, z);
				if (!w.getBlockState(m).isAir() && w.getBlockState(m).isSolidBlock(w, m)) {
					ring.hits.add(new double[]{x - d.x * 0.45, y - d.y * 0.45, z - d.z * 0.45, t});
					break;
				}
			}
		}
		rings.add(ring);
	}

	public static void tick(ClientWorld w) {
		for (Iterator<Ring> it = rings.iterator(); it.hasNext(); ) {
			Ring ring = it.next();
			double from = ring.r;
			ring.r += 0.85;
			for (double[] h : ring.hits) {
				if (h[3] < from || h[3] >= ring.r) continue;
				w.addParticleClient(ParticleTypes.SCULK_CHARGE_POP, h[0], h[1], h[2], 0, 0, 0);
				if (h[3] < ring.max * 0.6) w.addParticleClient(ParticleTypes.GLOW, h[0], h[1], h[2], 0, 0, 0);
			}
			if (ring.r > ring.max) it.remove();
		}
	}

	public static void clear() { rings.clear(); }
}
