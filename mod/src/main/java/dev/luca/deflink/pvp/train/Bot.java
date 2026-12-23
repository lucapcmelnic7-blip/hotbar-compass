package dev.luca.deflink.pvp.train;

import com.mojang.authlib.GameProfile;
import io.netty.channel.ChannelFutureListener;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.decoration.EndCrystalEntity;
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
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.Random;

/**
 * The training partner: a real player as far as the game is concerned (same speed, reach, cooldowns, totems and
 * knockback), steered by code. It only does what a person could do with keys and a mouse, and at lower levels it does
 * that late and imprecisely.
 */
public final class Bot extends FakePlayer {
	/** How good it is, 1 (new to this) to 5 (hardly human). */
	private static final float[] TURN = {10, 16, 24, 38, 70}, NOISE = {11, 7, 4, 2.2f, 1}, CRIT = {0, 0.25f, 0.5f, 0.5f, 0.3f}, TAP = {0, 0.2f, 0.5f, 0.85f, 1}, REACH = {2.5f, 2.7f, 2.85f, 2.95f, 3};
	private static final int[] LATE = {8, 5, 3, 1, 0}, TOTEM = {45, 28, 16, 8, 4}, CRYSTAL = {18, 12, 8, 5, 3}, REACT = {9, 6, 4, 2, 1};

	private final Random r = new Random();
	private final int lv;
	private final Style style;
	private Vec3d push;
	/** Set by the training: stands still until the round starts. */
	boolean fighting;
	private ServerPlayerEntity foe;

	private float noiseYaw, noisePitch;
	private int strafe = 1, strafeFor, wait, tap, totemWait, eating, seen, shieldFor, shieldOff, crystalWait, mace, pearlWait, hitWait;
	private boolean wantCrit;

	Bot(ServerWorld w, GameProfile p, Style style, int level) {
		super(w, p);
		this.lv = Math.max(1, Math.min(5, level)) - 1;
		this.style = style;
		this.networkHandler = new Line(this);
	}

	/** Knockback is told to players as a message; this one reads its own mail. */
	private static final class Line extends ServerPlayNetworkHandler implements net.fabricmc.fabric.impl.networking.UntrackedNetworkHandler {
		private final Bot bot;
		Line(Bot b) {
			super(b.getEntityWorld().getServer(), new ClientConnection(NetworkSide.SERVERBOUND), b, ConnectedClientData.createDefault(b.getGameProfile(), false));
			bot = b;
		}
		@Override public void send(Packet<?> p, ChannelFutureListener c) { if (p instanceof EntityVelocityUpdateS2CPacket v && v.getEntityId() == bot.getId()) bot.push = v.getVelocity(); }
		@Override public boolean isConnectionOpen() { return true; }
	}

	@Override public boolean isInvulnerableTo(ServerWorld w, DamageSource s) { return isRemoved() || !fighting && !s.isIn(DamageTypeTags.BYPASSES_INVULNERABILITY); }
	@Override public boolean isControlledByPlayer() { return false; }

	void against(ServerPlayerEntity p) { foe = p; }

	@Override
	public void tick() {
		if (timeUntilRegen > 0) timeUntilRegen--;
		interactionManager.update();
		if (push != null) { setVelocity(push); push = null; }
		if (isAlive()) {
			forwardSpeed = sidewaysSpeed = 0;
			setJumping(false);
			if (fighting && foe != null && foe.isAlive() && !foe.isSpectator() && foe.getEntityWorld() == getEntityWorld()) think();
			else { setSprinting(false); if (isUsingItem()) stopUsingItem(); }
		}
		double y = getY(), x = getX(), z = getZ();
		playerTick();
		if (isAlive()) handleFall(getX() - x, getY() - y, getZ() - z, isOnGround());
	}

	// ------------------------------------------------------------------ hands

	private int slot(Item i) { for (int k = 0; k < 36; k++) if (getInventory().getStack(k).isOf(i)) return k; return -1; }
	private int weapon(boolean axe) {
		for (int k = 0; k < 9; k++) { ItemStack s = getInventory().getStack(k); if (axe ? s.isIn(ItemTags.AXES) : s.isIn(ItemTags.SWORDS)) return k; }
		return axe ? weapon(false) : 0;
	}
	/** Puts something in the hand; from the backpack it swaps into slot 9 first. */
	private boolean hold(int k) {
		if (k < 0) return false;
		if (k > 8) { ItemStack a = getInventory().getStack(k), b = getInventory().getStack(8); getInventory().setStack(8, a); getInventory().setStack(k, b); k = 8; }
		if (getInventory().getSelectedSlot() != k) { getInventory().setSelectedSlot(k); }
		return true;
	}
	private boolean hold(Item i) { return hold(slot(i)); }

	private void hit(Entity e) {
		attack(e);
		swingHand(Hand.MAIN_HAND, true);
	}

	// ------------------------------------------------------------------ head

	private void look(Vec3d at, float speed) {
		Vec3d d = at.subtract(getEyePos());
		float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z)), pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
		if (age % 7 == 0) { noiseYaw = (float) r.nextGaussian() * NOISE[lv]; noisePitch = (float) r.nextGaussian() * NOISE[lv] * 0.6f; }
		turn(yaw + noiseYaw, pitch + noisePitch, speed);
	}
	private void turn(float yaw, float pitch, float speed) {
		float dy = MathHelper.wrapDegrees(yaw - getYaw()), dp = pitch - getPitch();
		setYaw(getYaw() + MathHelper.clamp(dy, -speed, speed));
		setPitch(MathHelper.clamp(getPitch() + MathHelper.clamp(dp, -speed, speed), -90, 90));
		setHeadYaw(getYaw());
	}

	/** The crosshair is on it and nothing is in between. */
	private boolean aimed(Entity e, double reach) {
		Vec3d a = getEyePos(), b = a.add(getRotationVector().multiply(reach));
		Box box = e.getBoundingBox().expand(0.05);
		if (!box.contains(a) && box.raycast(a, b).isEmpty()) return false;
		return canSee(e);
	}

	// ------------------------------------------------------------------ the fight

	private void think() {
		double dist = Math.sqrt(squaredDistanceTo(foe)), flat = Math.hypot(foe.getX() - getX(), foe.getZ() - getZ());
		if (wait > 0) wait--; if (tap > 0) tap--; if (shieldOff > 0) shieldOff--; if (crystalWait > 0) crystalWait--; if (pearlWait > 0) pearlWait--; if (hitWait > 0) hitWait--; if (mace > 0) mace--;
		seen = canSee(foe) ? seen + 1 : 0;
		totem();
		if (eat(dist)) return;
		boolean free = true;
		if (style == Style.CRYSTALS && crystals(dist)) free = false;
		if (style == Style.MACE && smash(dist, flat)) free = false;
		if (free) pearl(dist);
		walk(flat, dist);
		if (!free) return;
		if (style == Style.AXE) shield(dist);
		if (isUsingItem()) return;
		// look where they'll be, not where they are
		Vec3d v = foe.getEntityPos().subtract(foe.lastX, foe.lastY, foe.lastZ).multiply(0.4);
		look(foe.getEyePos().add(v.x, -0.35, v.z), TURN[lv]);
		sword(dist);
	}

	private void walk(double flat, double dist) {
		boolean close = flat < (style == Style.CRYSTALS ? 2.8 : 1.6 + (4 - lv) * 0.12);
		forwardSpeed = close ? tap > 0 || lv >= 2 && flat < 1.2 ? -0.6f : 0 : 1;
		if (--strafeFor <= 0) { strafeFor = 8 + r.nextInt(lv > 2 ? 22 : 40); strafe = r.nextInt(lv == 0 ? 4 : 8) == 0 ? 0 : strafe == 0 ? r.nextBoolean() ? 1 : -1 : -strafe; }
		sidewaysSpeed = flat < 5 ? strafe * (lv == 0 ? 0.4f : 0.9f) : 0;
		// good fighters step out of reach while their swing charges, and come back in with it ready
		if (lv >= 3 && (style == Style.SWORD || style == Style.CARTS) && flat < 5) {
			float c = getAttackCooldownProgress(0);
			if (c < (lv == 4 ? 0.52f : 0.5f)) forwardSpeed = flat < (3.2) ? -1 : 0;
			else if (flat > 1.2) forwardSpeed = 1;
			tap = 0;
		}
		if (tap > 0 && forwardSpeed > 0) forwardSpeed = 0; // lets go of W for a moment: the next hit knocks back again
		setSprinting(forwardSpeed > 0.8f && tap == 0 && !(wantCrit && !isOnGround()) && getHungerManager().getFoodLevel() > 6);
		if (horizontalCollision && isOnGround() || isTouchingWater()) setJumping(true);
		if (flat > 7 && isOnGround() && isSprinting() && lv > 1) setJumping(true); // sprint-jumps to catch up
	}

	private void sword(double dist) {
		boolean axe = style == Style.AXE && (foe.isBlocking() || lv > 1 && getHealth() > 8);
		if (seen < REACT[lv]) return;
		hold(weapon(axe));
		float charge = getAttackCooldownProgress(0.5f);
		double reach = REACH[lv];
		// jump so the hit lands while falling
		if (isOnGround() && charge > 0.45f && dist < 3.8 && hitWait == 0 && !wantCrit && r.nextFloat() < (style == Style.AXE ? lv * 0.25f : CRIT[lv]) * 0.35f) { wantCrit = true; setJumping(true); return; }
		if (wantCrit && isOnGround() && getVelocity().y <= 0 && charge > 0.99f && r.nextInt(3) == 0) wantCrit = false;
		if (hitWait > 0 || charge < (lv == 0 ? 0.55f : lv == 1 ? 0.8f : 0.94f) || !aimed(foe, reach)) return;
		if (wantCrit && !isOnGround() && getVelocity().y > -0.08) return; // still going up
		if (wantCrit) setSprinting(false);
		hit(foe);
		wantCrit = false;
		hitWait = LATE[lv] == 0 ? 0 : r.nextInt(LATE[lv] + 1);
		if (r.nextFloat() < TAP[lv]) tap = 2 + r.nextInt(2);
	}

	/** Shield up while waiting for the own swing, down in time to hit. */
	private void shield(double dist) {
		boolean has = getOffHandStack().isOf(Items.SHIELD) && !getItemCooldownManager().isCoolingDown(getOffHandStack());
		if (isBlocking() || isUsingItem()) {
			if (--shieldFor <= 0 || !has || dist > 6) { stopUsingItem(); shieldOff = 14 + r.nextInt(16); }
			else look(foe.getEyePos(), TURN[lv]);
			return;
		}
		if (has && lv > 0 && shieldOff == 0 && dist < 4.5 && getAttackCooldownProgress(0) < 0.5f && r.nextInt(Math.max(2, 5 - lv)) == 0) { setCurrentHand(Hand.OFF_HAND); shieldFor = 8 + r.nextInt(12); }
	}

	private void totem() {
		if (style == Style.AXE) return;
		if (getOffHandStack().isOf(Items.TOTEM_OF_UNDYING)) { totemWait = 0; return; }
		int k = slot(Items.TOTEM_OF_UNDYING);
		if (k < 0) return;
		if (++totemWait < TOTEM[lv]) return;
		ItemStack off = getOffHandStack();
		equipStack(EquipmentSlot.OFFHAND, getInventory().getStack(k));
		getInventory().setStack(k, off);
		totemWait = 0;
	}

	private boolean eat(double dist) {
		if (eating > 0) {
			if (!isUsingItem() || --eating == 0) { eating = 0; if (isUsingItem()) stopUsingItem(); wait = 30; return false; }
			// backs off while chewing
			look(foe.getEyePos(), TURN[lv]);
			forwardSpeed = dist < 9 ? -1 : 0;
			sidewaysSpeed = strafe;
			return true;
		}
		float hp = getHealth() + getAbsorptionAmount();
		boolean hurt = hp < (lv < 2 ? 7 : 11) && (dist > 4 || hp < 6 || lv < 2);
		if (!hurt && getHungerManager().getFoodLevel() > 8 || wait > 0 || isUsingItem()) return false;
		if (!hold(Items.GOLDEN_APPLE)) return false;
		setCurrentHand(Hand.MAIN_HAND);
		eating = 36;
		return true;
	}

	private void pearl(double dist) {
		if (pearlWait > 0 || dist < 13 || lv < 1 || slot(Items.ENDER_PEARL) < 0 || seen < 10) return;
		// a thrown pearl drops 0.03 a tick at 1.5 blocks a tick
		double d = Math.min(dist - 1.5, 40), up = Math.toDegrees(0.5 * Math.asin(Math.min(1, 0.03 * d / (1.5 * 1.5))));
		Vec3d v = foe.getEntityPos().subtract(getEntityPos());
		setYaw((float) Math.toDegrees(Math.atan2(-v.x, v.z)));
		setHeadYaw(getYaw());
		setPitch((float) (-up - Math.toDegrees(Math.atan2(v.y - 1, d))));
		hold(Items.ENDER_PEARL);
		interactionManager.interactItem(this, getEntityWorld(), getMainHandStack(), Hand.MAIN_HAND);
		swingHand(Hand.MAIN_HAND, true);
		pearlWait = 140;
	}

	// ------------------------------------------------------------------ mace

	/** Wind charge under the feet, up, then down with the mace. */
	private boolean smash(double dist, double flat) {
		if (!isOnGround() && (mace > 0 || fallDistance > 2)) {
			// in the air: steer over them
			look(foe.getEyePos(), 90);
			Vec3d d = foe.getEntityPos().subtract(getEntityPos());
			forwardSpeed = flat > 0.7 ? 1 : 0;
			setSprinting(flat > 2);
			if (getVelocity().y < 0) {
				hold(Items.MACE);
				if (fallDistance > 1.6 && d.length() < 4.2 && getEyePos().distanceTo(foe.getBoundingBox().getCenter()) < REACH[lv] + 0.8 && canSee(foe) && r.nextFloat() < 0.35f + lv * 0.16f) { look(foe.getBoundingBox().getCenter(), 180); hit(foe); mace = 0; hitWait = 6; }
			}
			return true;
		}
		if (!isOnGround() || mace > 0 || dist > 9 || slot(Items.WIND_CHARGE) < 0 || getItemCooldownManager().isCoolingDown(Items.WIND_CHARGE.getDefaultStack()) || r.nextInt(26 - lv * 4) != 0) return false;
		hold(Items.WIND_CHARGE);
		setPitch(90);
		jump();
		interactionManager.interactItem(this, getEntityWorld(), getMainHandStack(), Hand.MAIN_HAND);
		swingHand(Hand.MAIN_HAND, true);
		mace = 60;
		return true;
	}

	// ------------------------------------------------------------------ crystals

	private boolean crystals(double dist) {
		if (dist > 8 || crystalWait > 0 || seen < REACT[lv]) return false;
		ServerWorld w = getEntityWorld();
		float hp = getHealth() + getAbsorptionAmount();
		boolean brave = getOffHandStack().isOf(Items.TOTEM_OF_UNDYING) || hp > 14;
		// blow up what stands well: closer to them than to me
		EndCrystalEntity best = null;
		double score = 0.4;
		for (EndCrystalEntity c : w.getEntitiesByClass(EndCrystalEntity.class, getBoundingBox().expand(6), Entity::isAlive)) {
			double mine = Math.sqrt(squaredDistanceTo(c)), theirs = Math.sqrt(foe.squaredDistanceTo(c));
			if (theirs > 5.5 || getEyePos().distanceTo(c.getEntityPos().add(0, 1, 0)) > 4.3) continue;
			double s = 6 - theirs - (brave ? 0.4 : 1) * Math.max(0, 6 - mine) + (c.getY() <= foe.getY() + 0.1 ? 0.4 : 0) + (brave ? 1.5 : 0);
			if (s > score) { score = s; best = c; }
		}
		if (best != null) {
			look(best.getEntityPos().add(0, 0.8, 0), 180);
			hit(best);
			crystalWait = CRYSTAL[lv] / 2 + r.nextInt(3);
			return true;
		}
		// a spot next to them
		BlockPos f = foe.getBlockPos(), base = null, floor = null;
		double bs = -99, fs = -99;
		for (int y = -2; y <= 1; y++) for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
			BlockPos p = f.add(x, y - 1, z);
			if (getEyePos().distanceTo(Vec3d.ofCenter(p).add(0, 0.5, 0)) > 4.4) continue;
			double theirs = Math.sqrt(foe.squaredDistanceTo(Vec3d.ofBottomCenter(p.up()))), mine = Math.sqrt(squaredDistanceTo(Vec3d.ofBottomCenter(p.up()))), s = -theirs + mine * (brave ? 0.35 : 0.8);
			boolean clear = w.isAir(p.up()) && w.isAir(p.up(2)) && w.getOtherEntities(null, new Box(p.up()).stretch(0, 1, 0)).isEmpty();
			if (!clear) continue;
			var st = w.getBlockState(p);
			if (st.isOf(net.minecraft.block.Blocks.OBSIDIAN) || st.isOf(net.minecraft.block.Blocks.BEDROCK)) { if (s > bs) { bs = s; base = p; } }
			else if (y == 0 && st.isFullCube(w, p) && w.isAir(p.up(3)) && s > fs) { fs = s; floor = p; }
		}
		if (base != null && bs > -3.2 && hold(Items.END_CRYSTAL)) { use(base); crystalWait = Math.max(1, CRYSTAL[lv] / 2 + r.nextInt(2)); return true; }
		if (floor != null && hold(Items.OBSIDIAN)) { use(floor); crystalWait = Math.max(1, CRYSTAL[lv] / 2 + r.nextInt(3)); return true; }
		return false;
	}

	private void use(BlockPos p) {
		Vec3d top = Vec3d.ofCenter(p).add(0, 0.5, 0);
		look(top, 180);
		interactionManager.interactBlock(this, getEntityWorld(), getMainHandStack(), Hand.MAIN_HAND, new BlockHitResult(top, Direction.UP, p, false));
		swingHand(Hand.MAIN_HAND, true);
	}

}
