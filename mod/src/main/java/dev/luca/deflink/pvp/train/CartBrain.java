package dev.luca.deflink.pvp.train;

import net.minecraft.block.AbstractRailBlock;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.vehicle.TntMinecartEntity;
import net.minecraft.item.CrossbowItem;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

/** Cart fighting: rails and TNT carts next to you, set off with a burning arrow. */
class CartBrain extends Melee {
	private Script script;
	private int rest = 30, away;

	CartBrain(Bot b) { super(b); }

	private ServerWorld w() { return b.getEntityWorld(); }
	private float tol() { return sk.at(9, 8, 7, 8, 10); }
	private boolean brave() { return b.getOffHandStack().isOf(Items.TOTEM_OF_UNDYING); }
	private boolean may(Tech t) { return b.only == t || b.only == null && sk.v >= t.from - 0.4f; }
	private int loaded() { int k = b.slot(Items.CROSSBOW); return k >= 0 && CrossbowItem.isCharged(b.getInventory().getStack(k)) ? k : -1; }

	@Override float weight(Plan p) { return p == Plan.RESET || p == Plan.TRADE ? 0 : super.weight(p); }

	@Override boolean special(double dist, double flat) {
		if (rest > 0) rest--;
		if (away > 0) away--;
		if (script != null) {
			if (script.run()) return true;
			script = null;
			if (b.isUsingItem()) b.clearActiveItem();
			rest = Math.round(sk.at(50, 34, 20, 11, 5) * (b.play == Play.TURTLE ? 1.6f : 1)) + r.nextInt(14);
		}
		if (b.eating()) { b.eat(0); return true; }
		// yours: a cart next to me has to go, or I do
		if (b.only == null) for (TntMinecartEntity c : w().getEntitiesByClass(TntMinecartEntity.class, b.getBoundingBox().expand(3.2), Entity::isAlive)) {
			if (c.age < sk.react || sk.v < 0.7f) continue;
			if (b.face(c.getBoundingBox().getCenter(), 14) && b.reaches(c, 3)) { b.hold(b.sword()); b.hit(c); }
			b.fwd = -1;
			strafe(1, 20);
			return true;
		}
		float low = switch (b.play) { case RUSHER -> 4; case TURTLE -> 14; default -> 9; };
		if (b.only == null && b.health() < low && away == 0) {
			if (dist > 6 || sk.v < 1) { if (b.eat(low)) return true; }
			else if (b.pearlReady() && roll(sk.tech)) {
				Vec3d way = b.getEntityPos().subtract(foePos()), to = b.getEntityPos().add(new Vec3d(way.x, 0, way.z).normalize().rotateY((r.nextFloat() - 0.5f) * 1.6f).multiply(18));
				away = 100;
				script = new Script(null).then(24, () -> b.pearlTo(to)).pause(12).then(3, () -> { b.eat(30); return true; });
				return true;
			} else away = 40;
		}
		if (b.only == null && dist > 15 && b.pearlReady() && sk.v >= 0.7f && b.seenFor > 8 && r.nextInt(12) == 0) { Vec3d to = b.guess(6); script = new Script(null).then(30, () -> b.pearlTo(to)); return true; }
		// a crossbow is loaded while there's time
		if ((may(Tech.XBOW_CART)) && loaded() < 0 && dist > (b.only != null ? 5 : 9) && b.slot(Items.ARROW) >= 0 && r.nextInt(15) == 0) {
			script = new Script(null).then(4, () -> { b.hold(Items.CROSSBOW); b.setCurrentHand(Hand.MAIN_HAND); return true; }).then(34, () -> { b.aimAtFoe(); keep(b.flat(), 9, 2); strafe(1, 20); return !b.isUsingItem() || b.getItemUseTime() > 27; }).then(2, () -> { b.stopUsingItem(); return true; });
			return true;
		}
		if (rest == 0 && dist < 7 && b.seenFor > sk.react && b.slot(Items.TNT_MINECART) >= 0 && b.slot(Items.RAIL) >= 0) {
			Tech t = b.only;
			if (t == null) {
				float x = r.nextFloat();
				t = loaded() >= 0 && may(Tech.XBOW_CART) && x < 0.5f ? Tech.XBOW_CART : may(Tech.INSTA_CART) && x < 0.25f + sk.v * 0.13f ? Tech.INSTA_CART : may(Tech.CART_STACK) && x > 0.8f ? Tech.CART_STACK : Tech.CART;
			}
			if (t == Tech.XBOW_CART && loaded() < 0) { b.aimAtFoe(); keep(flat, 8, 1.5); return true; }
			begin(t);
			return true;
		}
		if (b.only != null || dist > 4 && b.play != Play.RUSHER) { b.aimAtFoe(); keep(flat, 5.5, 1.5); strafe(1, 22); return true; }
		return false;
	}

	// ------------------------------------------------------------------ carts

	/** The best place for a rail: next to you, not next to me. */
	private BlockPos spot(double reach) {
		BlockPos f = BlockPos.ofFloored(b.guess(4)), best = null;
		double s0 = -99;
		for (int y = -2; y <= 1; y++) for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
			BlockPos p = f.add(x, y, z);
			boolean rail = w().getBlockState(p).getBlock() instanceof AbstractRailBlock;
			if (!rail && (!w().getBlockState(p).isReplaceable() || !w().getBlockState(p.down()).isSideSolidFullSquare(w(), p.down(), net.minecraft.util.math.Direction.UP))) continue;
			Vec3d c = Vec3d.ofBottomCenter(p);
			if (b.getEyePos().distanceTo(c) > reach || b.click(p.down(), 4.6) == null && !rail) continue;
			double you = Math.sqrt(b.foe.squaredDistanceTo(c)), me = Math.sqrt(b.squaredDistanceTo(c)), s = -you * 1.6 + Math.min(me, 4) * (brave() ? 0.7 : 1.3);
			if (me < (brave() ? 1.6 : 2.6) || you > 4.5) continue;
			// good ones feel what it will do to both
			if (sk.v >= 1.5f) { Vec3d mid = c.add(0, 0.4, 0); s = Boom.hurts(b.foe, mid, 7) - Boom.hurts(b, mid, 7) * (b.play == Play.RUSHER ? 0.45 : b.play == Play.TURTLE ? 1.1 : 0.8) * sk.at(0, 0, 0.5f, 0.9f, 1.1f) + r.nextGaussian() * sk.at(9, 6, 3.5f, 1.6f, 0.4f); if (s < 1) continue; }
			if (s > s0) { s0 = s; best = p; }
		}
		return best;
	}

	private boolean rail(BlockPos p) {
		if (w().getBlockState(p).getBlock() instanceof AbstractRailBlock) return true;
		b.hold(Items.RAIL);
		if (!b.clickBlock(p.down(), tol())) return false;
		return w().getBlockState(p).getBlock() instanceof AbstractRailBlock;
	}
	private boolean cart(BlockPos p) { b.hold(Items.TNT_MINECART); return b.clickBlock(p, tol()); }
	private boolean there(BlockPos p) { return !w().getEntitiesByClass(TntMinecartEntity.class, new Box(p).expand(0.4), Entity::isAlive).isEmpty(); }
	private static Vec3d body(BlockPos p) { return Vec3d.ofBottomCenter(p).add(0, 0.4, 0); }

	private void dance(double want) { keep(b.flat(), want, 0.5); strafe(0.8f, 22); }

	private void begin(Tech t) {
		BlockPos[] at = {null};
		int gap = Math.max(0, sk.hands - 1);
		Script s = new Script(t);
		if (t == Tech.INSTA_CART) {
			// draw first, then all at once: the arrow is on its way while rail and cart appear in front of it
			s.then(4, () -> { b.hold(Items.BOW); b.setCurrentHand(Hand.MAIN_HAND); return b.isUsingItem(); })
				.then(60, () -> {
					dance(3.4);
					b.fwd = b.flat() > 3.6 ? 1 : 0;
					if (!b.isUsingItem()) return false;
					at[0] = spot(4.4);
					if (at[0] == null) { b.aimAtFoe(); return false; }
					boolean on = b.face(body(at[0]), sk.at(6, 6, 5, 4, 4));
					return b.getItemUseTime() >= 20 && on;
				})
				.then(1, () -> {
					b.setPitch(b.getPitch());
					b.stopUsingItem();
					if (w().getBlockState(at[0]).getBlock() instanceof AbstractRailBlock || quick(Items.RAIL, at[0].down())) if (quick(Items.TNT_MINECART, at[0])) { b.did(Tech.INSTA_CART); return true; }
					return false;
				})
				.upTo(6, () -> { b.fwd = -1; return !there(at[0]); });
			script = s;
			return;
		}
		boolean x = t == Tech.XBOW_CART;
		s.then(40, () -> { b.aimAtFoe(); dance(3.6); at[0] = spot(4.4); return at[0] != null; })
			.then(14, () -> { if (at[0] == null) return false; b.hold(Items.RAIL); return rail(at[0]); }).pause(gap)
			.then(12, () -> cart(at[0])).pause(gap);
		if (t == Tech.CART_STACK) s.then(12, () -> { if (!cart(at[0])) return false; b.did(Tech.CART_STACK); return true; }).pause(gap);
		if (x) {
			BlockPos[] fire = {null};
			s.then(12, () -> {
				// flames on the way from me to the cart
				Vec3d d = b.getEntityPos().subtract(Vec3d.ofBottomCenter(at[0]));
				fire[0] = BlockPos.ofFloored(Vec3d.ofBottomCenter(at[0]).add(new Vec3d(d.x, 0, d.z).normalize().multiply(1.05)));
				if (w().getBlockState(fire[0]).isOf(Blocks.FIRE)) return true;
				b.hold(Items.FLINT_AND_STEEL);
				return b.clickBlock(fire[0].down(), tol()) && w().getBlockState(fire[0]).isOf(Blocks.FIRE);
			}).pause(gap)
				.then(14, () -> { b.hold(loaded()); b.fwd = -0.6f; if (!there(at[0])) return true; if (!b.face(body(at[0]), 3)) return false; b.use(Hand.MAIN_HAND); b.did(Tech.XBOW_CART); return true; })
				.pause(4);
		} else {
			s.then(4, () -> { b.hold(Items.BOW); b.setCurrentHand(Hand.MAIN_HAND); return b.isUsingItem(); })
				.then(40, () -> {
					b.fwd = Math.sqrt(b.squaredDistanceTo(body(at[0]))) < 5 ? -1 : 0;
					strafe(0.5f, 20);
					if (!there(at[0]) || !b.isUsingItem()) return b.getItemUseTime() > 12; // gone: shoot at you instead
					boolean on = b.face(body(at[0]), sk.at(5, 4, 3.5f, 3, 3));
					// a short pull is enough for a cart
					return on && b.getItemUseTime() >= sk.at(22, 18, 13, 9, 7);
				})
				.then(2, () -> { b.stopUsingItem(); if (there(at[0])) b.did(Tech.CART); return true; })
				.pause(3);
		}
		script = s;
	}

	/** One of the fast clicks of an instant cart. */
	private boolean quick(net.minecraft.item.Item i, BlockPos p) {
		b.hold(i);
		Vec3d q = b.click(p, 4.7);
		if (q == null) return false;
		b.interactionManager.interactBlock(b, w(), b.getMainHandStack(), Hand.MAIN_HAND, new net.minecraft.util.hit.BlockHitResult(q, net.minecraft.util.math.Direction.UP, p, false));
		b.swingHand(Hand.MAIN_HAND, true);
		return true;
	}
}
