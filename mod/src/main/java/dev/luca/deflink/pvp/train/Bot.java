package dev.luca.deflink.pvp.train;

import com.mojang.authlib.GameProfile;
import io.netty.channel.ChannelFutureListener;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.EntityVelocityUpdateS2CPacket;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.ArrayDeque;
import java.util.EnumMap;
import java.util.Map;
import java.util.Random;

/**
 * The training partner: a real player as far as the game is concerned (same speed, reach, cooldowns, totems and
 * knockback), steered by code. This class is its body, eyes and hands. They are made to be human: it sees you late, its
 * aim follows and drifts, its clicks come early, late or beside you, and how much of that depends on the level. What it
 * decides to do is up to the brains ({@link Melee} and the others).
 */
public final class Bot extends FakePlayer {
	final Random r = new Random();
	final Skill sk;
	final Style style;
	final Play play;
	/** Only this one trick, or null for everything. */
	Tech only;
	/** Just moves and takes hits. */
	boolean dummy;
	/** Pretended connection delay, in ticks. */
	int ping;
	Memory mem = new Memory();
	/** Set by the training: stands still until the round starts. */
	boolean fighting;
	ServerPlayerEntity foe;
	private Melee brain;

	/** What it did, for the tests. */
	final Map<Tech, Integer> did = new EnumMap<>(Tech.class);
	int hits, swings, crits;
	void did(Tech t) { did.merge(t, 1, Integer::sum); }

	Bot(ServerWorld w, GameProfile p, Style style, Play play, float level) {
		super(w, p);
		sk = new Skill(level);
		this.style = style;
		this.play = play;
		this.networkHandler = new Line(this);
		brain = switch (style) { case SWORD -> new Melee(this); case AXE -> new AxeBrain(this); case MACE -> new MaceBrain(this); case CRYSTALS -> new CrystalBrain(this); case CARTS -> new CartBrain(this); };
	}

	/** Knockback is told to players as a message; this one reads its own mail. */
	private static final class Line extends ServerPlayNetworkHandler implements net.fabricmc.fabric.impl.networking.UntrackedNetworkHandler {
		private final Bot bot;
		Line(Bot b) {
			super(b.getEntityWorld().getServer(), new ClientConnection(NetworkSide.SERVERBOUND), b, ConnectedClientData.createDefault(b.getGameProfile(), false));
			bot = b;
		}
		@Override public void send(Packet<?> p, ChannelFutureListener c) { if (p instanceof EntityVelocityUpdateS2CPacket v && v.getEntityId() == bot.getId()) bot.mail.add(new Push(bot.now + bot.ping, v.getVelocity())); }
		@Override public boolean isConnectionOpen() { return true; }
	}
	private record Push(int at, Vec3d v) {}
	private final ArrayDeque<Push> mail = new ArrayDeque<>();

	@Override public boolean isInvulnerableTo(ServerWorld w, DamageSource s) { return isRemoved() || !fighting && !s.isIn(DamageTypeTags.BYPASSES_INVULNERABILITY); }
	@Override public boolean isControlledByPlayer() { return false; }

	/** Shows the outer layer of its skin. */
	void dressed() { getDataTracker().set(PLAYER_MODE_CUSTOMIZATION_ID, (byte) 127); }

	void against(ServerPlayerEntity p) { foe = p; }

	// ------------------------------------------------------------------ the body

	int now;
	/** Ticks since it was last hurt by the other one, and how much that took. */
	int sinceHurt = 999;
	float lastHurt;
	/** Hits taken without giving one back. */
	int comboed;
	private float hpBefore = 20;
	float fwd, side;
	boolean sprint, jump;

	@Override
	public void tick() {
		now++;
		if (timeUntilRegen > 0) timeUntilRegen--;
		interactionManager.update();
		sinceHurt++;
		float hp = health();
		boolean knocked = false;
		while (!mail.isEmpty() && mail.peek().at <= now) {
			setVelocity(mail.poll().v);
			knocked = true;
		}
		if (hp < hpBefore - 0.2f) { sinceHurt = 0; lastHurt = hpBefore - hp; comboed++; }
		hpBefore = hp;
		fwd = side = 0;
		sprint = jump = false;
		if (isAlive()) {
			setJumping(false);
			if (fighting && foe != null && foe.isAlive() && !foe.isSpectator() && foe.getEntityWorld() == getEntityWorld()) {
				watch();
				brain.think(knocked);
				steer();
			} else { if (isUsingItem()) stopUsingItem(); }
			// eating, blocking and drawing a bow slow it down like everybody
			float slow = isUsingItem() ? 0.2f : 1;
			forwardSpeed = fwd * slow;
			sidewaysSpeed = side * slow;
			setSprinting(sprint && fwd > 0.7f && slow == 1 && !horizontalCollision && getHungerManager().getFoodLevel() > 6);
			setJumping(jump || isTouchingWater());
		}
		double y = getY(), x = getX(), z = getZ();
		playerTick();
		if (isAlive()) handleFall(getX() - x, getY() - y, getZ() - z, isOnGround());
	}

	private int stuck;
	private Vec3d stuckAt = Vec3d.ZERO;

	/** Keeps it inside the arena and gets it over steps and around things. */
	private void steer() {
		if (fwd == 0 && side == 0) return;
		double yaw = Math.toRadians(getYaw()), dx = -Math.sin(yaw) * fwd + Math.cos(yaw) * side, dz = Math.cos(yaw) * fwd + Math.sin(yaw) * side;
		double[] c = Training.middle();
		double ox = getX() - c[0], oz = getZ() - c[1], out = Math.hypot(ox, oz);
		boolean after = dx * (foe.getX() - getX()) + dz * (foe.getZ() - getZ()) > 0.2; // you may stand at the edge: then it goes there too
		if (out > c[2] - 4 && !after && (dx * ox + dz * oz) > 0) {
			// along the edge instead of out of it
			Vec3d in = new Vec3d(-ox, 0, -oz).normalize(), right = new Vec3d(Math.cos(yaw), 0, Math.sin(yaw)), front = new Vec3d(-Math.sin(yaw), 0, Math.cos(yaw));
			side = in.dotProduct(right) >= 0 ? 1 : -1;
			if (in.dotProduct(front) < 0) { if (fwd > 0) { fwd = 0; } } else fwd = Math.max(0, fwd);
		}
		if (horizontalCollision && isOnGround()) jump = true;
		if (now % 12 == 0) {
			if (isOnGround() && getEntityPos().squaredDistanceTo(stuckAt) < 0.2 && horizontalCollision) stuck = 14;
			stuckAt = getEntityPos();
		}
		if (stuck > 0) { stuck--; side = (getId() & 1) == 0 ? 1 : -1; jump = true; }
	}

	float health() { return getHealth() + getAbsorptionAmount(); }
	float foeHealth() { return foe.getHealth() + foe.getAbsorptionAmount(); }

	// ------------------------------------------------------------------ the eyes

	/** You, as you were at one moment. swung = ticks since your last swing. */
	record Look(Vec3d pos, Vec3d vel, boolean ground, boolean block, boolean use, int swung, ItemStack main, boolean glide) {}
	private static final int KEEP = 48;
	private final Look[] looks = new Look[KEEP];
	private final Vec3d[] mine = new Vec3d[KEEP];
	private int foeSwung = 99, lastSwingTicks = 9;
	private boolean lastSwinging;
	/** Since when it can see you. */
	int seenFor;

	private void watch() {
		int st = foe.handSwingTicks;
		if (foe.handSwinging && (!lastSwinging || st < lastSwingTicks)) foeSwung = 0; else foeSwung++;
		lastSwinging = foe.handSwinging;
		lastSwingTicks = st;
		Look before = looks[Math.floorMod(now - 1, KEEP)];
		Vec3d p = foe.getEntityPos(), v = before == null ? Vec3d.ZERO : p.subtract(before.pos);
		if (v.lengthSquared() > 9) v = Vec3d.ZERO; // a teleport isn't a speed
		looks[Math.floorMod(now, KEEP)] = new Look(p, v, foe.isOnGround(), foe.isBlocking(), foe.isUsingItem(), foeSwung, foe.getMainHandStack(), foe.isGliding());
		mine[Math.floorMod(now, KEEP)] = getEntityPos();
		seenFor = canSee(foe) ? seenFor + 1 : 0;
	}

	/** How you looked that many ticks ago (plus its connection delay). */
	Look seen(int ago) {
		for (int a = Math.min(KEEP - 1, ago + ping); a >= 0; a--) { Look l = looks[Math.floorMod(now - a, KEEP)]; if (l != null) return l; }
		return new Look(foe.getEntityPos(), Vec3d.ZERO, true, false, false, 99, ItemStack.EMPTY, false);
	}
	/** How you look to somebody with these reactions. */
	Look noticed() { return seen(sk.react); }

	/** Where it thinks you are now: an older look carried forward, the better the more exactly. */
	Vec3d guess(int ahead) {
		Look l = seen(sk.lag);
		double k = (sk.lag + ping + ahead) * sk.at(0.15f, 0.4f, 0.65f, 0.85f, 1);
		return l.pos.add(l.vel.x * k, l.ground || Math.abs(l.vel.y) < 0.05 ? 0 : l.vel.y * Math.min(k, 3), l.vel.z * k);
	}

	double flat() { return Math.hypot(foe.getX() - getX(), foe.getZ() - getZ()); }
	double dist() { return Math.sqrt(squaredDistanceTo(foe)); }

	// ------------------------------------------------------------------ the aim

	private float driftYaw, driftPitch;
	/** Worse when it panics or gets careless. */
	float shake = 1;

	void aim(Vec3d at, float steady) {
		driftYaw += -driftYaw * 0.12f + (float) r.nextGaussian() * sk.err * 0.45f;
		driftPitch += -driftPitch * 0.12f + (float) r.nextGaussian() * sk.err * 0.27f;
		Vec3d d = at.subtract(getEyePos());
		turn(yawTo(d) + driftYaw * steady * shake, pitchTo(d) + driftPitch * steady * shake);
	}
	static float yawTo(Vec3d d) { return (float) Math.toDegrees(Math.atan2(-d.x, d.z)); }
	static float pitchTo(Vec3d d) { return (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z))); }

	void turn(float yaw, float pitch) {
		float dy = MathHelper.wrapDegrees(yaw - getYaw()), dp = pitch - getPitch();
		float sy = Math.abs(dy) < 0.8f ? dy : dy * sk.gain, sp = Math.abs(dp) < 0.8f ? dp : dp * sk.gain;
		setYaw(getYaw() + MathHelper.clamp(sy, -sk.turn, sk.turn));
		setPitch(MathHelper.clamp(getPitch() + MathHelper.clamp(sp, -sk.turn, sk.turn), -90, 90));
		setHeadYaw(getYaw());
	}

	/** Turns to a point; true once the crosshair is there. */
	boolean face(Vec3d at, float tolerance) {
		aim(at, 0.3f);
		Vec3d d = at.subtract(getEyePos()).normalize();
		return getRotationVector().dotProduct(d) > Math.cos(Math.toRadians(tolerance));
	}
	boolean face(float yaw, float pitch, float tolerance) {
		turn(yaw, pitch);
		return Math.abs(getPitch() - pitch) < tolerance && (Math.abs(pitch) > 80 || Math.abs(MathHelper.wrapDegrees(yaw - getYaw())) < tolerance);
	}

	/** At your chest, where it thinks you are. */
	void aimAtFoe() { aim(guess(0).add(0, sk.v < 1.5f ? 1.2 : 1.05, 0), 1); }

	/** Your screen shows others a little in the past. It only hits you from where you saw it stand. */
	private Vec3d shown() { Vec3d v = mine[Math.floorMod(now - Math.min(KEEP - 1, 3 + ping / 2), KEEP)]; return v == null ? getEntityPos() : v; }

	/** In reach both for the game and on your screen. */
	boolean reaches(Entity e, double reach) {
		Box b = e.getBoundingBox();
		return b.squaredMagnitude(getEyePos()) <= reach * reach && b.squaredMagnitude(shown().add(0, getStandingEyeHeight(), 0)) <= (reach + 0.12) * (reach + 0.12);
	}
	/** The crosshair is on it and nothing is in between. */
	boolean aimed(Entity e, double reach) {
		Vec3d a = getEyePos();
		Box box = e.getBoundingBox();
		if (!box.contains(a) && box.raycast(a, a.add(getRotationVector().multiply(reach + 0.4))).isEmpty()) return false;
		return canSee(e);
	}

	// ------------------------------------------------------------------ the hands

	int slot(Item i) { for (int k = 0; k < 36; k++) if (getInventory().getStack(k).isOf(i)) return k; return -1; }
	int count(Item i) { int n = 0; for (int k = 0; k < 36; k++) if (getInventory().getStack(k).isOf(i)) n += getInventory().getStack(k).getCount(); return n; }
	int sword() { for (int k = 0; k < 9; k++) if (getInventory().getStack(k).isIn(ItemTags.SWORDS)) return k; return 0; }
	int axe() { for (int k = 0; k < 9; k++) if (getInventory().getStack(k).isIn(ItemTags.AXES)) return k; return -1; }

	/** Puts something in the hand; from the backpack it swaps into slot 9 first. */
	boolean hold(int k) {
		if (k < 0) return false;
		if (k > 8) { ItemStack a = getInventory().getStack(k), b = getInventory().getStack(8); getInventory().setStack(8, a); getInventory().setStack(k, b); k = 8; }
		if (getInventory().getSelectedSlot() != k) { if (isUsingItem() && getActiveHand() == Hand.MAIN_HAND) stopUsingItem(); getInventory().setSelectedSlot(k); }
		return true;
	}
	boolean hold(Item i) { return getMainHandStack().isOf(i) || hold(slot(i)); }

	float charge() { return getAttackCooldownProgress(0.5f); }

	void hit(Entity e) {
		boolean players = e == foe, crit = charge() > 0.9f && fallDistance > 0 && !isOnGround() && !isSprinting();
		attack(e);
		swingHand(Hand.MAIN_HAND, true);
		if (players) { hits++; swings++; comboed = 0; if (crit) crits++; }
	}
	/** A click into the air: the swing is gone. */
	void miss() {
		swingHand(Hand.MAIN_HAND, true);
		resetTicksSinceLastAttack();
		swings++;
	}

	boolean use(Hand h) {
		boolean ok = interactionManager.interactItem(this, getEntityWorld(), getStackInHand(h), h).isAccepted();
		if (ok && !isUsingItem()) swingHand(h, true);
		return ok;
	}
	boolean throwIt(Item i) { return hold(i) && !getItemCooldownManager().isCoolingDown(getMainHandStack()) && use(Hand.MAIN_HAND); }

	// ------------------------------------------------------------------ blocks

	/** The point on a block it could click from here, or null. */
	Vec3d click(BlockPos p, double reach) {
		Vec3d eye = getEyePos(), best = null;
		double bd = reach * reach;
		var shape = getEntityWorld().getBlockState(p).getOutlineShape(getEntityWorld(), p);
		if (shape.isEmpty()) return null;
		Box o = shape.getBoundingBox().offset(p);
		Vec3d c = o.getCenter();
		for (Direction d : Direction.values()) {
			Vec3d q = c.add(d.getOffsetX() * o.getLengthX() * 0.499, d.getOffsetY() * o.getLengthY() * 0.499, d.getOffsetZ() * o.getLengthZ() * 0.499);
			if (eye.subtract(q).dotProduct(Vec3d.of(d.getVector())) <= 0) continue; // the far side
			double e = q.squaredDistanceTo(eye) - (d == Direction.UP ? 0.5 : 0);
			if (e >= bd) continue;
			BlockHitResult h = look(q);
			if (h != null && h.getBlockPos().equals(p)) { bd = e; best = q; }
		}
		return best;
	}
	private BlockHitResult look(Vec3d q) {
		Vec3d eye = getEyePos();
		BlockHitResult h = getEntityWorld().raycast(new RaycastContext(eye, eye.add(q.subtract(eye).multiply(1.02)), RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, this));
		return h.getType() == HitResult.Type.BLOCK ? h : null;
	}

	/** Uses what it holds on a block: false while still turning there. sneak = place against it instead of using it. */
	boolean clickBlock(BlockPos p, float tolerance) {
		Vec3d q = click(p, 4.5);
		if (q == null) return false;
		if (!face(q, tolerance)) return false;
		BlockHitResult h = look(q);
		if (h == null) return false;
		interactionManager.interactBlock(this, getEntityWorld(), getMainHandStack(), Hand.MAIN_HAND, h);
		swingHand(Hand.MAIN_HAND, true);
		return true;
	}

	/** A face of a neighbour to put a block at p against, as {neighbour, point}, or null. */
	private Object[] against(BlockPos p) {
		Vec3d eye = getEyePos();
		Object[] best = null;
		double bd = 4.5 * 4.5;
		for (Direction d : Direction.values()) {
			BlockPos n = p.offset(d);
			if (!getEntityWorld().getBlockState(n).isSolidBlock(getEntityWorld(), n)) continue;
			Direction f = d.getOpposite();
			Vec3d q = Vec3d.ofCenter(n).add(f.getOffsetX() * 0.499, f.getOffsetY() * 0.499, f.getOffsetZ() * 0.499);
			if (eye.subtract(q).dotProduct(Vec3d.of(f.getVector())) <= 0) continue;
			double e = q.squaredDistanceTo(eye);
			if (e >= bd) continue;
			BlockHitResult h = look(q);
			if (h != null && h.getBlockPos().equals(n) && h.getSide() == f) { bd = e; best = new Object[]{n, q}; }
		}
		return best;
	}
	boolean canPlace(BlockPos p) { return free(p) && against(p) != null; }
	boolean free(BlockPos p) { return getEntityWorld().getBlockState(p).isReplaceable() && getEntityWorld().getOtherEntities(null, new Box(p), e -> !(e instanceof net.minecraft.entity.ItemEntity) && !(e instanceof net.minecraft.entity.projectile.ProjectileEntity)).isEmpty(); }

	/** Puts the block it holds at p: false while still turning there. */
	boolean place(BlockPos p, float tolerance) {
		Object[] a = against(p);
		if (a == null || !face((Vec3d) a[1], tolerance)) return false;
		BlockHitResult h = look((Vec3d) a[1]);
		if (h == null) return false;
		boolean used = !getEntityWorld().getBlockState(h.getBlockPos()).isOf(net.minecraft.block.Blocks.RESPAWN_ANCHOR);
		if (used) interactionManager.interactBlock(this, getEntityWorld(), getMainHandStack(), Hand.MAIN_HAND, h);
		swingHand(Hand.MAIN_HAND, true);
		return true;
	}

	// ------------------------------------------------------------------ staying alive

	private int totemWait, eating, eatWait, pearlWait = 60;

	void totem() {
		if (getOffHandStack().isOf(Items.TOTEM_OF_UNDYING)) { totemWait = 0; return; }
		int k = slot(Items.TOTEM_OF_UNDYING);
		if (k < 0 || ++totemWait < sk.totem) return;
		ItemStack off = getOffHandStack();
		equipStack(EquipmentSlot.OFFHAND, getInventory().getStack(k));
		getInventory().setStack(k, off);
		totemWait = 0;
	}

	boolean eating() { return eating > 0; }

	/** Eats when it should; true while it chews. below = the health at which it wants to. */
	boolean eat(float below) {
		if (eatWait > 0) eatWait--;
		if (eating > 0) {
			if (!isUsingItem() || --eating == 0) { eating = 0; if (isUsingItem()) stopUsingItem(); eatWait = 25; return false; }
			aimAtFoe();
			fwd = dist() < 9 ? -1 : 0;
			side = (now / 14 & 1) == 0 ? 1 : -1;
			return true;
		}
		if (health() >= below || eatWait > 0 || isUsingItem() || slot(Items.GOLDEN_APPLE) < 0) return false;
		hold(Items.GOLDEN_APPLE);
		setCurrentHand(Hand.MAIN_HAND);
		eating = 36;
		return true;
	}

	boolean pearlReady() { return pearlWait <= 0 && slot(Items.ENDER_PEARL) >= 0 && !getItemCooldownManager().isCoolingDown(Items.ENDER_PEARL.getDefaultStack()); }
	void tickPearl() { if (pearlWait > 0) pearlWait--; }

	/** Throws a pearl that lands about there. False while still turning. */
	boolean pearlTo(Vec3d at) {
		float[] a = throwAt(at, 1.5, 0.03);
		if (!hold(Items.ENDER_PEARL)) return false;
		if (!face(a[0], a[1], sk.at(9, 7, 5, 3, 2))) return false;
		if (!use(Hand.MAIN_HAND)) return false;
		pearlWait = 90 + r.nextInt(80);
		return true;
	}

	/** The bow or crossbow points where it should. */
	boolean aimedFar;
	/** Leads and lifts the shot. speed = blocks per tick. */
	void shootAt(Vec3d at, double speed) {
		double t = Math.sqrt(squaredDistanceTo(at)) / speed;
		Vec3d v = seen(sk.lag).vel;
		double k = t * sk.at(0, 0.3f, 0.6f, 0.9f, 1);
		Vec3d q = at.add(v.x * k, 1.0, v.z * k);
		float[] a = throwAt(q, speed, 0.05);
		driftYaw += -driftYaw * 0.1f + (float) r.nextGaussian() * sk.err * 0.18f;
		driftPitch += -driftPitch * 0.1f + (float) r.nextGaussian() * sk.err * 0.12f;
		turn(a[0] + driftYaw, a[1] + driftPitch);
		aimedFar = Math.abs(MathHelper.wrapDegrees(a[0] - getYaw())) < sk.at(12, 7, 4, 2.5f, 1.5f) && Math.abs(a[1] - getPitch()) < sk.at(8, 5, 3, 2, 1.2f) && seenFor > 0;
	}

	/** Yaw and pitch to throw or shoot something (speed and fall per tick) so that it comes down at a point. */
	float[] throwAt(Vec3d at, double speed, double gravity) {
		Vec3d d = at.subtract(getEyePos());
		double flat = Math.hypot(d.x, d.z);
		float best = pitchTo(d);
		double bd = 1e9;
		for (float p = 60; p >= -52; p -= 1.5f) {
			double vx = Math.cos(Math.toRadians(p)) * speed, vy = -Math.sin(Math.toRadians(p)) * speed, x = 0, y = 0;
			for (int t = 0; t < 90; t++) {
				double nx = x + vx, ny = y + vy;
				if (nx >= flat) { double k = (flat - x) / Math.max(1e-6, vx), e = Math.abs(y + vy * k - d.y); if (e < bd) { bd = e; best = p; } break; }
				x = nx; y = ny;
				vx *= 0.99; vy = vy * 0.99 - gravity;
				if (y < d.y - 30) break;
			}
		}
		return new float[]{yawTo(d), best};
	}
}
