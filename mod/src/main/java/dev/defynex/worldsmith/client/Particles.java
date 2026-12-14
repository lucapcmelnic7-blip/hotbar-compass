package dev.defynex.worldsmith.client;

import dev.defynex.worldsmith.DimSettings;
import net.minecraft.client.MinecraftClient;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleType;
import net.minecraft.particle.SimpleParticleType;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.*;

/** Spawns each dimension particle layer around the camera with its movement pattern. */
public final class Particles {
	private Particles() {}

	private static final Map<String, ParticleEffect> cache = new HashMap<>();

	/** Every particle that needs no extra data, sorted by name: the choices in the picker. */
	public static List<String> available() {
		List<String> out = new ArrayList<>();
		for (ParticleType<?> t : Registries.PARTICLE_TYPE) {
			if (t instanceof SimpleParticleType) out.add(Registries.PARTICLE_TYPE.getId(t).toString());
		}
		Collections.sort(out);
		return out;
	}

	static ParticleEffect effect(String id) {
		return cache.computeIfAbsent(id, k -> {
			Identifier i = Identifier.tryParse(k);
			if (i == null) return null;
			ParticleType<?> t = Registries.PARTICLE_TYPE.get(i);
			return t instanceof SimpleParticleType s ? s : null;
		});
	}

	public static void tick(MinecraftClient mc) {
		DimSettings d = ClientEnv.get();
		if (d == null || mc.world == null || mc.isPaused() || d.particleLayers.isEmpty() || !ClientEnv.inside()) return;
		Vec3d cam = mc.gameRenderer.getCamera().getCameraPos();
		var r = mc.world.random;
		long time = mc.world.getTime();
		for (DimSettings.ParticleLayer l : d.particleLayers) {
			ParticleEffect e = effect(l.type);
			if (e == null || l.density <= 0) continue;
			float want = l.density * l.density * 24f;
			int n = (int) want + (r.nextFloat() < want - (int) want ? 1 : 0);
			double rad = l.radius, sp = l.speed;
			for (int i = 0; i < n; i++) {
				double x = cam.x + (r.nextDouble() * 2 - 1) * rad, z = cam.z + (r.nextDouble() * 2 - 1) * rad;
				double y = cam.y + (r.nextDouble() * 2 - 1) * rad * 0.6;
				double vx = 0, vy = 0, vz = 0;
				switch (l.pattern) {
					case FALL -> { y = cam.y + r.nextDouble() * rad * 0.7; vy = -0.04 * sp; vx = (r.nextDouble() - 0.5) * 0.02 * sp; vz = (r.nextDouble() - 0.5) * 0.02 * sp; }
					case RAIN -> { y = cam.y + rad * 0.5 + r.nextDouble() * 4; vy = -0.6 * sp; }
					case RISE -> { y = cam.y - rad * 0.4 + r.nextDouble() * rad * 0.4; vy = 0.05 * sp; vx = (r.nextDouble() - 0.5) * 0.02; vz = (r.nextDouble() - 0.5) * 0.02; }
					case DRIFT -> { double a = time * 0.002; vx = Math.cos(a) * 0.06 * sp; vz = Math.sin(a) * 0.06 * sp; vy = (r.nextDouble() - 0.5) * 0.01; }
					case SWIRL -> {
						double ang = Math.atan2(z - cam.z, x - cam.x) + Math.PI / 2;
						vx = Math.cos(ang) * 0.08 * sp; vz = Math.sin(ang) * 0.08 * sp; vy = 0.01 * sp;
					}
					case STILL -> {}
					case SPARKLE -> { vx = (r.nextDouble() - 0.5) * 0.1 * sp; vy = (r.nextDouble() - 0.5) * 0.1 * sp; vz = (r.nextDouble() - 0.5) * 0.1 * sp; }
				}
				try {
					mc.particleManager.addParticle(e, x, MathHelper.clamp(y, mc.world.getBottomY(), mc.world.getTopYInclusive()), z, vx, vy, vz);
				} catch (Throwable ignored) {
					// some particles refuse to spawn without extra context; skip them quietly
				}
			}
		}
	}
}
