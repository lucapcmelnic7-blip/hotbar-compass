package dev.luca.deflink.pvp.train;

import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.DamageUtil;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

/** What an explosion would do, by the game's own rules. Players know this by feel. */
final class Boom {
	private Boom() {}

	static final float CRYSTAL = 6, ANCHOR = 5, CART = 6;

	/** Health it would take from somebody, after armour and enchantments. */
	static float hurts(LivingEntity e, Vec3d at, float power) {
		double d = Math.sqrt(e.squaredDistanceTo(at)) / (power * 2);
		if (d > 1) return 0;
		float seen = seen(e, at);
		if (seen <= 0) return 0;
		double x = (1 - d) * seen;
		return left(e, (float) ((x * x + x) / 2 * 7 * power * 2 + 1));
	}

	/** How much of somebody the blast reaches. Like the game's own, but the exploding block itself isn't in the way. */
	private static float seen(LivingEntity e, Vec3d at) {
		Box b = e.getBoundingBox();
		BlockPos c = BlockPos.ofFloored(at);
		int n = 0, hit = 0;
		for (int i = 0; i <= 2; i++) for (int j = 0; j <= 4; j++) for (int k = 0; k <= 2; k++) {
			Vec3d p = new Vec3d(b.minX + (0.08 + 0.42 * i) * b.getLengthX(), b.minY + j * 0.2499 * b.getLengthY(), b.minZ + (0.08 + 0.42 * k) * b.getLengthZ());
			BlockHitResult h = e.getEntityWorld().raycast(new RaycastContext(p, at, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, e));
			n++;
			if (h.getType() == HitResult.Type.MISS || h.getBlockPos().equals(c)) hit++;
		}
		return hit / (float) n;
	}

	static float left(LivingEntity e, float raw) {
		ServerWorld w = (ServerWorld) e.getEntityWorld();
		DamageSource s = w.getDamageSources().explosion(null, null);
		float a = DamageUtil.getDamageLeft(e, raw, s, e.getArmor(), (float) e.getAttributeValue(EntityAttributes.ARMOR_TOUGHNESS));
		float p = EnchantmentHelper.getProtectionAmount(w, e, s);
		return p > 0 ? DamageUtil.getInflictedDamage(a, p) : a;
	}
}
