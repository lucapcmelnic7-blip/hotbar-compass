package dev.luca.deflink.team;

import com.google.gson.JsonObject;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.net.Wire;
import net.minecraft.client.MinecraftClient;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.TargetDataLine;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Push-to-talk team voice (hold the talk key). 16 kHz mono, sent through the host. */
public final class Voice {
	private Voice() {}

	private static final AudioFormat FORMAT = new AudioFormat(16000f, 16, 1, true, false);
	private static final int CHUNK = 1280; // 40 ms
	private static TargetDataLine mic;
	private static Thread micThread;
	private static volatile boolean talking;
	private static final Map<String, SourceDataLine> speakers = new ConcurrentHashMap<>();
	public static final Map<String, Long> speaking = new ConcurrentHashMap<>();
	public static String to = "team";
	public static String error = "";

	public static boolean isTalking() { return talking; }

	public static void tick() {
		MinecraftClient mc = MinecraftClient.getInstance();
		boolean want = TeamClient.get().isOnline() && DeflinkClient.held(DeflinkClient.talkKey)
				&& (mc.currentScreen == null || mc.currentScreen instanceof dev.luca.deflink.ui.DeflinkScreen);
		if (want && !talking) startTalking();
		else if (!want && talking) talking = false;
		long now = System.currentTimeMillis();
		speaking.values().removeIf(t -> now - t > 400);
	}

	private static void startTalking() {
		try {
			if (mic == null) {
				mic = AudioSystem.getTargetDataLine(FORMAT);
				mic.open(FORMAT, CHUNK * 8);
			}
			mic.start();
			mic.flush();
			talking = true;
			error = "";
			micThread = new Thread(Voice::capture, "Deflink mic");
			micThread.setDaemon(true);
			micThread.start();
		} catch (Exception e) {
			error = "No microphone found";
			DeflinkClient.LOGGER.warn("Microphone unavailable", e);
		}
	}

	private static void capture() {
		byte[] buf = new byte[CHUNK];
		while (talking) {
			int n = mic.read(buf, 0, buf.length);
			if (n <= 0) continue;
			float gain = Config.get().micVolume;
			if (gain != 1f) scale(buf, n, gain);
			JsonObject m = Wire.msg("voice");
			if (!"team".equals(to)) m.addProperty("to", to);
			m.addProperty("pcm", Base64.getEncoder().encodeToString(java.util.Arrays.copyOf(buf, n)));
			TeamClient.get().send(m);
		}
		try { mic.stop(); } catch (Exception ignored) {}
	}

	static void receive(JsonObject m) {
		String from = Wire.str(m, "from", "");
		byte[] pcm = Base64.getDecoder().decode(Wire.str(m, "pcm", ""));
		speaking.put(from, System.currentTimeMillis());
		float gain = Config.get().voiceVolume;
		if (gain != 1f) scale(pcm, pcm.length, gain);
		SourceDataLine line = speakers.computeIfAbsent(from, k -> {
			try {
				SourceDataLine l = AudioSystem.getSourceDataLine(FORMAT);
				l.open(FORMAT, CHUNK * 12);
				l.start();
				return l;
			} catch (Exception e) {
				DeflinkClient.LOGGER.warn("Speaker unavailable", e);
				return null;
			}
		});
		if (line == null) return;
		if (line.available() >= pcm.length) line.write(pcm, 0, pcm.length); // never block the game thread
	}

	private static void scale(byte[] b, int n, float g) {
		for (int i = 0; i + 1 < n; i += 2) {
			int s = (short) ((b[i] & 0xFF) | (b[i + 1] << 8));
			s = Math.max(-32768, Math.min(32767, Math.round(s * g)));
			b[i] = (byte) s;
			b[i + 1] = (byte) (s >> 8);
		}
	}

	public static void stop() {
		talking = false;
		if (mic != null) try { mic.close(); } catch (Exception ignored) {}
		for (SourceDataLine l : speakers.values()) try { l.close(); } catch (Exception ignored) {}
		speakers.clear();
	}
}
