package dev.defynex.purgatory;

import dev.defynex.purgatory.entity.Entities;
import dev.defynex.purgatory.entity.FerryEntity;
import dev.defynex.purgatory.entity.FerrymanEntity;
import dev.defynex.purgatory.net.Net;
import net.minecraft.entity.Entity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The Ferryman: waits on your lake at night, talks, and rows the worthy into the cave. */
public final class Ferry {
	private Ferry() {}

	private static FerrymanEntity ferryman;
	private static FerryEntity ferry;
	private static boolean riding;
	private static int leg;
	private static final Map<UUID, Long> talking = new HashMap<>();
	private static final double SPEED = 0.09;

	static boolean night(ServerWorld w) {
		long t = w.getTimeOfDay() % 24000L;
		return t >= 12800 && t <= 23200;
	}

	static Vec3d rest() {
		State s = State.get();
		return new Vec3d(s.restX, s.restY, s.restZ);
	}

	public static void tick(MinecraftServer server) {
		State st = State.get();
		if (!st.restSet) return;
		ServerWorld w = server.getOverworld();
		if (riding) { row(w); return; }
		if (server.getTicks() % 20 != 0) return;
		Vec3d rest = rest();
		boolean loaded = w.isChunkLoaded(BlockPos.ofFloored(rest));
		if (!loaded) { ferryman = null; ferry = null; return; }
		boolean present = ferryman != null && !ferryman.isRemoved() && ferry != null && !ferry.isRemoved();
		boolean wanted = night(w) && !st.closed;
		if (wanted && !present) spawn(w);
		if (!wanted && present) vanish();
		if (wanted && present && ferry.squaredDistanceTo(rest) > 1) place(ferry, rest, st.restYaw);
	}

	private static void place(Entity e, Vec3d at, float yaw) {
		e.refreshPositionAndAngles(at.x, at.y, at.z, yaw, 0);
	}

	private static void spawn(ServerWorld w) {
		Vec3d rest = rest();
		Box area = new Box(rest, rest).expand(96);
		for (Entity e : w.getEntitiesByClass(FerrymanEntity.class, area, e -> true)) e.discard();
		for (Entity e : w.getEntitiesByClass(FerryEntity.class, area, e -> true)) e.discard();
		ferry = Entities.FERRY.create(w, SpawnReason.EVENT);
		ferryman = Entities.FERRYMAN.create(w, SpawnReason.EVENT);
		if (ferry == null || ferryman == null) return;
		place(ferry, rest, State.get().restYaw);
		place(ferryman, rest, State.get().restYaw);
		ferry.setPersistent();
		ferryman.setPersistent();
		w.spawnEntity(ferry);
		w.spawnEntity(ferryman);
		ferryman.startRiding(ferry, true, false);
	}

	private static void vanish() {
		if (ferryman != null) ferryman.discard();
		if (ferry != null) ferry.discard();
		ferryman = null;
		ferry = null;
	}

	public static void moveHere(ServerPlayerEntity p) {
		State st = State.get();
		st.restSet = true;
		st.restX = p.getX();
		st.restY = waterLine(p.getEntityWorld(), p.getX(), p.getY(), p.getZ());
		st.restZ = p.getZ();
		st.restYaw = p.getYaw();
		st.route.clear();
		State.save(p.getEntityWorld().getServer());
		vanish();
	}

	/** The water surface under (or around) a point, so the ferry floats instead of hovering. */
	static double waterLine(ServerWorld w, double x, double y, double z) {
		BlockPos.Mutable m = new BlockPos.Mutable();
		for (int by = (int) Math.floor(y) + 2; by > (int) Math.floor(y) - 12; by--) {
			if (w.getFluidState(m.set(Math.floor(x), by, Math.floor(z))).isIn(net.minecraft.registry.tag.FluidTags.WATER)) return by + 0.62;
		}
		return y - 0.3;
	}

	// ------------------------------------------------------------------ talking

	/** Right-click on the Ferryman or his ferry. */
	public static void talk(ServerPlayerEntity p) {
		State st = State.get();
		if (st.closed || riding || ferry == null) return;
		long now = p.getEntityWorld().getTime();
		Long last = talking.get(p.getUuid());
		if (last != null && now - last < 160) return;
		talking.put(p.getUuid(), now);
		say(p, "...");
		Purgatory.later(45, () -> say(p, "You came in the dark."));
		Purgatory.later(110, () -> say(p, "Worthy?"));
		Purgatory.later(150, () -> Net.send(p, new Net.Ask("board", "Worthy?", "Prove it\nLeave")));
	}

	public static void say(ServerPlayerEntity p, String line) {
		if (p.isDisconnected()) return;
		Net.send(p, new Net.Talk("The Ferryman", line, "ferryman", 0.8f));
	}

	public static void answer(ServerPlayerEntity p, String id, int choice) {
		if (!id.equals("board")) return;
		talking.remove(p.getUuid());
		if (choice != 0) { say(p, "..."); return; }
		if (State.get().route.isEmpty()) { say(p, "There is nowhere to go. Not yet."); return; }
		say(p, "Nothing comes with you.");
		Purgatory.later(50, () -> board(p));
	}

	/** Sits the player in the ferry and starts the crossing. */
	public static void board(ServerPlayerEntity p) {
		if (State.get().closed || ferry == null || ferryman == null || riding) return;
		if (p.getEntityWorld() != ferry.getEntityWorld() || p.squaredDistanceTo(ferry) > 14 * 14) {
			say(p, "Come closer.");
			return;
		}
		if (!p.startRiding(ferry, true, true)) return;
		riding = true;
		leg = 0;
		ferryman.setRowing(true);
	}

	private static void row(ServerWorld w) {
		State st = State.get();
		if (ferry == null || ferry.isRemoved()) { riding = false; return; }
		List<ServerPlayerEntity> riders = ferry.getPassengerList().stream()
				.filter(e -> e instanceof ServerPlayerEntity).map(e -> (ServerPlayerEntity) e).toList();
		if (riders.isEmpty()) { stopRide(); return; }
		if (leg >= st.route.size()) { arrive(riders); return; }
		double[] t = st.route.get(leg);
		Vec3d to = new Vec3d(t[0], t[1], t[2]);
		Vec3d at = new Vec3d(ferry.getX(), ferry.getY(), ferry.getZ());
		Vec3d d = to.subtract(at);
		double len = d.length();
		if (len < 0.6) { leg++; return; }
		Vec3d step = d.multiply(Math.min(SPEED, len) / len);
		float want = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
		float yaw = ferry.getYaw() + wrap(want - ferry.getYaw()) * 0.08f;
		// a slow bob on the water
		double bob = Math.sin(w.getTime() * 0.12) * 0.03;
		ferry.refreshPositionAndAngles(at.x + step.x, at.y + step.y + bob * 0.2, at.z + step.z, yaw, 0);
		if (w.getTime() % 40 == 0) w.playSound(null, ferry.getX(), ferry.getY(), ferry.getZ(), SoundEvents.ENTITY_BOAT_PADDLE_WATER, SoundCategory.NEUTRAL, 0.7f, 0.6f);
		// near the cave: everything goes black
		if (leg == st.route.size() - 1 && len < 4.5 && len > 4.4 - SPEED) {
			for (ServerPlayerEntity r : riders) Net.send(r, new Net.Fade(40, 60, 40));
		}
	}

	private static float wrap(float a) {
		a %= 360f;
		if (a >= 180f) a -= 360f;
		if (a < -180f) a += 360f;
		return a;
	}

	private static void arrive(List<ServerPlayerEntity> riders) {
		for (ServerPlayerEntity r : riders) {
			Net.send(r, new Net.Fade(1, 40, 40));
			Run.enter(r);
		}
		stopRide();
	}

	private static void stopRide() {
		riding = false;
		if (ferryman != null) ferryman.setRowing(false);
		if (ferry != null) {
			for (Entity e : ferry.getPassengerList()) if (!(e instanceof FerrymanEntity)) e.stopRiding();
			place(ferry, rest(), State.get().restYaw);
		}
	}
}
