package dev.luca.deflink.team;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.net.Wire;
import dev.luca.deflink.opus.OpusApplication;
import dev.luca.deflink.opus.OpusDecoder;
import dev.luca.deflink.opus.OpusEncoder;
import dev.luca.deflink.opus.OpusSignal;
import net.minecraft.client.MinecraftClient;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.TargetDataLine;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Push-to-talk team voice (hold the talk key).
 * Recorded at 48 kHz (full quality) and compressed with Opus, the codec Discord uses:
 * about 5 KB per second instead of 43, so it gets through fast even on slow connections.
 */
public final class Voice {
	private Voice() {}

	private static final int RATE = 48_000;
	private static final int FRAME = 960;         // 20 ms
	private static final int FRAMES_PER_MSG = 2;  // send every 40 ms
	private static final int BITRATE = 40_000;    // clear voice, still tiny
	private static final AudioFormat OUT = new AudioFormat(RATE, 16, 1, true, false);

	private static TargetDataLine mic;
	private static Thread micThread;
	private static volatile boolean talking;
	private static final Map<String, Speaker> speakers = new ConcurrentHashMap<>();
	public static final Map<String, Long> speaking = new ConcurrentHashMap<>();
	private static final Map<String, Long> lastHeard = new ConcurrentHashMap<>();
	public static String to = "team";
	public static String error = "";

	/** One teammate's voice: their decoder and our speaker for them. */
	private static final class Speaker {
		final OpusDecoder decoder;
		final SourceDataLine line;
		long lastSeq = -1;
		final short[] pcm = new short[FRAME * 6];
		final byte[] bytes = new byte[FRAME * 6 * 2];

		long clip = -1;

		Speaker(boolean board) throws Exception {
			decoder = new OpusDecoder(RATE, 1);
			line = AudioSystem.getSourceDataLine(OUT);
			line.open(OUT, FRAME * 2 * (board ? 90 : 30)); // room for 0.6 s of voice, 1.8 s of soundboard
			line.start();
			// a little silence first so small network hiccups don't cut the sound
			byte[] lead = new byte[FRAME * 2 * 3];
			line.write(lead, 0, lead.length);
		}
	}

	public static boolean isTalking() { return talking; }

	// ------------------------------------------------------------------ team call

	/** In the team call: only people in the call talk to and hear each other. */
	public static volatile boolean inCall, muted, deafened;
	/** Who else is in the call: name -> {muted, deafened, last seen ms}. */
	public static final Map<String, long[]> callers = new ConcurrentHashMap<>();
	private static long lastCallPing;
	/** Open mic: talk without holding the key (only sends when you actually make sound). */
	private static volatile long loudUntil;

	public static void joinCall() {
		if (inCall) return;
		inCall = true;
		muted = false;
		deafened = false;
		callSound(true);
		sendCall();
	}

	public static void leaveCall() {
		if (!inCall) return;
		inCall = false;
		talking = false;
		callSound(false);
		sendCall();
		for (Speaker sp : speakers.values()) try { sp.line.close(); } catch (Exception ignored) {}
		speakers.clear();
	}

	public static void toggleMute() {
		if (!inCall) { joinCall(); return; }
		muted = !muted;
		if (!muted) deafened = false;
		click(muted ? 0.7f : 1.2f);
		sendCall();
	}

	public static void toggleDeafen() {
		if (!inCall) { joinCall(); return; }
		deafened = !deafened;
		muted = deafened;
		click(deafened ? 0.6f : 1.3f);
		sendCall();
	}

	private static void click(float pitch) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player != null) mc.player.playSound(net.minecraft.sound.SoundEvents.UI_BUTTON_CLICK.value(), 0.4f, pitch);
	}

	private static void callSound(boolean join) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player != null) mc.player.playSound(join ? net.minecraft.sound.SoundEvents.BLOCK_NOTE_BLOCK_PLING.value()
				: net.minecraft.sound.SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.5f, join ? 1.5f : 0.8f);
	}

	private static void sendCall() {
		lastCallPing = System.currentTimeMillis();
		if (!TeamClient.get().isOnline()) return;
		JsonObject m = Wire.msg("call");
		m.addProperty("in", inCall);
		m.addProperty("mu", muted);
		m.addProperty("de", deafened);
		TeamClient.get().send(m);
	}

	static void receiveCall(JsonObject m) {
		String from = Wire.str(m, "from", "");
		if (from.isEmpty()) return;
		boolean in = Wire.bool(m, "in");
		boolean was = callers.containsKey(from);
		if (in) callers.put(from, new long[]{Wire.bool(m, "mu") ? 1 : 0, Wire.bool(m, "de") ? 1 : 0, System.currentTimeMillis()});
		else callers.remove(from);
		if (inCall && was != in) callSound(in);
		// someone new joined: tell them we're here too
		if (in && !was && inCall) sendCall();
	}

	public static void tick() {
		MinecraftClient mc = MinecraftClient.getInstance();
		long now0 = System.currentTimeMillis();
		if (inCall && now0 - lastCallPing > 10_000) sendCall();
		callers.values().removeIf(v -> now0 - v[2] > 25_000);
		if (DeflinkClient.muteKey != null) while (DeflinkClient.muteKey.wasPressed()) toggleMute();
		if (DeflinkClient.deafenKey != null) while (DeflinkClient.deafenKey.wasPressed()) toggleDeafen();
		boolean openMic = inCall && Config.get().openMic;
		boolean want = TeamClient.get().isOnline() && inCall && !muted
				&& ((openMic || DeflinkClient.held(DeflinkClient.talkKey))
				&& (openMic || mc.currentScreen == null || mc.currentScreen instanceof dev.luca.deflink.ui.DeflinkScreen));
		if (want && !talking) startTalking();
		else if (!want && talking) talking = false;
		long now = System.currentTimeMillis();
		speaking.values().removeIf(t -> now - t > 400);
		// close speakers of people who stopped talking a while ago (frees the audio device)
		lastHeard.entrySet().removeIf(e -> {
			if (now - e.getValue() < 30_000) return false;
			Speaker s = speakers.remove(e.getKey());
			if (s != null) try { s.line.close(); } catch (Exception ignored) {}
			return true;
		});
	}

	private static long micRetry;

	private static synchronized void startTalking() {
		// still finishing the last push-to-talk: let it end first
		if (micThread != null && micThread.isAlive() || System.currentTimeMillis() < micRetry) return;
		talking = true;
		// opening a microphone can take a moment: never on the game's own thread
		micThread = new Thread(Voice::openMic, "Deflink mic");
		micThread.setDaemon(true);
		micThread.start();
	}

	private static void openMic() {
		// the microphone is opened only while you hold the key, so the system mic light is off otherwise
		for (int rate : new int[]{RATE, 16_000}) {
			try {
				AudioFormat f = new AudioFormat(rate, 16, 1, true, false);
				TargetDataLine line = AudioSystem.getTargetDataLine(f);
				mic = line;
				line.open(f, rate / 50 * 2 * 8);
				line.start();
				error = "";
				capture(line, rate);
				return;
			} catch (Exception e) {
				TargetDataLine bad = mic;
				if (bad != null) try { bad.close(); } catch (Exception ignored) {}
				mic = null;
				if (rate == 16_000) {
					micRetry = System.currentTimeMillis() + 5000;
					talking = false;
					error = "No microphone found";
					DeflinkClient.LOGGER.warn("Microphone unavailable", e);
				}
			}
		}
	}

	private static volatile Thread boardThread;

	/**
	 * Sends the soundboard clip that just started to the call. It has its own stream, on its own clock: it doesn't need
	 * the microphone or the talk key, and is sent a little ahead so a slow moment on the line can't cut it.
	 */
	public static void playBoard() {
		if (!inCall || !TeamClient.get().isOnline()) return;
		Thread old = boardThread;
		Thread t = new Thread(() -> {
			try {
				if (old != null) old.join(500);
				var tap = new dev.luca.deflink.sound.Soundboard.Tap();
				OpusEncoder enc = new OpusEncoder(RATE, 1, OpusApplication.OPUS_APPLICATION_AUDIO);
				enc.setBitrate(64_000);
				enc.setComplexity(7);
				enc.setSignalType(OpusSignal.OPUS_SIGNAL_MUSIC);
				byte[] packet = new byte[1275];
				long run = System.nanoTime(), start = System.nanoTime() - 500_000_000L, seq = 0; // half a second ahead
				boolean more = true;
				while (more && inCall && boardThread == Thread.currentThread()) {
					JsonArray batch = new JsonArray();
					for (int k = 0; k < 4 && more; k++) {
						short[] pcm = new short[FRAME];
						more = tap.mix(pcm, FRAME, RATE);
						if (!more && k == 0) break;
						int len = enc.encode(pcm, 0, FRAME, packet, 0, packet.length);
						batch.add(Base64.getEncoder().encodeToString(java.util.Arrays.copyOf(packet, len)));
					}
					if (batch.isEmpty()) break;
					JsonObject m = Wire.msg("voice");
					m.add("o", batch);
					m.addProperty("sq", seq);
					m.addProperty("bd", run & 0xFFFFFFFFL); // which clip
					TeamClient.get().send(m);
					seq += batch.size();
					long wait = start + seq * 20_000_000L - System.nanoTime();
					if (wait > 0) Thread.sleep(wait / 1_000_000L);
				}
			} catch (Exception e) {
				DeflinkClient.LOGGER.debug("Soundboard stream", e);
			}
		}, "Deflink soundboard out");
		boardThread = t;
		t.setDaemon(true);
		t.start();
	}

	private static void capture(TargetDataLine line, int rate) {
		int frame = rate / 50; // 20 ms
		byte[] buf = new byte[frame * 2];
		short[] pcm = new short[frame];
		byte[] packet = new byte[1275];
		long seq = 0;
		try {
			OpusEncoder enc = new OpusEncoder(rate, 1, OpusApplication.OPUS_APPLICATION_VOIP);
			enc.setBitrate(BITRATE);
			enc.setComplexity(8);
			enc.setSignalType(OpusSignal.OPUS_SIGNAL_VOICE);
			enc.setUseInbandFEC(true);     // can rebuild a lost packet from the next one
			enc.setPacketLossPercent(5);
			JsonArray batch = new JsonArray();
			while (talking) {
				int got = 0;
				while (got < buf.length && talking) {
					int n = line.read(buf, got, buf.length - got);
					if (n > 0) got += n;
				}
				if (got < buf.length) break;
				float gain = Config.get().micVolume;
				// my voice only while I'm actually talking (push-to-talk held or open mic)
				boolean voice = Config.get().openMic || DeflinkClient.held(DeflinkClient.talkKey);
				for (int i = 0; i < frame; i++) {
					int s = (short) ((buf[i * 2] & 0xFF) | (buf[i * 2 + 1] << 8));
					pcm[i] = voice ? (short) Math.max(-32768, Math.min(32767, Math.round(s * gain))) : 0;
				}
				if (!voice) continue;
				if (Config.get().openMic && !DeflinkClient.held(DeflinkClient.talkKey)) {
					long sum = 0;
					for (int i = 0; i < frame; i++) sum += (long) pcm[i] * pcm[i];
					double rms = Math.sqrt(sum / (double) frame);
					long nowMs = System.currentTimeMillis();
					if (rms > 450) loudUntil = nowMs + 350;
					if (nowMs > loudUntil) { if (batch.size() > 0) { send(batch, seq); seq += batch.size(); batch = new JsonArray(); } continue; }
				}
				int len = enc.encode(pcm, 0, frame, packet, 0, packet.length);
				batch.add(Base64.getEncoder().encodeToString(java.util.Arrays.copyOf(packet, len)));
				if (batch.size() >= FRAMES_PER_MSG) {
					send(batch, seq);
					seq += batch.size();
					batch = new JsonArray();
				}
			}
			if (!batch.isEmpty()) send(batch, seq);
		} catch (Exception e) {
			DeflinkClient.LOGGER.warn("Microphone stopped", e);
		} finally {
			try { line.stop(); } catch (Exception ignored) {}
			try { line.close(); } catch (Exception ignored) {}
			synchronized (Voice.class) { if (mic == line) mic = null; }
		}
	}

	private static void send(JsonArray frames, long seq) {
		JsonObject m = Wire.msg("voice");
		if (!"team".equals(to)) m.addProperty("to", to);
		m.add("o", frames);
		m.addProperty("sq", seq);
		TeamClient.get().send(m);
	}

	/** Decoding and the sound card have their own thread, so a slow device can't make the game stutter. */
	private static final java.util.concurrent.ExecutorService EARS = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Deflink voice in");
		t.setDaemon(true);
		return t;
	});
	private static volatile long speakerRetry;

	static void receive(JsonObject m) {
		if (inCall && !deafened) EARS.execute(() -> hear(m));
	}

	private static void hear(JsonObject m) {
		String from = Wire.str(m, "from", "");
		if (from.isEmpty() || !m.has("o") || !m.get("o").isJsonArray()) return;
		if (!inCall || deafened) return; // only the call is heard
		JsonArray frames = m.getAsJsonArray("o");
		if (frames.isEmpty() || frames.size() > 6) return;
		long now = System.currentTimeMillis();
		boolean board = m.has("bd");
		speaking.put(from, now);
		if (board) from += "#";
		lastHeard.put(from, now);
		float gain = Config.get().voiceVolume;
		if (gain <= 0f || now < speakerRetry && !speakers.containsKey(from)) return;
		Speaker sp = speakers.computeIfAbsent(from, k -> {
			try {
				return new Speaker(board);
			} catch (Exception e) {
				speakerRetry = System.currentTimeMillis() + 5000;
				DeflinkClient.LOGGER.warn("Speaker unavailable", e);
				return null;
			}
		});
		if (sp == null) return;
		long seq = Wire.lng(m, "sq", -1);
		try {
			if (board && sp.clip != Wire.lng(m, "bd", 0)) {
				// a new clip replaces the one before at once
				if (sp.clip != -1) { sp.line.flush(); }
				sp.clip = Wire.lng(m, "bd", 0);
				sp.lastSeq = -1;
			}
			if (seq == 0 && !board) sp.lastSeq = -1; // they pressed talk again: counting starts over
			if (seq >= 0 && seq <= sp.lastSeq) return; // old or duplicate
			int samples = 0;
			// a few packets went missing: let Opus fill the gap smoothly instead of a click
			if (sp.lastSeq >= 0 && seq > sp.lastSeq + 1 && seq - sp.lastSeq <= 4) {
				int missing = (int) Math.min(3, seq - sp.lastSeq - 1);
				for (int i = 0; i < missing && samples + FRAME <= sp.pcm.length - FRAME * frames.size(); i++) {
					samples += sp.decoder.decode(null, 0, 0, sp.pcm, samples, FRAME, false);
				}
			}
			for (JsonElement e : frames) {
				byte[] pkt = Base64.getDecoder().decode(e.getAsString());
				if (pkt.length == 0 || pkt.length > 1275 || samples + FRAME > sp.pcm.length) continue;
				samples += sp.decoder.decode(pkt, 0, pkt.length, sp.pcm, samples, FRAME, false);
			}
			if (seq >= 0) sp.lastSeq = seq + frames.size() - 1;
			for (int i = 0; i < samples; i++) {
				int s = Math.max(-32768, Math.min(32767, Math.round(sp.pcm[i] * gain)));
				sp.bytes[i * 2] = (byte) s;
				sp.bytes[i * 2 + 1] = (byte) (s >> 8);
			}
			int n = samples * 2;
			// voice that piled up after a hiccup: skip the quiet bits until we're live again
			int waiting = sp.line.getBufferSize() - sp.line.available();
			if (!board && waiting > FRAME * 2 * 14) {
				long sum = 0;
				for (int i = 0; i < samples; i++) sum += (long) sp.pcm[i] * sp.pcm[i];
				if (Math.sqrt(sum / (double) Math.max(1, samples)) < 500) return;
			}
			// they were quiet and start again: a short head start, so an uneven connection doesn't crackle
			if (!board && waiting <= 0) sp.line.write(new byte[FRAME * 2 * 3], 0, FRAME * 2 * 3);
			n = Math.min(n, sp.line.available() & ~1);
			if (n > 0) sp.line.write(sp.bytes, 0, n); // never block the game thread
		} catch (Exception e) {
			DeflinkClient.LOGGER.debug("Bad voice packet", e);
		}
	}

	public static void stop() {
		talking = false;
		TargetDataLine m = mic;
		if (m != null) try { m.close(); } catch (Exception ignored) {}
		for (Speaker s : speakers.values()) try { s.line.close(); } catch (Exception ignored) {}
		speakers.clear();
	}
}
