package dev.luca.deflink.pvp.train;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.CrossbowItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;

/**
 * Axe and shield. It waits behind the shield with a full swing and keeps clicking, so breaking the shield hurts at once;
 * drops the shield as bait; breaks yours and follows up with crossbow or sword; and has six arrows to use wisely.
 */
class AxeBrain extends Melee {
	private int up, down, broken = 99, stun, shot, loading, drawing, raiseWait;
	private boolean wasUp;

	AxeBrain(Bot b) { super(b); }

	private boolean hasShield() { return b.getOffHandStack().isOf(Items.SHIELD) && !b.getItemCooldownManager().isCoolingDown(b.getOffHandStack()); }
	private boolean raised() { return b.isUsingItem() && b.getActiveHand() == Hand.OFF_HAND; }
	private void raise() { if (!raised() && hasShield() && !b.isUsingItem() && raiseWait <= 0) b.setCurrentHand(Hand.OFF_HAND); }
	private void lower() { if (raised()) { b.stopUsingItem(); raiseWait = 2; } }

	@Override float weight(Plan p) {
		float pr = b.play == Play.TURTLE ? 2.2f : b.play == Play.COUNTER ? 1.7f : b.play == Play.RUSHER ? 0.6f : 1;
		return switch (p) {
			case GUARD -> (sk.v < 0.5f ? 1.5f : 5.5f) * pr * b.mem.likes("GUARD") * (hasShield() ? 1 : 0);
			case BAIT -> sk.v < 0.8f || !hasShield() ? 0 : (b.play == Play.TRICKSTER ? 5 : b.play == Play.RUSHER ? 0.8f : 2.4f) * b.mem.likes("BAIT");
			case SHOOT -> b.flat() > 6 && ammo() ? 7 : 0;
			case CRITS -> super.weight(p) * 1.4f;
			case RESET, TRADE -> super.weight(p) * 0.3f;
			default -> super.weight(p);
		};
	}

	private boolean ammo() { return b.count(Items.ARROW) > 0 || loaded() >= 0; }
	/** Slot of a loaded crossbow, or -1. */
	private int loaded() { int k = b.slot(Items.CROSSBOW); return k >= 0 && CrossbowItem.isCharged(b.getInventory().getStack(k)) ? k : -1; }

	/** Mostly the axe; the sword against somebody without a shield, or while the axe would take too long. */
	@Override int weapon() {
		int a = b.axe();
		if (a < 0) return b.sword();
		if (stun > 0 && b.sk.v >= 2) return b.sword();
		return b.play == Play.RUSHER && sk.v >= 2 && !b.noticed().block() && plan == Plan.RUSH ? b.sword() : a;
	}

	@Override boolean special(double dist, double flat) {
		if (raiseWait > 0) raiseWait--;
		if (stun > 0) stun--;
		if (shot > 0) shot--;
		broken++;
		// my shield just broke: the click that was waiting behind it comes out now
		if (wasUp && !raised() && b.getItemCooldownManager().isCoolingDown(b.getOffHandStack())) {
			broken = 0;
			if (b.only == null || b.only == Tech.SHIELD_PUNISH) up = roll(sk.at(0.15f, 0.45f, 0.75f, 0.92f, 1)) ? Math.round(sk.at(7, 4, 2, 1, 0)) : -1; else up = -1;
			if (b.only == null) { start(roll(0.5f) ? Plan.CRITS : Plan.SPACE); left = 40; }
		}
		wasUp = raised();
		if (up >= 0 && broken < 14) {
			b.aimAtFoe();
			b.hold(b.axe());
			b.fwd = flat > 2 ? 1 : 0;
			if (up > 0) { up--; return true; }
			if (b.reaches(b.foe, 3) && b.aimed(b.foe, 3)) { b.hit(b.foe); b.did(Tech.SHIELD_PUNISH); up = -1; }
			return true;
		}
		up = -1;
		if (b.only != null && b.only != Tech.STUN && b.only != Tech.SHOTS) return guards(flat);
		// yours is up: break it
		if (b.noticed().block() && dist < 5.5 && plan != Plan.SHOOT && (stun == 0) && breaker) { breakIt(flat); return true; }
		if (!b.noticed().block()) breaker = roll(0.02f) ? roll(sk.at(0.3f, 0.7f, 0.95f, 1, 1)) : breaker;
		if (after > 0 && follow(flat)) return true;
		return arrows(dist, flat) || guards(flat);
	}

	private boolean breaker = true;
	private int after;

	private void breakIt(double flat) {
		lower();
		b.aimAtFoe();
		b.fwd = flat > 2.2 ? 1 : 0;
		b.sprint = true;
		strafe(0.6f, 18);
		// swapping from the charged sword keeps its short recovery
		boolean swap = sk.v >= 2.6f && b.getMainHandStack() == b.getInventory().getStack(b.sword()) && b.charge() > 0.9f;
		if (!swap) b.hold(b.axe());
		if (b.charge() < sk.at(0.9f, 0.6f, 0.3f, 0.2f, 0.12f) || !b.reaches(b.foe, sk.reach) || !b.aimed(b.foe, sk.reach)) return;
		if (r.nextInt(sk.click + 1) > 0) return;
		boolean was = b.foe.isBlocking();
		if (swap) b.hold(b.axe());
		b.hit(b.foe);
		if (swap) b.hold(b.sword());
		if (was && !b.foe.isBlocking()) { stun = 60; after = trick(Tech.STUN) ? 24 : 0; if (after > 0) b.did(Tech.STUN); if (b.only == null) { start(Plan.CRITS); left = 45; } }
	}

	/** Right after breaking a shield: a loaded crossbow in the face, then crits. */
	private boolean follow(double flat) {
		after--;
		int k = loaded();
		if (k < 0 || flat > 6) return false;
		b.aim(b.guess(1).add(0, 1.1, 0), 0.6f);
		b.fwd = flat > 2.5 ? 1 : -0.5f;
		b.hold(k);
		if (after > 24 - sk.hands || !b.aimed(b.foe, 8)) return true;
		b.use(Hand.MAIN_HAND);
		b.did(Tech.SHOTS);
		after = 0;
		return true;
	}

	/** Loading, drawing and shooting. */
	private boolean arrows(double dist, double flat) {
		if (loading > 0) {
			b.aimAtFoe();
			keep(flat, 9, 3);
			strafe(1, 18);
			if (!b.isUsingItem() || --loading == 0) { loading = 0; if (b.isUsingItem()) b.stopUsingItem(); shot = 20; return false; }
			if (flat < 4 && b.only == null && b.sk.v >= 1.5f && loading > 8) { loading = 0; b.stopUsingItem(); return false; }
			return true;
		}
		if (drawing > 0) {
			drawing++;
			shoot(b.guess(0), 3, dist, drawing > 21);
			keep(flat, 10, 4);
			strafe(1, 14);
			if (!b.isUsingItem()) { drawing = 0; shot = 40; return false; }
			if (flat < 3.4 && b.only == null) { b.clearActiveItem(); drawing = 0; shot = 40; return false; }
			if (drawing > 20 && (b.aimedFar || drawing > 45)) { if (!b.noticed().block() || drawing > 60) { b.stopUsingItem(); b.did(Tech.SHOTS); drawing = 0; shot = 50 + r.nextInt(60); } }
			return true;
		}
		if (shot > 0 || raised()) return false;
		int k = loaded();
		boolean only = b.only == Tech.SHOTS;
		if (k >= 0 && dist > (only ? 1 : 5) && dist < 18 && !b.noticed().block() && b.seenFor > sk.react) {
			b.hold(k);
			shoot(b.guess(0), 3.15, dist, true);
			strafe(1, 16);
			keep(flat, 6, 2);
			if (b.aimedFar) { b.use(Hand.MAIN_HAND); b.did(Tech.SHOTS); shot = 25 + r.nextInt(30); }
			return true;
		}
		if (b.count(Items.ARROW) == 0) return false;
		if (k < 0 && dist > (only ? 0 : sk.v < 1 ? 5 : 6.5) && (only || r.nextInt(20) == 0) && b.slot(Items.CROSSBOW) >= 0) {
			b.hold(Items.CROSSBOW);
			b.setCurrentHand(Hand.MAIN_HAND);
			loading = 28;
			return true;
		}
		if (dist > 8 && b.count(Items.ARROW) > (k >= 0 || b.slot(Items.CROSSBOW) < 0 ? 0 : 1) && (only || r.nextInt(26) == 0) && b.hold(Items.BOW)) {
			b.setCurrentHand(Hand.MAIN_HAND);
			drawing = 1;
			return true;
		}
		return false;
	}

	private void shoot(Vec3d at, double speed, double dist, boolean now) { b.shootAt(at, speed); if (!now) b.aimedFar = false; }

	/** Shield up, axe ready, clicking. Or shield down on purpose. */
	private boolean guards(double flat) {
		if (plan != Plan.GUARD && plan != Plan.BAIT) { lower(); return false; }
		if (--left <= 0) { lower(); choose(); return true; }
		age++;
		b.hold(b.axe());
		b.aimAtFoe();
		float c = b.charge();
		Bot.Look s = b.noticed();
		if (!hasShield()) { lower(); start(b.only == null ? Plan.SPACE : plan); if (b.only == null) return false; }
		if (plan == Plan.GUARD) {
			b.fwd = flat > 2.6 ? 1 : 0;
			strafe(0.8f, 22);
			b.sprint = flat > 5;
			if (down > 0) {
				// out from behind the shield for one hit
				down--;
				lower();
				go = true;
				b.fwd = 1;
				if (b.reaches(b.foe, sk.reach) && b.aimed(b.foe, sk.reach) && c > 0.9f && r.nextInt(sk.click + 1) == 0) { b.hit(b.foe); down = 0; raiseWait = 1; }
				return true;
			}
			if (flat < 6) raise();
			boolean open = s.swung() < 8 && !s.block();
			if (b.only == null && c >= 1 && flat < 3.6 && age > 12 && (open && roll(0.25f + sk.v * 0.1f) || roll(0.02f + (b.play == Play.RUSHER ? 0.03f : 0)))) down = 14;
			return true;
		}
		// bait
		if (phase == 0) { raise(); keep(flat, 3.3, 0.4); strafe(0.7f, 20); if (flat < 4.2 && age > 14 + r.nextInt(10)) { phase = 1; wait = 9 + r.nextInt(6); lower(); b.did(Tech.SHIELD_BAIT); } }
		else if (phase == 1) {
			b.fwd = flat < 3.4 ? -1 : 0;
			strafe(1, 12);
			boolean bit = s.swung() <= 4;
			if (bit || --wait <= 0) { phase = bit ? 2 : 0; wait = 16; age = 0; }
		} else {
			b.fwd = 1; b.sprint = true;
			if (b.isOnGround() && c > 0.6f && flat < 3.4 && roll(sk.tech)) b.jump = true;
			boolean ok = b.isOnGround() && !b.jump || falling();
			if (c > 0.9f && ok && b.reaches(b.foe, sk.reach) && b.aimed(b.foe, sk.reach)) { if (falling()) b.setSprinting(false); b.hit(b.foe); wait = 0; }
			if (--wait <= 0) { phase = 0; age = 0; }
		}
		return true;
	}

	@Override void melee() {
		if (b.isUsingItem() && !raised()) return;
		lower();
		super.melee();
	}

	@Override void landed() {
		boolean fell = plan == Plan.CRITS;
		super.landed();
		if (fell) b.did(Tech.AXE_CRITS);
		// behind the shield again while the axe recovers
		if (b.only == null && hasShield() && weapon() == b.axe() && roll(sk.at(0.1f, 0.35f, 0.55f, 0.6f, 0.65f)) && !b.noticed().block()) { start(sk.v >= 0.8f && r.nextInt(100) < (b.play == Play.TRICKSTER ? 50 : 22) ? Plan.BAIT : Plan.GUARD); left = plan == Plan.BAIT ? 50 : 22 + r.nextInt(16); }
	}
}
