package dev.luca.deflink.pvp.train;

import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.projectile.thrown.EnderPearlEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;

/**
 * Mace fighting: up with a wind charge, a caught pearl or an elytra, and down on you; stun slams through shields, Wind
 * Burst chains, Breach swaps on the ground. Knows that it can be hit from above too.
 */
class MaceBrain extends Melee {
	private Script script;
	private int rest = 40, guard;
	/** In the air to come down on you. */
	private boolean diving;
	private int dive, burst, hitWait;
	private double top;
	private boolean aimedWell = true;

	MaceBrain(Bot b) { super(b); }

	private int mace(RegistryKey<Enchantment> e) {
		var reg = b.getEntityWorld().getRegistryManager().getOrThrow(RegistryKeys.ENCHANTMENT);
		int any = -1;
		for (int k = 0; k < 36; k++) { ItemStack s = b.getInventory().getStack(k); if (!s.isOf(Items.MACE)) continue; any = k; if (EnchantmentHelper.getLevel(reg.getOrThrow(e), s) > 0) return k; }
		return any;
	}

	@Override float weight(Plan p) { return p == Plan.TRADE ? 0 : super.weight(p); }

	@Override boolean special(double dist, double flat) {
		if (rest > 0) rest--;
		if (burst > 0) burst--;
		if (hitWait > 0) hitWait--;
		wear();
		if (script != null) {
			if (script.run()) return true;
			if (!script.finished()) rest = Math.max(rest, 25); // it went wrong
			script = null;
		}
		if (!b.isOnGround() && (diving || b.fallDistance > 1.6)) { fall(dist, flat); return true; }
		if (b.isOnGround() && diving && dive > 3) { diving = false; rest = Math.max(rest, Math.round(sk.at(70, 45, 28, 16, 8))); }
		if (diving) dive++;
		if (b.eating()) { b.eat(0); return true; }
		float low = switch (b.play) { case RUSHER -> 6; case TURTLE -> 14; default -> 10; };
		if (dodge(flat)) return true;
		if (b.only == null && b.health() < low && (flat > 5 || sk.v < 2) && b.eat(low)) return true;
		if (rest == 0 && b.seenFor > sk.react && dist < 40 && begin(dist, flat)) return true;
		if (b.only != null && b.only != Tech.BREACH_SWAP) { b.aimAtFoe(); keep(flat, 7, 2); strafe(1, 22); return true; }
		if (b.only == null && dist > 16 && b.pearlReady() && sk.v >= 0.8f && b.seenFor > 10) { Vec3d to = b.guess(6); script = new Script(null).then(30, () -> b.pearlTo(to)); return true; }
		return false;
	}

	/** Armour back on after flying. */
	private void wear() {
		if (diving || script != null || !b.getEquippedStack(EquipmentSlot.CHEST).isOf(Items.ELYTRA)) return;
		if (b.now % sk.hands == 0) chest(false);
	}
	/** Swaps elytra and chestplate with a right click. */
	private boolean chest(boolean wings) {
		boolean on = b.getEquippedStack(EquipmentSlot.CHEST).isOf(Items.ELYTRA);
		if (on == wings) return true;
		int k = -1;
		for (int i = 0; i < 36; i++) { ItemStack s = b.getInventory().getStack(i); if (wings ? s.isOf(Items.ELYTRA) : s.isOf(Items.NETHERITE_CHESTPLATE) || s.isOf(Items.DIAMOND_CHESTPLATE) || s.isOf(Items.IRON_CHESTPLATE)) k = i; }
		if (!b.hold(k)) return true;
		b.use(Hand.MAIN_HAND);
		return b.getEquippedStack(EquipmentSlot.CHEST).isOf(Items.ELYTRA) == wings;
	}

	// ------------------------------------------------------------------ up

	private boolean begin(double dist, double flat) {
		Tech t = b.only;
		if (t == null) {
			float eager = switch (b.play) { case RUSHER -> 0.09f; case TRICKSTER -> 0.07f; case COUNTER, SPACER -> 0.05f; case TURTLE -> 0.03f; };
			if (!roll(eager * sk.at(0.3f, 0.6f, 0.9f, 1.2f, 1.6f))) return false;
			float x = r.nextFloat();
			boolean odd = b.play == Play.TRICKSTER;
			t = x < (odd ? 0.4f : 0.25f) * sk.tech ? Tech.PEARL_CATCH : x < (odd ? 0.65f : 0.38f) * sk.tech ? Tech.ELYTRA_DIVE : Tech.WIND_SMASH;
			if (sk.v < t.from - 0.4f) t = Tech.WIND_SMASH;
		}
		if (t == Tech.BREACH_SWAP) return false;
		if (t == Tech.PEARL_CATCH && dist < 10 && b.pearlReady()) { pearlCatch(); return true; }
		if (t == Tech.ELYTRA_DIVE && dist > 5 && b.slot(Items.ELYTRA) >= 0 && b.slot(Items.FIREWORK_ROCKET) >= 0) { elytra(); return true; }
		if (t == Tech.PEARL_CATCH && b.only != null) return false;
		if (dist > 9 || b.slot(Items.WIND_CHARGE) < 0) return false;
		windJump();
		return true;
	}

	private void up() { diving = true; dive = 0; top = b.getY(); aimedWell = roll(sk.at(0.35f, 0.55f, 0.75f, 0.92f, 0.99f)); }

	/** Look down, jump, throw. */
	private void windJump() {
		script = new Script(Tech.WIND_SMASH)
			.then(14, () -> { b.hold(Items.WIND_CHARGE); b.fwd = b.flat() > 3 ? 1 : 0; b.sprint = true; return b.face(Bot.yawTo(foePos().subtract(b.getEntityPos())), 88, 9); })
			.then(10, () -> { b.hold(Items.WIND_CHARGE); b.jump = true; b.fwd = b.flat() > 2 ? 1 : 0; b.sprint = true; return !b.isOnGround() || b.getItemCooldownManager().isCoolingDown(b.getMainHandStack()); })
			.then(4, () -> { b.turn(b.getYaw(), 90); if (!b.throwIt(Items.WIND_CHARGE)) return false; b.did(Tech.WIND_SMASH); up(); return true; });
	}

	private int pearlId;
	/** A pearl up, a wind charge after it: they meet in the air, and that is where the bot is then. */
	private void pearlCatch() {
		int gap = 1 + r.nextInt(3);
		Vec3d d = foePos().subtract(b.getEntityPos());
		float yaw = Bot.yawTo(d), pitch = -90;
		double[] from = {0};
		script = new Script(Tech.PEARL_CATCH)
			.then(24, () -> { b.hold(Items.ENDER_PEARL); return b.face(yaw, pitch, 1) && b.isOnGround() && b.getVelocity().horizontalLengthSquared() < 1e-3; })
			.then(6, () -> { from[0] = b.getY(); return b.throwIt(Items.ENDER_PEARL); })
			.pause(gap)
			.then(6, () -> { b.setPitch(pitch); b.setYaw(yaw); return b.throwIt(Items.WIND_CHARGE); })
			.then(60, () -> {
				b.aimAtFoe();
				if (b.getY() > from[0] + 6) { b.did(Tech.PEARL_CATCH); up(); return true; }
				// missed each other: it comes down where it likes
				return dive++ > 1000;
			});
	}

	private void elytra() {
		int[] rockets = {0};
		double y0 = b.getY();
		script = new Script(Tech.ELYTRA_DIVE)
			.then(10 + sk.hands, () -> chest(true))
			.then(12, () -> { b.jump = b.isOnGround(); b.fwd = 1; b.sprint = true; if (!b.isOnGround() && b.getVelocity().y < 0.1) { b.checkGliding(); } return b.isGliding(); })
			.then(80, () -> {
				b.hold(Items.FIREWORK_ROCKET);
				b.turn(Bot.yawTo(foePos().subtract(b.getEntityPos())) + 40, -62);
				if (rockets[0] == 0 || rockets[0] == 1 && b.getVelocity().y < 0.7 && b.getY() < y0 + 20) { if (b.use(Hand.MAIN_HAND)) rockets[0]++; }
				return b.getY() > y0 + 21 || rockets[0] > 1 && b.getVelocity().y < 0.1;
			})
			.then(70, () -> {
				// down at you, a bit ahead of where you walk
				Vec3d at = b.guess(8), d = at.subtract(b.getEntityPos());
				b.aim(at.add(0, 2, 0), 0.4f);
				if (b.isOnGround()) return true;
				return d.y > -9 || d.horizontalLength() < 3.5;
			})
			.then(8, () -> { b.aimAtFoe(); if (!chest(false)) return false; if (!b.isOnGround()) { b.did(Tech.ELYTRA_DIVE); up(); } return true; });
	}

	// ------------------------------------------------------------------ down

	private void fall(double dist, double flat) {
		top = Math.max(top, b.getY());
		diving = true;
		// steering: towards where you'll be when it lands
		Vec3d v = b.getVelocity(), to = foePos();
		double high = b.getY() - to.y;
		int t = (int) Math.max(1, Math.min(20, high / 0.9));
		Vec3d at = aimedWell ? b.guess(Math.min(t, 6)) : b.seen(14).pos();
		Vec3d d = at.subtract(b.getEntityPos().add(v.x * 3, 0, v.z * 3));
		if (high > 5 || v.y > 0) { b.turn(Bot.yawTo(d), 45); b.fwd = d.horizontalLength() > 0.35 ? 1 : 0; b.sprint = d.horizontalLength() > 2.5; }
		else { b.aim(b.foe.getBoundingBox().getCenter(), 0.35f); Vec3d f = b.getRotationVector(0, b.getYaw()); b.fwd = d.horizontalLength() > 0.35 ? d.dotProduct(f) > 0 ? 1 : -1 : 0; }
		if (v.y >= -0.1) return;
		boolean burstNow = burst == 0 && (b.only == Tech.WIND_BURST || b.only == null && sk.v >= 0.6f && b.fallDistance > 2 && (b.play == Play.RUSHER || r.nextInt(3) > 0 || burstOn));
		int m = burstNow ? mace(Enchantments.WIND_BURST) : mace(Enchantments.DENSITY);
		if (b.now % 3 == 0 || !b.getMainHandStack().isOf(Items.MACE)) b.hold(m);
		if (hitWait > 0 || b.fallDistance < 1.6 || b.isGliding()) { save(high); return; }
		if (b.foe.getBoundingBox().squaredMagnitude(b.getEyePos()) < 3 * 3 && b.canSee(b.foe)) {
			// late swings miss or land without height; good ones wait for the last moment
			if (!aimedWell && roll(0.6f)) { b.miss(); hitWait = 12; return; }
			b.face(b.foe.getBoundingBox().getCenter(), 90);
			if (b.foe.isBlocking() && trick(Tech.STUN_SLAM) && b.axe() >= 0) { b.hold(b.axe()); b.hit(b.foe); b.did(Tech.STUN_SLAM); b.hold(m); }
			boolean wb = m == mace(Enchantments.WIND_BURST) && burstNow;
			b.hit(b.foe);
			hitWait = 5;
			if (wb) { burst = 0; burstOn = true; b.did(Tech.WIND_BURST); dive = 0; aimedWell = roll(sk.at(0.3f, 0.5f, 0.7f, 0.9f, 0.98f)); if (r.nextInt(3) == 0 && b.only == null) { burst = 40; burstOn = false; } }
			return;
		}
		save(high);
	}
	private boolean burstOn;

	/** About to hit the ground hard with nobody there: a wind charge breaks the fall. */
	private void save(double high) {
		if (high > 3.5 || b.fallDistance < 9 || sk.v < 1.6f || b.getVelocity().y > -0.6 || b.flat() < 3) return;
		b.setPitch(90);
		if (b.throwIt(Items.WIND_CHARGE)) { b.fallDistance = Math.min(b.fallDistance, 12); aimedWell = roll(sk.tech); }
	}

	// ------------------------------------------------------------------ you above it

	private boolean dodge(double flat) {
		Bot.Look s = b.noticed();
		double high = s.pos().y - b.getY();
		if (guard > 0) {
			guard--;
			b.aim(b.guess(0).add(0, 1, 0), 0.6f);
			if (guard == 0 || high < 1.5 && s.ground()) { guard = 0; if (b.isUsingItem()) b.stopUsingItem(); }
			return true;
		}
		if (b.only != null || high < 4 || s.vel().y > -0.35 || flat > 5.5 || sk.v < 0.8f) return false;
		boolean safe = b.play == Play.TURTLE || b.play == Play.COUNTER;
		if (safe && b.slot(Items.SHIELD) >= 0 && !b.getItemCooldownManager().isCoolingDown(Items.SHIELD.getDefaultStack()) && roll(sk.tech)) { b.hold(Items.SHIELD); b.setCurrentHand(Hand.MAIN_HAND); guard = 22; return true; }
		// out from under it
		b.turn(b.getYaw(), 0);
		b.fwd = 1; b.sprint = true;
		strafe(1, 30);
		if (b.isOnGround() && sk.v > 2) b.jump = true;
		return true;
	}

	// ------------------------------------------------------------------ on the ground

	@Override void strike() {
		// the sword's strength with the Breach mace's enchantment: swapped in the moment of the hit
		boolean swap = (b.only == Tech.BREACH_SWAP || trick(Tech.BREACH_SWAP)) && b.getMainHandStack() == b.getInventory().getStack(b.sword()) && b.charge() > 0.9f;
		if (swap && go && !(plan == Plan.CRITS && !falling()) && b.reaches(b.foe, sk.reach) && b.aimed(b.foe, sk.reach)) {
			b.hold(mace(Enchantments.BREACH));
			b.hit(b.foe);
			b.hold(b.sword());
			b.did(Tech.BREACH_SWAP);
			landed();
			return;
		}
		super.strike();
	}
}
