package dev.nullbook;

import net.minecraft.particle.DustColorTransitionParticleEffect;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

/** The look of Null: motes circling the book, a burst when it opens, storms before a wormhole, and every wormhole a slow vortex. */
public final class NullFx {
	private NullFx() {}

	private static final DustParticleEffect VOID = new DustParticleEffect(0x6A1BB5, 0.9f);
	private static final DustParticleEffect PALE = new DustParticleEffect(0xD9B8FF, 0.6f);
	private static final DustColorTransitionParticleEffect FADE = new DustColorTransitionParticleEffect(0xB35CFF, 0x14001F, 1.1f);

	public static void tick(MinecraftServer server) {
		int t = server.getTicks();
		if (t % 2 == 0) for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) held(p, t);
		if (t % 3 == 0) portals(server, t);
	}

	/** Holding the book: two motes orbit the hand that holds it, and now and then a glyph drifts off the pages. */
	private static void held(ServerPlayerEntity p, int t) {
		Hand hand = NullBookMod.isBook(p.getMainHandStack()) ? Hand.MAIN_HAND : NullBookMod.isBook(p.getOffHandStack()) ? Hand.OFF_HAND : null;
		if (hand == null || p.isSpectator() || p.isInvisible()) return;
		ServerWorld w = p.getEntityWorld();
		double yaw = Math.toRadians(p.getBodyYaw());
		double side = (hand == Hand.MAIN_HAND) == (p.getMainArm() == net.minecraft.util.Arm.RIGHT) ? -1 : 1;
		// roughly where the hand is
		double hx = p.getX() + Math.cos(yaw) * 0.38 * side - Math.sin(yaw) * 0.25;
		double hz = p.getZ() + Math.sin(yaw) * 0.38 * side + Math.cos(yaw) * 0.25;
		double hy = p.getY() + (p.isInSneakingPose() ? 0.65 : 0.85);
		for (int k = 0; k < 2; k++) {
			double a = t * 0.21 + k * Math.PI;
			double r = 0.32 + 0.05 * Math.sin(t * 0.13 + k);
			w.spawnParticles(k == 0 ? VOID : PALE, hx + Math.cos(a) * r, hy + Math.sin(t * 0.17 + k * 2) * 0.12, hz + Math.sin(a) * r, 1, 0, 0, 0, 0);
		}
		if (t % 10 == 0) w.spawnParticles(ParticleTypes.ENCHANT, hx, hy + 0.3, hz, 2, 0.15, 0.1, 0.15, 0.4);
		if (t % 26 == 0) w.spawnParticles(ParticleTypes.REVERSE_PORTAL, hx, hy, hz, 1, 0.05, 0.05, 0.05, 0.01);
	}

	/** The book is opened. */
	public static void open(ServerPlayerEntity p) {
		ServerWorld w = p.getEntityWorld();
		Vec3d e = p.getEyePos().add(p.getRotationVector().multiply(0.6)).add(0, -0.35, 0);
		w.spawnParticles(ParticleTypes.ENCHANT, e.x, e.y + 0.6, e.z, 40, 0.9, 0.7, 0.9, 1.2);
		w.spawnParticles(ParticleTypes.REVERSE_PORTAL, e.x, e.y, e.z, 18, 0.2, 0.2, 0.2, 0.06);
		w.spawnParticles(FADE, e.x, e.y, e.z, 10, 0.25, 0.25, 0.25, 0);
		w.playSound(null, p.getBlockPos(), SoundEvents.ITEM_BOOK_PAGE_TURN, SoundCategory.PLAYERS, 0.9f, 0.55f);
		w.playSound(null, p.getBlockPos(), SoundEvents.BLOCK_AMETHYST_BLOCK_RESONATE, SoundCategory.PLAYERS, 0.5f, 0.6f);
	}

	/**
	 * A wormhole on its way: round the one who called it, a ring closing in; before the one it's coming for,
	 * a rift tearing open where it will stand. {@code progress} goes 0..1.
	 */
	public static void pending(ServerPlayerEntity req, ServerPlayerEntity tgt, double progress, int now) {
		if (now % 2 != 0) return;
		ServerWorld rw = req.getEntityWorld();
		double r = 2.4 - progress * 1.6;
		for (int k = 0; k < 6; k++) {
			double a = now * 0.08 + k * Math.PI / 3;
			rw.spawnParticles(VOID, req.getX() + Math.cos(a) * r, req.getY() + 0.1 + progress * 1.5 * ((k % 2) + 0.3), req.getZ() + Math.sin(a) * r, 1, 0, 0, 0, 0);
		}
		Direction f = tgt.getHorizontalFacing();
		BlockPos at = tgt.getBlockPos().offset(f, 3);
		ServerWorld tw = tgt.getEntityWorld();
		double cx = at.getX() + 0.5, cz = at.getZ() + 0.5, h = 1 + progress * 2.2;
		int n = 2 + (int) (progress * 6);
		for (int k = 0; k < n; k++) {
			double y = at.getY() + tw.getRandom().nextDouble() * h;
			double sway = (tw.getRandom().nextDouble() - 0.5) * 0.25 * progress;
			tw.spawnParticles(k % 3 == 0 ? FADE : VOID, cx + f.getOffsetZ() * sway, y, cz + f.getOffsetX() * sway, 1, 0, 0, 0, 0);
		}
		if (now % 20 == 0) tw.spawnParticles(ParticleTypes.REVERSE_PORTAL, cx, at.getY() + 1, cz, (int) (8 + progress * 30), 0.3, 0.8, 0.3, 0.04);
		if (now % 40 == 0) tw.playSound(null, at, SoundEvents.BLOCK_PORTAL_AMBIENT, SoundCategory.BLOCKS, 0.25f + (float) progress * 0.5f, 0.5f + (float) progress * 0.4f);
	}

	/** Every wormhole turns: a spiral drawn into its middle, motes falling off its rim. */
	private static void portals(MinecraftServer server, int t) {
		for (Link l : LinkStorage.links()) for (PortalEnd end : new PortalEnd[]{l.a(), l.b()}) {
			ServerWorld w = WormholeManager.levelOf(server, end.dimension());
			if (w == null || !w.isChunkLoaded(end.x() >> 4, end.z() >> 4)) continue;
			boolean alongX = end.axis() == Direction.Axis.X;
			double cx = end.x() + (alongX ? 1.0 : 0.5), cy = end.y() + 1.5, cz = end.z() + (alongX ? 0.5 : 1.0);
			if (w.getClosestPlayer(cx, cy, cz, 48, false) == null) continue;
			for (int arm = 0; arm < 3; arm++) {
				double s = ((t / 3 + arm * 7) % 20) / 20.0; // 0 at the rim, 1 at the heart
				double a = t * 0.12 + arm * Math.PI * 2 / 3 + s * 4;
				double rw = (1 - s) * 1.15, rh = (1 - s) * 1.7;
				double u = Math.cos(a) * rw, v = Math.sin(a) * rh;
				w.spawnParticles(s > 0.8 ? PALE : VOID, cx + (alongX ? u : 0), cy + v, cz + (alongX ? 0 : u), 1, 0, 0, 0, 0);
			}
			if (t % 9 == 0) w.spawnParticles(ParticleTypes.REVERSE_PORTAL, cx, cy, cz, 3, alongX ? 0.8 : 0.1, 1.2, alongX ? 0.1 : 0.8, 0.02);
			if (t % 21 == 0) w.spawnParticles(FADE, cx, end.y() + 0.1, cz, 2, alongX ? 0.8 : 0.2, 0, alongX ? 0.2 : 0.8, 0);
		}
	}
}
