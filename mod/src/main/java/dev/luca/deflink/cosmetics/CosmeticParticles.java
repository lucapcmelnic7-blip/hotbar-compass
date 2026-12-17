package dev.luca.deflink.cosmetics;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.Perspective;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.Random;

/** Auras, trails and the little extra particles of wings and halos. */
final class CosmeticParticles {
	private CosmeticParticles() {}

	private static final Random R = new Random();
	private static int tick;

	static void tick(MinecraftClient mc) {
		if (mc.world == null || mc.player == null || mc.isPaused()) return;
		tick++;
		boolean minimal = mc.options.getParticles().getValue() == net.minecraft.particle.ParticlesMode.MINIMAL;
		if (minimal) return;
		for (PlayerEntity p : mc.world.getPlayers()) {
			if (p.isInvisible() || p.squaredDistanceTo(mc.player) > 48 * 48) continue;
			Profile pr = Cosmetics.of(p.getUuid());
			if (pr == null || !pr.any()) continue;
			trackVel(p);
			if (mc.player != null && p.squaredDistanceTo(mc.player) > 48 * 48) continue; // too far to see the sparkle
			// your own particles in first person would just block the view
			boolean me = p == mc.player && mc.options.getPerspective() == Perspective.FIRST_PERSON;
			if (!me) aura(mc, p, pr.get(Catalog.Slot.AURA));
			trail(mc, p, pr.get(Catalog.Slot.TRAIL), me);
			if (!me) extras(mc, p, pr);
			else BodyFx.tick(mc, p, pr.get(Catalog.Slot.BODY), tick);
		}
	}

	private static void add(MinecraftClient mc, ParticleEffect e, double x, double y, double z, double vx, double vy, double vz) {
		mc.particleManager.addParticle(e, x, y, z, vx, vy, vz);
	}

	private static void aura(MinecraftClient mc, PlayerEntity p, String a) {
		if (a.isEmpty()) return;
		double ang = R.nextDouble() * Math.PI * 2, r = 0.45 + R.nextDouble() * 0.25;
		double x = p.getX() + Math.cos(ang) * r, z = p.getZ() + Math.sin(ang) * r;
		double y = p.getY() + R.nextDouble() * p.getHeight();
		switch (a) {
			case "flames" -> { if (tick % 2 == 0) add(mc, ParticleTypes.SMALL_FLAME, x, y, z, 0, 0.02, 0); }
			case "souls" -> { if (tick % 2 == 0) add(mc, ParticleTypes.SOUL_FIRE_FLAME, x, y, z, 0, 0.02, 0); }
			case "hearts" -> { if (tick % 8 == 0) add(mc, ParticleTypes.HEART, x, p.getY() + p.getHeight() + 0.2, z, 0, 0.05, 0); }
			case "snow" -> { if (tick % 2 == 0) add(mc, ParticleTypes.SNOWFLAKE, x, p.getY() + p.getHeight() + 0.4, z, 0, -0.03, 0); }
			case "enchant" -> add(mc, ParticleTypes.ENCHANT, x, y + 0.5, z, (p.getX() - x) * 2, -0.4, (p.getZ() - z) * 2);
			case "notes" -> { if (tick % 6 == 0) add(mc, ParticleTypes.NOTE, x, p.getY() + p.getHeight() + 0.3, z, R.nextDouble(), 0, 0); }
			case "cherry" -> { if (tick % 3 == 0) add(mc, ParticleTypes.CHERRY_LEAVES, x, p.getY() + p.getHeight() + 0.5, z, 0, 0, 0); }
			default -> {}
		}
	}

	private static double rnd(double s) { return (R.nextDouble() - 0.5) * s; }

	private static void trail(MinecraftClient mc, PlayerEntity p, String t, boolean me) {
		if (t.isEmpty() || t.equals("rainbow") && !moving(p)) return;
		Vec3d v = vel(p);
		if (!moving(p)) return;
		if (me && !p.isGliding() && mc.options.getPerspective() == Perspective.FIRST_PERSON) return;
		// behind you, at your feet (or your back when flying)
		double x = p.getX() - v.x * 1.5 + rnd(0.35);
		double y = p.getY() + (p.isGliding() ? 0.4 : 0.12) + R.nextDouble() * 0.25;
		double z = p.getZ() - v.z * 1.5 + rnd(0.35);
		switch (t) {
			case "sparkle" -> {
				for (int i = 0; i < 2; i++) {
					int c = R.nextInt(3) == 0 ? 0xFFE7A0 : 0xFFFFFF;
					SoftFx.add(SoftFx.STAR, x + rnd(0.3), y + R.nextDouble() * 0.5, z + rnd(0.3)).vel(rnd(0.01), 0.01 + R.nextDouble() * 0.012, rnd(0.01))
							.size(0.13f + R.nextFloat() * 0.08f, 0.02f).life(0.8f + R.nextFloat() * 0.5f).col(c).tw(0.6f).spin(0.05f);
				}
				SoftFx.add(SoftFx.DOT, x, y + 0.2, z).size(0.12f, 0.05f).life(0.6f).col(0xFFF0C0).a(0.5f);
			}
			case "rainbow" -> {
				if (tick % 2 == 0) {
					float hue = (System.currentTimeMillis() % 2000) / 2000f;
					SoftFx.add(SoftFx.STAR, x, y + 0.5, z).vel(rnd(0.02), 0.01, rnd(0.02)).size(0.12f, 0.02f).life(0.7f).col(MathHelper.hsvToRgb(hue, 0.6f, 1f)).tw(0.5f);
				}
			}
			case "clouds" -> {
				SoftFx.add(SoftFx.SMOKE, x, y + 0.1, z).vel(rnd(0.01), 0.008, rnd(0.01)).size(0.25f, 0.55f).life(1.4f).col(0xFFFFFF).lit().a(0.85f).spin(0.01f);
				if (tick % 3 == 0) SoftFx.add(SoftFx.SMOKE, x, y, z).size(0.15f, 0.35f).life(1.0f).col(0xE8F0FF).lit().a(0.7f).spin(-0.01f);
			}
			case "totem" -> {
				for (int i = 0; i < 2; i++) {
					double a = R.nextDouble() * Math.PI * 2;
					SoftFx.add(i == 0 ? SoftFx.STAR : SoftFx.DOT, x, y, z).vel(Math.cos(a) * 0.03, 0.05 + R.nextDouble() * 0.04, Math.sin(a) * 0.03).grav(0.002f).drag(0.94f)
							.size(0.14f, 0.03f).life(1.0f).col(R.nextBoolean() ? 0xFFE34A : 0x7CF06A).fade(0x40C040).tw(0.4f);
				}
			}
			case "fire" -> {
				SoftFx.add(SoftFx.FLAME, x, y, z).vel(rnd(0.01), 0.03, rnd(0.01)).size(0.22f, 0.04f).life(0.6f).col(0xFFB040).fade(0xFF3010);
				if (tick % 2 == 0) SoftFx.add(SoftFx.STREAK, x, y, z).vel(rnd(0.04), 0.06 + R.nextDouble() * 0.05, rnd(0.04)).size(0.05f, 0.02f).life(0.7f).col(0xFFD070).grav(0.001f);
				if (tick % 3 == 0) SoftFx.add(SoftFx.SMOKE, x, y + 0.4, z).vel(0, 0.02, 0).size(0.15f, 0.45f).life(1.2f).col(0x2A2420).lit().a(0.45f).spin(0.02f);
			}
			case "blood" -> {
				for (int i = 0; i < 2; i++) {
					SoftFx.P d = SoftFx.add(SoftFx.DOT, x, y + 0.2, z).vel(rnd(0.08), 0.05 + R.nextDouble() * 0.05, rnd(0.08)).grav(0.012f).drag(0.99f)
							.size(0.07f, 0.05f).life(1.6f).col(0x8A0A0A).lit();
					d.splat = true;
					final SoftFx.P dd = d;
					d.onLand = () -> FxRender.add(FxRender.Kind.SPLAT, new Vec3d(dd.x, dd.y, dd.z), 2500, 0x7A0808, 0.12f + R.nextFloat() * 0.1f);
				}
			}
			case "metal" -> {
				for (int i = 0; i < 3; i++) {
					SoftFx.P s = SoftFx.add(SoftFx.STREAK, x, y + 0.1, z).vel(rnd(0.25), 0.08 + R.nextDouble() * 0.12, rnd(0.25)).grav(0.02f).drag(0.97f)
							.size(0.04f, 0.015f).life(0.6f + R.nextFloat() * 0.3f).col(0xFFF0C0).fade(0xFF7020);
					s.bounce = true;
				}
				if (tick % 2 == 0) SoftFx.add(SoftFx.DOT, x, y + 0.1, z).size(0.2f, 0.05f).life(0.2f).col(0xFFB060);
			}
			default -> {}
		}
	}

	// other players' velocity is mostly 0 on the client, so measure how far each one moved since last tick
	private static final java.util.Map<java.util.UUID, Vec3d> LAST_POS = new java.util.HashMap<>();
	private static final java.util.Map<java.util.UUID, Vec3d> VEL = new java.util.HashMap<>();

	private static void trackVel(PlayerEntity p) {
		Vec3d now = p.getEntityPos();
		Vec3d last = LAST_POS.put(p.getUuid(), now);
		Vec3d v = last == null || last.squaredDistanceTo(now) > 16 ? Vec3d.ZERO : now.subtract(last);
		if (p == MinecraftClient.getInstance().player) v = p.getVelocity().lengthSquared() > v.lengthSquared() ? p.getVelocity() : v;
		VEL.put(p.getUuid(), v);
		if (LAST_POS.size() > 200) { LAST_POS.clear(); VEL.clear(); }
	}

	static Vec3d vel(PlayerEntity p) { return VEL.getOrDefault(p.getUuid(), p.getVelocity()); }

	private static boolean moving(PlayerEntity p) {
		Vec3d v = vel(p);
		return v.horizontalLengthSquared() > 0.004 || p.isGliding() || Math.abs(v.y) > 0.3;
	}

	/** A point behind the shoulders, in the world. */
	private static Vec3d back(PlayerEntity p, double side, double up, double out) {
		double yaw = Math.toRadians(p.getBodyYaw());
		double bx = -Math.sin(yaw) * -out + Math.cos(yaw) * side;
		double bz = Math.cos(yaw) * -out + Math.sin(yaw) * side;
		return new Vec3d(p.getX() + bx, p.getY() + up, p.getZ() + bz);
	}

	private static void extras(MinecraftClient mc, PlayerEntity p, Profile pr) {
		// jetpack: soft flames and smoke under the nozzles when going up or flying
		if ("jetpack".equals(pr.get(Catalog.Slot.BACK)) && (p.getAbilities().flying || vel(p).y > 0.05 || p.isGliding())) {
			for (int s = -1; s <= 1; s += 2) {
				Vec3d n = back(p, s * 0.13, 0.62, 0.33);
				SoftFx.add(SoftFx.FLAME, n.x, n.y, n.z).vel(rnd(0.01), -0.09, rnd(0.01)).size(0.18f, 0.05f).life(0.35f).col(0xFFD070).fade(0xFF4010).spin(0.2f);
				if (R.nextInt(2) == 0) SoftFx.add(SoftFx.SMOKE, n.x, n.y - 0.3, n.z).vel(rnd(0.02), -0.03, rnd(0.02)).size(0.15f, 0.5f).life(1.0f).col(0x8A8A8A).lit().a(0.5f).spin(0.02f);
			}
		}
		String w = pr.get(Catalog.Slot.WINGS);
		if (!w.isEmpty() && tick % 3 == 0) {
			Vec3d b = back(p, rnd(1.6), 0.9 + R.nextDouble() * 0.9, 0.45 + R.nextDouble() * 0.2);
			switch (w) {
				case "angel" -> { if (R.nextInt(5) == 0) SoftFx.add(SoftFx.FEATHER, b.x, b.y, b.z).vel(rnd(0.01), -0.01, rnd(0.01)).grav(0.0006f).drag(0.96f).size(0.12f, 0.1f).life(3f).lit().spin(0.04f); }
				case "demon" -> SoftFx.add(SoftFx.STREAK, b.x, b.y, b.z).vel(rnd(0.01), 0.03, rnd(0.01)).size(0.04f, 0.01f).life(0.9f).col(0xFF5020).fade(0x601008);
				case "dragon" -> SoftFx.add(SoftFx.DOT, b.x, b.y, b.z).vel(rnd(0.01), 0.01, rnd(0.01)).size(0.08f, 0.0f).life(1.2f).col(0x60FFB0).tw(0.3f);
				case "butterfly" -> SoftFx.add(SoftFx.DOT, b.x, b.y, b.z).vel(rnd(0.01), -0.004, rnd(0.01)).size(0.07f, 0.0f).life(1.5f).col(0x60C8FF).tw(0.5f);
				case "phoenix" -> {
					SoftFx.add(SoftFx.FLAME, b.x, b.y, b.z).vel(rnd(0.01), 0.03, rnd(0.01)).size(0.2f, 0.03f).life(0.6f).col(0xFFC040).fade(0xFF3010);
					SoftFx.add(SoftFx.STREAK, b.x, b.y, b.z).vel(rnd(0.04), 0.06, rnd(0.04)).size(0.04f, 0.01f).life(0.8f).col(0xFFD070);
				}
				case "fairy" -> SoftFx.add(SoftFx.STAR, b.x, b.y, b.z).vel(rnd(0.01), -0.005, rnd(0.01)).size(0.1f, 0.0f).life(1.2f).col(R.nextBoolean() ? 0xFF9AE0 : 0x9AF0FF).tw(0.7f).spin(0.1f);
				case "mech" -> { if (R.nextInt(3) == 0) { SoftFx.P s = SoftFx.add(SoftFx.STREAK, b.x, b.y, b.z).vel(rnd(0.15), 0.05, rnd(0.15)).grav(0.015f).size(0.03f, 0.01f).life(0.5f).col(0x9AD8FF); s.bounce = true; } }
				case "crystal" -> SoftFx.add(SoftFx.STAR, b.x, b.y, b.z).vel(0, 0.004, 0).size(0.11f, 0.0f).life(1.0f).col(0xB0F4FF).tw(0.8f).spin(0.05f);
				case "shadow" -> SoftFx.add(SoftFx.DOT, b.x, b.y, b.z).vel(rnd(0.01), 0.012, rnd(0.01)).size(0.08f, 0.02f).life(1.0f).col(0xA060FF);
				case "ender" -> {
					Vec3d c = back(p, 0, 1.3, 0.4);
					SoftFx.add(SoftFx.DOT, b.x, b.y, b.z).vel((c.x - b.x) * 0.04, (c.y - b.y) * 0.04, (c.z - b.z) * 0.04).size(0.07f, 0.02f).life(1.0f).col(0xD060FF);
				}
				default -> {}
			}
		}
		if ("halo".equals(pr.get(Catalog.Slot.HALO)) && tick % 6 == 0) {
			double a = R.nextDouble() * Math.PI * 2;
			SoftFx.add(SoftFx.STAR, p.getX() + Math.cos(a) * 0.32, p.getY() + p.getHeight() + 0.2, p.getZ() + Math.sin(a) * 0.32).vel(0, -0.006, 0).size(0.09f, 0).life(0.9f).col(0xFFE890).tw(0.6f);
		}
		if ("crown".equals(pr.get(Catalog.Slot.HEAD)) && tick % 14 == 0) {
			double a = R.nextDouble() * Math.PI * 2;
			SoftFx.add(SoftFx.STAR, p.getX() + Math.cos(a) * 0.3, p.getY() + p.getHeight() - 0.05, p.getZ() + Math.sin(a) * 0.3).size(0.16f, 0).life(0.5f).col(0xFFFFFF).spin(0.1f);
		}
		BodyFx.tick(mc, p, pr.get(Catalog.Slot.BODY), tick);
	}
}
