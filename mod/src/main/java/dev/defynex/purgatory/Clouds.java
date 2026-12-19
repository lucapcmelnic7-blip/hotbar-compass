package dev.defynex.purgatory;

import net.minecraft.entity.player.PlayerEntity;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** How long each player has stood still on the clouds (kept apart for the client and the server). */
public final class Clouds {
	private Clouds() {}

	public static final int SINK_AT = 30, WARN_AT = 12;

	private record Still(double x, double z, int ticks) {}

	private static final Map<UUID, Still> server = new HashMap<>(), client = new HashMap<>();

	private static Map<UUID, Still> map(PlayerEntity p) { return p.getEntityWorld().isClient() ? client : server; }

	/** Call once a tick for a player in the Inverted Sky. */
	public static int track(PlayerEntity p) {
		Map<UUID, Still> m = map(p);
		Still s = m.get(p.getUuid());
		double x = p.getX(), z = p.getZ();
		int t = s == null || Math.hypot(x - s.x, z - s.z) > 0.12 ? 0 : s.ticks + 1;
		// moving resets the anchor; standing still keeps the old one
		m.put(p.getUuid(), t == 0 ? new Still(x, z, 0) : new Still(s.x, s.z, t));
		return t;
	}

	public static int still(PlayerEntity p) {
		Still s = map(p).get(p.getUuid());
		return s == null ? 0 : s.ticks;
	}

	public static boolean sinking(PlayerEntity p) {
		return !p.isCreative() && !p.isSpectator() && still(p) >= SINK_AT;
	}

	public static void forget(PlayerEntity p) { map(p).remove(p.getUuid()); }
}
