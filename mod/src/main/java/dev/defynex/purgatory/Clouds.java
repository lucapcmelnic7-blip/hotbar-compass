package dev.defynex.purgatory;

import net.minecraft.entity.player.PlayerEntity;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * How long each player has stood still on the clouds. Only the server counts; it tells the client when the clouds
 * stop holding you, so both sides always agree on whether you fall.
 */
public final class Clouds {
	private Clouds() {}

	public static final int SINK_AT = 30, WARN_AT = 12;

	private record Still(double x, double z, int ticks) {}

	private static final Map<UUID, Still> server = new HashMap<>();
	/** What the server last told this client. */
	private static boolean clientSinking;
	private static int clientStill;

	/** Server: call once a tick for a player in the Inverted Sky. */
	public static int track(PlayerEntity p) {
		Still s = server.get(p.getUuid());
		double x = p.getX(), z = p.getZ();
		// a step of a third of a block counts as moving; standing still keeps the old anchor
		int t = s == null || Math.hypot(x - s.x, z - s.z) > 0.33 ? 0 : s.ticks + 1;
		server.put(p.getUuid(), t == 0 ? new Still(x, z, 0) : new Still(s.x, s.z, t));
		return t;
	}

	public static int still(PlayerEntity p) {
		if (p.getEntityWorld().isClient()) return clientStill;
		Still s = server.get(p.getUuid());
		return s == null ? 0 : s.ticks;
	}

	public static boolean sinking(PlayerEntity p) {
		if (p.isCreative() || p.isSpectator()) return false;
		if (p.getEntityWorld().isClient()) return clientSinking;
		return still(p) >= SINK_AT;
	}

	/** Client: the server's word. */
	public static void sync(boolean sinking, int still) { clientSinking = sinking; clientStill = still; }

	public static void forget(PlayerEntity p) {
		server.remove(p.getUuid());
		if (p.getEntityWorld().isClient()) { clientSinking = false; clientStill = 0; }
	}
}
