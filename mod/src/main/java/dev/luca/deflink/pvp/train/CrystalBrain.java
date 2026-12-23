package dev.luca.deflink.pvp.train;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.RespawnAnchorBlock;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.entity.Entity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

/**
 * Crystal fighting. It weighs every place by what it would cost you and what it would cost itself, like a good player
 * does by feel. Worse levels weigh badly, take longer between two clicks and know fewer tricks.
 */
class CrystalBrain extends Melee {
	private Script script;
	private int hands, away, noLine, popped;
	private boolean hadTotem = true;

	CrystalBrain(Bot b) { super(b); }

	private ServerWorld w() { return b.getEntityWorld(); }
	private boolean obsidian(BlockPos p) { BlockState s = w().getBlockState(p); return s.isOf(Blocks.OBSIDIAN) || s.isOf(Blocks.BEDROCK); }
	private boolean brave() { return b.getOffHandStack().isOf(Items.TOTEM_OF_UNDYING); }
	private void busy(float f) { hands = Math.round(sk.hands * f) + r.nextInt(2 + sk.hands / 3); }

	/** Good for it, bad for you. */
	private float worth(Vec3d at, float power) {
		float you = Boom.hurts(b.foe, at, power);
		if (you < 1) return -99;
		float me = Boom.hurts(b, at, power);
		if (!brave() && me >= b.health() - 1) return -99;
		float care = switch (b.play) { case RUSHER -> 0.35f; case TURTLE -> 1.1f; case COUNTER, SPACER -> 0.75f; default -> 0.6f; };
		if (you >= b.foeHealth()) you += 8;
		if (brave() && me >= b.health()) me += 5;
		return you - me * care * sk.at(0.3f, 0.6f, 0.9f, 1, 1) + (float) r.nextGaussian() * sk.at(6, 3.5f, 1.6f, 0.6f, 0.2f);
	}

	@Override boolean special(double dist, double flat) {
		if (hands > 0) hands--;
		if (away > 0) away--;
		if (hadTotem && !brave()) popped = 30;
		hadTotem = brave();
		if (popped > 0) popped--;
		// a totem in the main hand too while the other one is gone
		if (!brave() && popped > 0 && sk.v >= 3 && b.slot(Items.TOTEM_OF_UNDYING) >= 0 && b.health() < 8) { b.hold(Items.TOTEM_OF_UNDYING); b.aimAtFoe(); keep(flat, 8, 1); strafe(1, 10); return true; }
		if (script != null) {
			boolean mine = script.tech == Tech.HIT_CRYSTAL && b.getMainHandStack().isIn(net.minecraft.registry.tag.ItemTags.SWORDS);
			if (!mine) orbit(flat);
			if (script.run()) return true;
			script = null;
			busy(1);
		}
		if (b.eating()) { b.eat(0); return true; }
		if (flee(dist, flat)) return true;
		if (b.only == null && dist > 14 && b.pearlReady() && sk.v >= 0.7f && b.seenFor > 8 && away == 0 && r.nextInt(12) == 0) { Vec3d to = b.guess(6); script = new Script(null).then(30, () -> b.pearlTo(to)); return true; }
		if (b.only == Tech.BLOCK_OFF || b.only == null && b.play != Play.RUSHER && hands == 0) if (blockOff(flat)) return true;
		if (dist < 9 && b.seenFor > Math.min(8, sk.react)) {
			if (hands > 0) { if (flat < 7) { b.aimAtFoe(); orbit(flat); return true; } }
			else if (tricks(flat)) { orbit(flat); return true; }
		}
		if (b.only != null && b.only != Tech.HIT_CRYSTAL) { b.aimAtFoe(); orbit(flat); return true; }
		// nothing to blow up: the sword, and what follows from it
		if (flat > 3.4 && b.only == null) { b.aimAtFoe(); orbit(flat); return true; }
		return false;
	}

	/** Around you at the distance crystals like. */
	private void orbit(double flat) {
		double want = switch (b.play) { case RUSHER -> 2.8; case TURTLE -> 4.6; case SPACER -> 4.2; default -> 3.6; };
		keep(flat, want, 0.6);
		if (flat < 7) strafe(1, 20);
		b.sprint = b.fwd > 0;
		if (b.isOnGround() && (flat > 6 && b.fwd > 0 && sk.v >= 1.5f || r.nextInt(50) == 0)) b.jump = true;
	}

	// ------------------------------------------------------------------ leaving

	private boolean flee(double dist, double flat) {
		float low = switch (b.play) { case RUSHER -> 3; case TURTLE -> 13; case COUNTER, SPACER -> 9; default -> 7; };
		boolean must = b.only == Tech.PEARL_OUT ? b.now % 160 == 0 : b.only == null && b.health() < low && sk.v >= 0.6f;
		if (b.only == null && b.health() < low + 4 && dist > 7) { if (b.eat(low + 4)) return true; }
		if (!must || away > 0) return false;
		if (b.pearlReady() && (b.only != null || roll(sk.tech)) && dist < 9) {
			Vec3d off = b.getEntityPos().subtract(foePos());
			double[] c = Training.middle();
			Vec3d in = new Vec3d(c[0] - b.getX(), 0, c[1] - b.getZ());
			Vec3d way = new Vec3d(off.x, 0, off.z).normalize().multiply(1.2).add(in.multiply(1 / Math.max(10, c[2]))).rotateY((r.nextFloat() - 0.5f) * 1.6f).normalize().multiply(20 + r.nextInt(8));
			Vec3d to = b.getEntityPos().add(way);
			away = 100;
			script = new Script(Tech.PEARL_OUT).then(24, () -> { boolean ok = b.pearlTo(to); if (ok) b.did(Tech.PEARL_OUT); return ok; }).pause(8).upTo(45, () -> { b.aimAtFoe(); return b.dist() > 10; }).then(3, () -> { b.eat(30); return true; });
			return true;
		}
		away = 60;
		return dist > 5 && b.eat(low + 4);
	}

	// ------------------------------------------------------------------ blowing things up

	private boolean may(Tech t) { return b.only == t || b.only == null && sk.v >= t.from - 0.4f; }

	private boolean tricks(double flat) {
		boolean anchors = b.only == Tech.ANCHOR || b.only == Tech.SAFE_ANCHOR || b.only == Tech.DOUBLE_ANCHOR;
		// a crystal that stands well
		EndCrystalEntity best = null;
		float s0 = 0.5f;
		if (!anchors) for (EndCrystalEntity c : w().getEntitiesByClass(EndCrystalEntity.class, b.getBoundingBox().expand(5), Entity::isAlive)) {
			if (c.getBoundingBox().squaredMagnitude(b.getEyePos()) > 9 || !b.canSee(c)) continue;
			float s = worth(c.getEntityPos(), Boom.CRYSTAL);
			if (s > s0) { s0 = s; best = c; }
		}
		boolean immune = b.foe.timeUntilRegen > 11;
		boolean dtap = may(Tech.D_TAP) && sk.v >= 1.6f;
		if (best != null) {
			// no use while you can't be hurt yet: the good ones wait for that tick
			if (immune && dtap && b.foe.timeUntilRegen < 19) { b.aim(best.getBoundingBox().getCenter(), 0.3f); if (b.foe.timeUntilRegen == 12) b.did(Tech.D_TAP); return true; }
			if (b.face(best.getBoundingBox().getCenter(), sk.at(14, 12, 10, 12, 16))) { hand(); b.hit(best); busy(0.6f); }
			return true;
		}
		if (anchors || may(Tech.ANCHOR) && r.nextInt(100) < (b.play == Play.TRICKSTER ? 34 : 20) && b.slot(Items.RESPAWN_ANCHOR) >= 0) { if (anchor()) return true; if (anchors) return false; }
		// a place for a crystal
		BlockPos base = null, floor = null;
		float bs = 1, fs = 2;
		for (BlockPos p : near()) {
			boolean o = obsidian(p);
			if (!o && !b.free(p)) continue;
			// p is either obsidian already, or air where some could go
			BlockPos top = p.up();
			if (!w().isAir(top) || !w().getOtherEntities(null, new Box(top).stretch(0, 1, 0), e -> !(e instanceof net.minecraft.entity.ItemEntity)).isEmpty()) continue;
			Vec3d at = Vec3d.ofBottomCenter(top);
			if (b.getEyePos().distanceTo(at) > 4.6) continue;
			float s = worth(at, Boom.CRYSTAL);
			if (o) { if (s > bs && b.click(p, 4.5) != null) { bs = s; base = p; } }
			else if (s > fs && b.canPlace(p)) { fs = s; floor = p; }
		}
		boolean hitFirst = b.only == Tech.HIT_CRYSTAL || b.only == null && may(Tech.HIT_CRYSTAL) && r.nextInt(3) == 0;
		if (hitFirst && b.foe.isOnGround() && flat < 4.4) { hitCrystal(); return true; }
		if (b.only == Tech.HIT_CRYSTAL) return false;
		if (base != null && (floor == null || bs > fs * 0.55f)) { BlockPos p = base; return step(Items.END_CRYSTAL, () -> b.clickBlock(p, tol())); }
		if (floor != null) { BlockPos p = floor; return step(Items.OBSIDIAN, () -> b.place(p, tol())); }
		return false;
	}

	private float tol() { return sk.at(8, 7, 6, 7, 9); }
	private void hand() { if (!b.getMainHandStack().isOf(Items.END_CRYSTAL)) b.hold(b.sword()); }

	/** One click with one thing; stays on it until it's done. */
	private boolean step(Item i, java.util.function.BooleanSupplier f) {
		if (!b.hold(i)) return false;
		if (f.getAsBoolean()) { busy(0.6f); return true; }
		script = new Script(null).then(10, () -> { b.hold(i); return f.getAsBoolean(); });
		return true;
	}

	/** Blocks around you that are worth a thought, the closest to you first. */
	private List<BlockPos> near() {
		BlockPos f = BlockPos.ofFloored(b.guess(2));
		List<BlockPos> l = new ArrayList<>();
		int n = (int) sk.at(1, 2, 3, 3, 3);
		for (int y = -2; y <= 1; y++) for (int x = -n; x <= n; x++) for (int z = -n; z <= n; z++) {
			BlockPos p = f.add(x, y, z);
			if (!w().getBlockState(p).isAir() && !obsidian(p) && !w().getBlockState(p).isReplaceable()) continue;
			if (b.getEyePos().squaredDistanceTo(Vec3d.ofCenter(p)) > 25) continue;
			l.add(p);
		}
		Vec3d c = b.foe.getEntityPos();
		l.sort(java.util.Comparator.comparingDouble(p -> c.squaredDistanceTo(Vec3d.ofBottomCenter(p.up()))));
		return l.size() > 26 ? l.subList(0, 26) : l;
	}

	/** Sword, obsidian where you land, crystal, boom. */
	private void hitCrystal() {
		BlockPos[] at = {null};
		script = new Script(Tech.HIT_CRYSTAL)
			.then(26, () -> { b.hold(b.sword()); boolean full = b.charge() > 0.9f; b.fwd = full || b.flat() > 3.4 ? 1 : 0; b.sprint = true; b.aimAtFoe(); if (full && b.aimed(b.foe, 3) && b.reaches(b.foe, 3)) { b.hit(b.foe); return true; } return false; })
			.pause(sk.hands / 2)
			.then(14, () -> {
				b.hold(Items.OBSIDIAN);
				if (at[0] == null || !b.canPlace(at[0])) {
					at[0] = null;
					float s = 1;
					for (BlockPos p : near()) {
						if (obsidian(p) && w().isAir(p.up())) { at[0] = p; return true; }
						if (!b.canPlace(p) || !w().isAir(p.up())) continue;
						float q = worth(Vec3d.ofBottomCenter(p.up()), Boom.CRYSTAL);
						if (q > s) { s = q; at[0] = p; }
					}
				}
				return at[0] != null && b.place(at[0], tol());
			})
			.pause(sk.hands / 2)
			.then(10, () -> { b.hold(Items.END_CRYSTAL); return at[0] != null && b.clickBlock(at[0], tol()); })
			.pause(sk.hands / 2)
			.then(8, () -> {
				for (EndCrystalEntity c : w().getEntitiesByClass(EndCrystalEntity.class, new Box(at[0].up()).expand(0.5), Entity::isAlive)) if (b.face(c.getBoundingBox().getCenter(), 16)) { b.hit(c); b.did(Tech.HIT_CRYSTAL); return true; }
				return false;
			});
	}

	private boolean anchor() {
		BlockPos best = null;
		float s0 = 3;
		for (BlockPos p : near()) {
			if (!b.canPlace(p)) continue;
			float s = worth(Vec3d.ofCenter(p), Boom.ANCHOR);
			if (s > s0) { s0 = s; best = p; }
		}
		if (best == null) return false;
		BlockPos p = best;
		boolean safe = b.only == Tech.SAFE_ANCHOR || b.only != Tech.ANCHOR && b.only != Tech.DOUBLE_ANCHOR && may(Tech.SAFE_ANCHOR) && roll(b.play == Play.RUSHER ? 0.3f : 0.75f) && Boom.hurts(b, Vec3d.ofCenter(p), Boom.ANCHOR) > 1.5f;
		boolean twice = b.only == Tech.DOUBLE_ANCHOR || b.only == null && may(Tech.DOUBLE_ANCHOR) && roll(0.4f);
		Script s = new Script(safe ? Tech.SAFE_ANCHOR : Tech.ANCHOR);
		set(s, p, safe);
		if (twice) { s.pause(Math.max(1, 9 - sk.hands * 3)); s.then(3, () -> { b.did(Tech.DOUBLE_ANCHOR); return true; }); set(s, p, false); }
		script = s;
		return true;
	}

	private void set(Script s, BlockPos p, boolean safe) {
		s.then(12, () -> { b.hold(Items.RESPAWN_ANCHOR); return w().getBlockState(p).isOf(Blocks.RESPAWN_ANCHOR) || b.place(p, tol()); }).pause(sk.hands / 2);
		if (safe) {
			// glowstone right in front of itself, in the line to the anchor
			s.upTo(8, () -> {
				Vec3d d = Vec3d.ofCenter(p).subtract(b.getEntityPos());
				BlockPos q = BlockPos.ofFloored(b.getEntityPos().add(new Vec3d(d.x, 0, d.z).normalize().multiply(1.1)));
				if (q.equals(p)) return true;
				b.hold(Items.GLOWSTONE);
				if (!b.canPlace(q)) return true;
				if (!b.place(q, tol())) return false;
				b.did(Tech.SAFE_ANCHOR);
				return true;
			}).pause(sk.hands / 2);
		}
		s.then(12, () -> { b.hold(Items.GLOWSTONE); BlockState a = w().getBlockState(p); if (!a.isOf(Blocks.RESPAWN_ANCHOR)) return false; return a.get(RespawnAnchorBlock.CHARGES) > 0 || b.clickBlock(p, tol()); })
			.pause(sk.hands / 2)
			.then(14, () -> {
				b.hold(b.slot(Items.END_CRYSTAL) >= 0 ? b.sword() : b.sword());
				// only when it still hurts you more
				if (sk.v >= 2.5f && worth(Vec3d.ofCenter(p), Boom.ANCHOR) < 0) { b.aim(Vec3d.ofCenter(p), 0.3f); return false; }
				if (!b.clickBlock(p, tol())) return false;
				b.did(Tech.ANCHOR);
				return true;
			});
	}

	/** Obsidian between itself and what you've put down. */
	private boolean blockOff(double flat) {
		if (!may(Tech.BLOCK_OFF) || flat > 7) return false;
		if (b.only == null && (b.health() > (b.play == Play.TURTLE ? 15 : 9) || r.nextInt(5) > 0)) return false;
		if (b.only != null && b.now % 50 > 1) return false;
		Vec3d d = foePos().subtract(b.getEntityPos());
		BlockPos q = BlockPos.ofFloored(b.getEntityPos().add(new Vec3d(d.x, 0, d.z).normalize().multiply(1.2)));
		if (!b.canPlace(q)) return false;
		b.hold(Items.OBSIDIAN);
		script = new Script(Tech.BLOCK_OFF).then(10, () -> { b.hold(Items.OBSIDIAN); if (!b.place(q, tol())) return false; b.did(Tech.BLOCK_OFF); return true; });
		return true;
	}
}
