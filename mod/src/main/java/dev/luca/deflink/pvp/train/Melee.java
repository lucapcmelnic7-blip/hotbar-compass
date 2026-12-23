package dev.luca.deflink.pvp.train;

import net.minecraft.util.math.Vec3d;

import java.util.Random;

/**
 * Sword fighting. At any moment the bot follows one plan (rush, crit chain, hit select, spacing, fakes, trading for
 * p-crits, getting away) and picks the next one by playstyle, level, mood and by what worked on you so far. On top of
 * that come reflexes: jump resets, p-crits when it's lifted, breaking out of combos.
 */
class Melee {
	enum Plan { RUSH, CRITS, SELECT, SPACE, FAKE, TRADE, RESET, GUARD, BAIT, SHOOT }

	final Bot b;
	final Skill sk;
	final Random r;
	Plan plan = Plan.RUSH;
	int left, age;
	private float myHp, foeHp;
	/** Will swing as soon as it can. */
	boolean go;
	int tap, back, phase, wait;
	private int click = -1, flip, strafe = 1;
	private float threshold = 0.9f;
	private boolean lifted, wantJump;
	/** -1 scared to 1 cocky. */
	float mood;

	Melee(Bot b) { this.b = b; sk = b.sk; r = b.r; strafe = r.nextBoolean() ? 1 : -1; }

	boolean roll(float p) { return r.nextFloat() < p; }
	/** A trick comes off: level decides, more often when it's the only thing practised. */
	boolean trick(Tech t) { return b.only == t ? roll(Math.max(0.85f, sk.tech)) : b.only == null && sk.v >= t.from - 0.4f && roll(sk.tech); }
	boolean is(Play p) { return b.play == p; }

	// ------------------------------------------------------------------ every tick

	void think(boolean knocked) {
		feel();
		if (b.style != Style.SWORD && b.style != Style.AXE) b.totem();
		b.tickPearl();
		reflexes(knocked);
		if (b.dummy) { dummy(); return; }
		if (special(b.dist(), b.flat())) return;
		melee();
	}

	/** For the other styles: tricks that take over from the plain fight. */
	boolean special(double dist, double flat) { return false; }

	private void dummy() {
		Bot.Look s = b.seen(sk.lag);
		b.aimAtFoe();
		double f = b.flat();
		b.fwd = f > 4 ? 1 : f < 2.4 ? -0.8f : 0;
		b.sprint = b.fwd > 0;
		strafe(1, 16);
		b.side = strafe;
	}

	void melee() {
		if (--left <= 0) choose();
		age++;
		move();
		aimFor();
		strike();
	}

	void aimFor() { b.aimAtFoe(); }

	// ------------------------------------------------------------------ mood and memory

	private void feel() {
		if (b.now % 10 != 0) return;
		float ahead = (b.health() - b.foeHealth()) / 20f, low = b.health() / b.getMaxHealth();
		mood = Math.max(-1, Math.min(1, ahead + (low < 0.3f ? -0.5f : 0) + Training.lead(b) * 0.12f));
		// beginners panic, good ones only get a little careless when it goes well
		b.shake = 1 + Math.max(0, -mood) * (1 - sk.v / 4) * 0.7f + Math.max(0, mood) * 0.25f;
		Bot.Look s = b.noticed();
		if (b.dist() < 6) { b.mem.seen++; if (s.block()) b.mem.blocks++; }
	}

	private void score() {
		float d = (foeHp - b.foeHealth()) - (myHp - b.health());
		if (age > 5 && foeHp > 0) b.mem.learn(plan.name(), d, sk.v / 4f * 0.8f);
		myHp = b.health();
		foeHp = b.foeHealth();
	}

	// ------------------------------------------------------------------ which plan

	private Plan practised() {
		return b.only == null ? null : switch (b.only) {
			case W_TAP, JUMP_RESET, STUN -> Plan.RUSH;
			case SPACING -> Plan.SPACE;
			case CRITS, AXE_CRITS -> Plan.CRITS;
			case HIT_SELECT -> Plan.SELECT;
			case P_CRIT -> Plan.TRADE;
			case FAKES -> Plan.FAKE;
			case SHIELD_PUNISH -> Plan.GUARD;
			case SHIELD_BAIT -> Plan.BAIT;
			case SHOTS -> Plan.SHOOT;
			default -> null;
		};
	}

	/** RUSH, CRITS, SELECT, SPACE, FAKE, TRADE, RESET for each playstyle. */
	private static final float[][] LIKES = {
		{5, 5, 0.4f, 0.6f, 0.7f, 0.8f, 0},
		{0.8f, 1.6f, 6, 1.2f, 1, 2.2f, 0.4f},
		{0.6f, 1, 1.6f, 6.5f, 1.4f, 0.3f, 0.5f},
		{1.4f, 2.2f, 2, 1.4f, 5, 1.2f, 0.6f},
		{0.5f, 0.8f, 3, 3, 0.8f, 0.5f, 2.6f}};
	/** From which level on a plan exists. */
	private static final float[] FROM = {0, 0.8f, 1, 1, 1.8f, 1.8f, 0};

	float weight(Plan p) {
		int i = p.ordinal();
		if (i >= 7) return 0;
		float w = LIKES[b.play.ordinal()][i];
		if (sk.v < FROM[i]) return 0;
		// new players mostly just run at you, whatever they'd like to do
		if (i == 0) w += sk.at(6, 2.5f, 0.6f, 0, 0);
		if (p == Plan.RESET) { w *= b.health() < b.getMaxHealth() * 0.5f ? 1.6f : 0.4f; if (b.style == Style.SWORD && b.health() > 12) w *= 0.5f; }
		if (p == Plan.SELECT || p == Plan.TRADE) w *= 0.7f + b.mem.critter();
		if (mood > 0.35f && (p == Plan.RUSH || p == Plan.CRITS)) w *= 1.4f;
		if (mood < -0.35f && (p == Plan.SELECT || p == Plan.SPACE)) w *= 1.3f;
		return w * b.mem.likes(p.name());
	}

	void choose() {
		score();
		Plan p = practised();
		if (p == null) {
			float sum = 0;
			for (Plan q : Plan.values()) sum += weight(q);
			float x = r.nextFloat() * sum;
			p = Plan.RUSH;
			for (Plan q : Plan.values()) { x -= weight(q); if (x < 0) { p = q; break; } }
		}
		start(p);
	}

	void start(Plan p) {
		plan = p;
		age = phase = wait = 0;
		go = false;
		left = switch (p) { case RUSH -> 50 + r.nextInt(60); case CRITS -> 45 + r.nextInt(70); case SELECT -> 60 + r.nextInt(50); case SPACE -> 60 + r.nextInt(80); case FAKE -> 40 + r.nextInt(30); case TRADE -> 50; case RESET -> 25 + r.nextInt(35); case GUARD -> 50 + r.nextInt(60); case BAIT -> 50; case SHOOT -> 70; };
		if (is(Play.TRICKSTER)) left = left * 2 / 3;
	}

	// ------------------------------------------------------------------ reflexes

	int sinceLift = 99;

	private void reflexes(boolean knocked) {
		sinceLift++;
		if (!knocked) return;
		boolean mine = b.sinceHurt <= 1;
		if (mine) { b.mem.hits++; if (b.lastHurt > 3.4f) b.mem.crits++; }
		// jump right as the hit lands: the push goes up and forward instead of back
		boolean calm = b.style == Style.SWORD || b.style == Style.AXE;
		if (b.isOnGround() && calm && (trick(Tech.JUMP_RESET) || b.dummy && roll(0.6f)) && roll(is(Play.TURTLE) ? 0.5f : 0.75f)) {
			b.jump = b.sprint = true;
			b.fwd = 1;
			wantJump = true;
			b.did(Tech.JUMP_RESET);
			sinceLift = 0;
			return;
		}
		if (b.getVelocity().y > 0.2) {
			sinceLift = 0;
			float p = is(Play.COUNTER) ? 0.95f : is(Play.RUSHER) ? 0.75f : is(Play.TURTLE) ? 0.3f : 0.55f;
			lifted = plan == Plan.TRADE || roll(p) && trick(Tech.P_CRIT);
		}
		if (b.comboed >= 3 && sk.v >= 1.5f) back = Math.max(back, 3 + r.nextInt(4)); // out of the combo
	}

	// ------------------------------------------------------------------ feet

	/** New direction now and then. how = how much of it, every = about how many ticks. */
	void strafe(float how, int every) {
		if (--flip <= 0) { flip = every / 2 + r.nextInt(Math.max(2, every)); strafe = -strafe; if (r.nextInt(6) == 0) flip *= 2; }
		b.side = strafe * how;
	}

	/** Goes to that distance and stays about there. */
	void keep(double f, double want, double band) {
		b.fwd = f > want + band ? 1 : f < want - band ? -1 : 0;
		b.sprint = b.fwd > 0;
	}

	void move() {
		double f = b.flat();
		float c = b.charge();
		if (tap > 0) tap--;
		if (back > 0) back--;
		boolean high = foeAbove();
		switch (plan) {
			case RUSH -> {
				b.fwd = f < 1.1 && sk.v >= 1.5f ? -0.4f : f < (sk.v < 1 ? 1.4 : 1.9) && c < 0.6f && sk.v >= 1 ? 0 : 1;
				b.sprint = sk.v >= 0.6f || f > 6 || (b.now / 40 & 1) == 0;
				go = true;
			}
			case CRITS -> {
				b.fwd = f < 1.2 ? 0 : 1;
				b.sprint = b.isOnGround() || b.getVelocity().y > 0;
				// up now, so that it falls just when the swing is ready
				float ready = (0.93f - c) * b.getAttackCooldownProgressPerTick();
				if (b.isOnGround() && f < 3.9 + (b.isSprinting() ? 0.5 : 0) && ready <= 8.5f && back == 0) { b.jump = true; go = true; }
				if (b.isOnGround() && c < 0.4f && f < 2.3) b.fwd = sk.v >= 2 ? -0.6f : 0;
			}
			case SELECT -> {
				Bot.Look s = b.noticed();
				boolean swung = s.swung() <= 3 && f < 4.6;
				if (!go) {
					keep(f, 3.55, 0.35);
					if (swung || b.sinceHurt < 3 || age > 45 + b.play.ordinal() * 8 && c >= 1) { go = true; wait = 16; if (swung || b.sinceHurt < 3) b.did(Tech.HIT_SELECT); }
				} else {
					b.fwd = 1; b.sprint = true;
					if (--wait <= 0) go = false;
				}
			}
			case SPACE -> {
				go = c >= 0.9f;
				if (go) { b.fwd = f > 2.7 ? 1 : f < 2 ? -1 : 0.3f; b.sprint = true; }
				else keep(f, c < 0.6f ? 3.9 : 3.4, 0.25);
			}
			case FAKE -> {
				if (phase == 0) { b.fwd = 1; b.sprint = true; if (f < 3.5) { phase = 1; wait = 5 + r.nextInt(6); b.did(Tech.FAKES); if (r.nextInt(3) == 0 && f > 3.3) b.jump = true; } }
				else if (phase == 1) { b.fwd = -1; if (--wait <= 0) { boolean fell = b.noticed().swung() < 9; phase = fell || r.nextInt(3) > 0 ? 2 : 0; wait = 18; } }
				else { go = true; b.fwd = 1; b.sprint = true; if (--wait <= 0) { phase = 0; go = false; } }
			}
			case TRADE -> {
				b.fwd = f > 2.6 ? 1 : 0;
				b.sprint = f > 3.4;
				if (age > 40) go = true;
			}
			case RESET -> {
				go = f < 2.2 && c >= 1;
				b.fwd = f < 6.5 ? -1 : 0;
				if (f > 8 && b.health() > 14) left = 0;
			}
			default -> {}
		}
		if (f < 5.2) strafe(plan == Plan.SELECT || plan == Plan.SPACE ? 1 : sk.at(0.25f, 0.7f, 0.9f, 1, 1), is(Play.TRICKSTER) ? 9 : plan == Plan.RUSH ? 24 : 16);
		if (tap > 0 && b.fwd > 0) b.fwd = 0; // lets go of W for a moment: the next hit knocks back again
		if (back > 0) b.fwd = -1;
		if (f > 6.5 && plan != Plan.RESET && plan != Plan.SELECT) { b.fwd = 1; b.sprint = true; if (b.isOnGround() && b.isSprinting() && sk.v >= 1.5f) b.jump = true; } // sprint-jumps to catch up
		if (wantJump) { wantJump = false; b.jump = true; b.fwd = 1; b.sprint = true; }
		if (lifted) {
			// rides the knockback down
			if (b.isOnGround() && sinceLift > 3 || sinceLift > 16) lifted = false;
			else { b.sprint = b.getVelocity().y > 0.05; b.fwd = f > 1.4 ? 1 : 0; go = true; }
		}
		if (high && b.style == Style.SWORD) b.fwd = 1;
	}

	private boolean foeAbove() { return b.foe.getY() > b.getY() + 2.5; }

	// ------------------------------------------------------------------ the swing

	int weapon() { return b.sword(); }

	/** Time for a crit: in the air and on the way down. */
	boolean falling() { return !b.isOnGround() && b.getVelocity().y < 0 && b.fallDistance > 0; }

	void strike() {
		if (b.isUsingItem()) return;
		b.hold(weapon());
		if (b.seenFor < sk.react) return;
		if (b.only == Tech.JUMP_RESET && age < 60) return;
		float c = b.charge();
		double f = b.flat();
		// beginners click whenever they feel like it
		if (c >= threshold && b.dist() < 4.4 && roll(sk.sloppy) && !b.aimed(b.foe, sk.reach)) { b.miss(); again(); return; }
		boolean air = !b.isOnGround();
		boolean crit = (plan == Plan.CRITS || lifted) && (air || plan == Plan.CRITS && f > 2.2);
		if (plan == Plan.TRADE && !lifted && age <= 40) return;
		if (!go || c < threshold) return;
		if (crit && !falling()) {
			// already in the air and going up: wait. On the ground with a full swing: a sprint hit opens the chain now and then
			if (air || !roll(0.12f)) return;
		}
		if (!b.reaches(b.foe, sk.reach) || !b.aimed(b.foe, sk.reach)) { click = -1; return; }
		if (click < 0) click = sk.click == 0 ? 0 : r.nextInt(sk.click + 1);
		if (click-- > 0) return;
		if (falling() && (crit || sk.v >= 2)) { b.setSprinting(false); if (lifted) b.did(Tech.P_CRIT); else if (plan == Plan.CRITS) b.did(Tech.CRITS); }
		b.hit(b.foe);
		landed();
	}

	private void again() { threshold = sk.v < 1.6f ? sk.at(0.35f, 0.6f, 0.85f, 0.9f, 0.9f) + r.nextFloat() * 0.45f : 0.901f; if (threshold > 1) threshold = 1; click = -1; }

	/** What follows a hit. */
	void landed() {
		again();
		lifted = false;
		switch (plan) {
			case RUSH, CRITS, TRADE -> { if (b.isOnGround() && trick(Tech.W_TAP)) { tap = 2 + r.nextInt(2); b.did(Tech.W_TAP); } }
			case SPACE -> { if (trick(Tech.SPACING)) { back = 3 + r.nextInt(3); b.did(Tech.SPACING); } go = false; }
			case SELECT, FAKE -> {
				go = false;
				phase = 0;
				age = 0;
				// a won exchange is the start of a combo
				if (b.only == null && roll(is(Play.COUNTER) ? 0.45f : 0.6f) && sk.v >= 1.5f) { score(); start(roll(0.5f) ? Plan.CRITS : Plan.RUSH); left = 30; }
				else back = 2;
			}
			case RESET -> back = 4;
			default -> {}
		}
	}

	Vec3d foePos() { return b.foe.getEntityPos(); }
}
