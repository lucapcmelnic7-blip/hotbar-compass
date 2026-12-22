package dev.luca.deflink.stream;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.net.Direct;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.net.Wire;
import dev.luca.deflink.team.RemoteControl;
import dev.luca.deflink.team.TeamStore;
import net.minecraft.client.MinecraftClient;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * How moving pictures get to a teammate: straight from PC to PC when that works, otherwise through the team
 * connection. Also knows how much fits through right now.
 */
public final class Lines {
	private Lines() {}

	/** Picture sources. */
	public static final int SCREEN = 1, BROWSER = 2;
	private static final int JSON = 9;

	private static volatile Direct direct;
	/** Where arriving pictures go: source -> (teammate, frame). */
	private static final Map<Integer, BiConsumer<String, byte[]>> IN = new ConcurrentHashMap<>();

	public static void onFrame(int source, BiConsumer<String, byte[]> to) { IN.put(source, to); }

	public static void init() {
		TeamClient.onVideo = (from, d) -> { if (d.length > 1) arrived(from, d[0], java.util.Arrays.copyOfRange(d, 1, d.length)); };
	}

	private static void arrived(String from, int kind, byte[] d) {
		if (kind == JSON) {
			JsonObject m;
			try { m = JsonParser.parseString(new String(d, StandardCharsets.UTF_8)).getAsJsonObject(); } catch (Exception e) { return; }
			m.addProperty("from", from);
			// the only thing that comes this way besides pictures: mouse and keys of whoever I gave control
			MinecraftClient.getInstance().execute(() -> RemoteControl.fromLine(m));
			return;
		}
		BiConsumer<String, byte[]> to = IN.get(kind);
		if (to != null) to.accept(from, d);
	}

	private static synchronized Direct direct() {
		if (direct == null) direct = new Direct(TeamStore.get().myUuid(), (to, m) -> {
			m.addProperty("t", "p2p");
			m.addProperty("to", to);
			TeamClient.get().send(m);
		}, Lines::arrived);
		return direct;
	}

	/** Try for a straight line to this teammate (in the background). */
	public static void want(String uuid) {
		if (!Config.get().directLines) return;
		Direct d = direct;
		if (d != null && d.up(uuid)) return;
		dev.luca.deflink.net.StandIn.background(() -> direct().open(uuid));
	}

	/** A teammate wants a straight line: only if we're watching each other. */
	public static void signalled(JsonObject m) {
		String from = Wire.str(m, "from", "");
		boolean ok = Config.get().directLines && TeamStore.get().members.containsKey(from)
				&& (VideoOut.watchesAny(from) || VideoIn.watchingAny(from));
		if (ok || direct != null) dev.luca.deflink.net.StandIn.background(() -> direct().signalled(from, m, ok));
	}

	public static boolean straight(String uuid) {
		Direct d = direct;
		return d != null && d.up(uuid);
	}

	public static int ping(String uuid) {
		Direct d = direct;
		return d == null ? -1 : d.ping(uuid);
	}

	/** Nobody watches anybody any more: hang up. */
	public static void close(String uuid) {
		Direct d = direct;
		if (d != null && !VideoOut.watchesAny(uuid) && !VideoIn.watchingAny(uuid)) d.close(uuid);
	}

	/** Left the team, or turned direct lines off. */
	public static void reset() {
		Direct d = direct;
		if (d != null) d.reset();
	}

	// ------------------------------------------------------------------ through the team connection: find out what fits

	private static double relayRate = 300_000;
	private static long relayAt;

	static synchronized void relayLate() { relayRate = Math.max(60_000, relayRate * 0.8); }

	private static synchronized double relayRate() {
		long now = System.currentTimeMillis();
		if (now - relayAt > 400) {
			relayAt = now;
			long q = TeamClient.get().queuedVideo();
			if (q > relayRate * 0.35) relayRate = Math.max(60_000, relayRate * 0.75);
			else if (q < relayRate * 0.06) relayRate = Math.min(1_800_000, relayRate * 1.05);
		}
		return relayRate;
	}

	/** Bytes a second that fit through to this teammate. */
	static double fits(String uuid) {
		Direct d = direct;
		return d != null && d.up(uuid) ? d.speed(uuid) * 0.85 : relayRate();
	}

	/** Still busy with the frames before: skip this one. */
	static boolean busy(String uuid) {
		Direct d = direct;
		if (d != null && d.up(uuid)) return d.backlog(uuid) > Math.max(40_000, d.speed(uuid) * 0.16);
		return TeamClient.get().queuedVideo() > Math.max(40_000, relayRate() * 0.3);
	}

	static boolean send(String uuid, int source, byte[] frame, int len) {
		Direct d = direct;
		if (d != null && d.up(uuid) && d.send(uuid, source, frame, len)) return true;
		byte[] x = new byte[len + 1];
		x[0] = (byte) source;
		System.arraycopy(frame, 0, x, 1, len);
		return TeamClient.get().sendVideo(uuid, x, x.length);
	}

	/** A small message by the straight line, if there is one. */
	public static boolean sendJson(String uuid, JsonObject m) {
		Direct d = direct;
		if (d == null || !d.up(uuid)) return false;
		byte[] b = m.toString().getBytes(StandardCharsets.UTF_8);
		return d.send(uuid, JSON, b, b.length);
	}

	public static void stop() {
		Direct d = direct;
		if (d != null) try { d.close(); } catch (Exception e) { DeflinkClient.LOGGER.debug("Direct line close", e); }
	}
}
