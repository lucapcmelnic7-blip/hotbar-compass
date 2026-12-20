package dev.defynex.purgatory.client;

import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.util.math.random.Random;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The wind made visible: thin white lines that slide through the air with the wind, bending and now and then curling
 * into a loop, each drawn by a trail of tiny motes left behind its head.
 */
final class WindLines {
	private WindLines() {}

	private static final class Line {
		double x, y, z, t;
		final double dx, dz, wob, wobSpeed, rise, loopAt, speed;
		final int life;
		int age;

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
	private static final DustParticleEffect MOTE = new DustParticleEffect(0xF7FAFF, 0.55f);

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
				w.addParticleClient(MOTE, l.x, l.y, l.z, 0, 0, 0);
			}
		}
	}
}
