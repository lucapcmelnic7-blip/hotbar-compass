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
			// your own particles in first person would just block the view
			boolean me = p == mc.player && mc.options.getPerspective() == Perspective.FIRST_PERSON;
			if (!me) aura(mc, p, pr.get(Catalog.Slot.AURA));
			trail(mc, p, pr.get(Catalog.Slot.TRAIL), me);
			if (!me) extras(mc, p, pr);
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

	private static void trail(MinecraftClient mc, PlayerEntity p, String t, boolean me) {
		if (t.isEmpty()) return;
		Vec3d v = p.getVelocity();
		boolean moving = v.horizontalLengthSquared() > 0.01 || p.isGliding() || Math.abs(v.y) > 0.3;
		if (!moving) return;
		// behind you, at your feet (or your back when flying)
		double x = p.getX() - v.x * 1.5 + (R.nextDouble() - 0.5) * 0.3;
		double y = p.getY() + (p.isGliding() ? 0.4 : 0.1) + R.nextDouble() * 0.2;
		double z = p.getZ() - v.z * 1.5 + (R.nextDouble() - 0.5) * 0.3;
		if (me && !p.isGliding()) return; // at your own feet you'd hardly see it, and it gets in the way
		switch (t) {
			case "sparkle" -> add(mc, ParticleTypes.END_ROD, x, y, z, 0, 0.01, 0);
			case "clouds" -> add(mc, ParticleTypes.CLOUD, x, y, z, 0, 0.01, 0);
			case "totem" -> add(mc, ParticleTypes.TOTEM_OF_UNDYING, x, y + 0.2, z, (R.nextDouble() - 0.5) * 0.1, 0.1, (R.nextDouble() - 0.5) * 0.1);
			case "fire" -> add(mc, ParticleTypes.FLAME, x, y, z, 0, 0.01, 0);
			case "blood" -> {
				add(mc, new net.minecraft.particle.BlockStateParticleEffect(ParticleTypes.BLOCK, net.minecraft.block.Blocks.REDSTONE_BLOCK.getDefaultState()), x, y, z, 0, 0.05, 0);
				if (R.nextInt(3) == 0) add(mc, new DustParticleEffect(0x7A0A0A, 1.4f), x, y + 0.1, z, 0, 0, 0);
				if (R.nextInt(6) == 0) add(mc, ParticleTypes.DAMAGE_INDICATOR, x, y + 0.3, z, 0, 0.05, 0);
			}
			case "metal" -> {
				add(mc, ParticleTypes.ELECTRIC_SPARK, x, y + 0.1, z, (R.nextDouble() - 0.5) * 0.2, 0.08, (R.nextDouble() - 0.5) * 0.2);
				if (R.nextInt(2) == 0) add(mc, new net.minecraft.particle.BlockStateParticleEffect(ParticleTypes.BLOCK, net.minecraft.block.Blocks.IRON_BLOCK.getDefaultState()), x, y, z, 0, 0.05, 0);
				if (R.nextInt(4) == 0) add(mc, ParticleTypes.CRIT, x, y + 0.2, z, 0, 0.05, 0);
			}
			case "rainbow" -> {
				float hue = (System.currentTimeMillis() % 3000) / 3000f;
				int rgb = MathHelper.hsvToRgb(hue, 0.85f, 1f);
				add(mc, new DustParticleEffect(rgb, 1.2f), x, y, z, 0, 0, 0);
			}
			default -> {}
		}
	}

	private static void extras(MinecraftClient mc, PlayerEntity p, Profile pr) {
		// jetpack: flames under the nozzles when moving up or flying
		if ("jetpack".equals(pr.get(Catalog.Slot.BACK)) && (p.getAbilities().flying || p.getVelocity().y > 0.05 || p.isGliding())) {
			float yaw0 = (float) Math.toRadians(p.getBodyYaw());
			for (int s = -1; s <= 1; s += 2) {
				double nx = p.getX() + Math.sin(yaw0) * 0.32 + Math.cos(yaw0) * 0.14 * s;
				double nz = p.getZ() - Math.cos(yaw0) * 0.32 + Math.sin(yaw0) * 0.14 * s;
				add(mc, ParticleTypes.FLAME, nx, p.getY() + 0.75, nz, 0, -0.08, 0);
				if (R.nextInt(2) == 0) add(mc, ParticleTypes.SMOKE, nx, p.getY() + 0.6, nz, 0, -0.05, 0);
			}
		}
		String w = pr.get(Catalog.Slot.WINGS);
		if (w.isEmpty() || tick % 5 != 0) return;
		// from the wings, behind the shoulders
		float yaw = (float) Math.toRadians(p.getBodyYaw());
		double bx = p.getX() + Math.sin(yaw) * 0.45 + (R.nextDouble() - 0.5) * 0.9;
		double bz = p.getZ() - Math.cos(yaw) * 0.45 + (R.nextDouble() - 0.5) * 0.9;
		double by = p.getY() + 0.9 + R.nextDouble() * 0.8;
		switch (w) {
			case "angel" -> add(mc, ParticleTypes.WHITE_ASH, bx, by, bz, 0, -0.02, 0);
			case "demon" -> add(mc, ParticleTypes.SMALL_FLAME, bx, by, bz, 0, 0.01, 0);
			case "dragon" -> add(mc, ParticleTypes.REVERSE_PORTAL, bx, by, bz, 0, 0.02, 0);
			case "butterfly" -> add(mc, ParticleTypes.GLOW, bx, by, bz, 0, 0.01, 0);
			case "phoenix" -> { add(mc, ParticleTypes.FLAME, bx, by, bz, 0, 0.02, 0); if (R.nextInt(3) == 0) add(mc, ParticleTypes.LAVA, bx, by, bz, 0, 0, 0); }
			case "fairy" -> add(mc, ParticleTypes.END_ROD, bx, by, bz, 0, 0.01, 0);
			case "mech" -> add(mc, ParticleTypes.ELECTRIC_SPARK, bx, by, bz, 0, 0.02, 0);
			default -> {}
		}
	}
}
