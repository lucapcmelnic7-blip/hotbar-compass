package dev.luca.deflink.team;

import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.net.StandIn;
import dev.luca.deflink.opus.OpusApplication;
import dev.luca.deflink.opus.OpusEncoder;
import dev.luca.deflink.opus.OpusSignal;
import net.minecraft.client.MinecraftClient;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.TargetDataLine;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Records the microphone into a small file: "DN", then every 20 ms an Opus packet with a 2-byte length. One recording at a
 * time. Used by voice notes in the world and voice messages in the chat.
 */
public final class Recorder {
	private static final int RATE = 48_000, FRAME = 960;
	/** How many bars the little picture of a recording has. */
	public static final int BARS = 48;

	/** Called on the game thread. file = null when there's no microphone. */
	public interface Done { void got(byte[] file, float seconds, String wave); }

	private static volatile Recorder cur;

	private final long since = System.currentTimeMillis();
	private final int max;
	private final Done done;
	private volatile boolean on = true, keep = true;
	private volatile float level;
	/** Loudness of every packet so far, 0..1. */
	private final List<Float> loud = new ArrayList<>();

	private Recorder(int max, Done done) { this.max = max; this.done = done; }

	public static Recorder current() { return cur; }

	/** Null if something is being recorded already. */
	public static Recorder start(int maxSeconds, Done done) {
		if (cur != null) return null;
		Recorder r = new Recorder(maxSeconds, done);
		cur = r;
		StandIn.background(r::run);
		return r;
	}

	public boolean on() { return on && cur == this; }
	public float level() { return level; }
	public float seconds() { return (System.currentTimeMillis() - since) / 1000f; }
	public void finish() { on = false; }
	public void cancel() { keep = false; on = false; }

	/** The last n loudness values, newest at the end. */
	public float[] last(int n) {
		float[] f = new float[n];
		synchronized (loud) { for (int i = 0; i < n; i++) { int k = loud.size() - n + i; if (k >= 0) f[i] = loud.get(k); } }
		return f;
	}

	private void run() {
		MinecraftClient mc = MinecraftClient.getInstance();
		TargetDataLine line = null;
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		int frames = 0;
		boolean failed = false;
		try {
			AudioFormat f = new AudioFormat(RATE, 16, 1, true, false);
			line = AudioSystem.getTargetDataLine(f);
			line.open(f, FRAME * 2 * 10);
			line.start();
			OpusEncoder enc = new OpusEncoder(RATE, 1, OpusApplication.OPUS_APPLICATION_VOIP);
			enc.setBitrate(28_000);
			enc.setComplexity(8);
			enc.setSignalType(OpusSignal.OPUS_SIGNAL_VOICE);
			byte[] buf = new byte[FRAME * 2], pkt = new byte[1275];
			short[] pcm = new short[FRAME];
			out.write('D');
			out.write('N');
			float gain = Config.get().micVolume;
			while (on && frames < max * 50) {
				int got = 0;
				while (got < buf.length && on) { int n = line.read(buf, got, buf.length - got); if (n > 0) got += n; }
				if (got < buf.length) break;
				long sum = 0;
				for (int i = 0; i < FRAME; i++) {
					int s = Math.max(-32768, Math.min(32767, Math.round((short) (buf[i * 2] & 255 | buf[i * 2 + 1] << 8) * gain)));
					pcm[i] = (short) s;
					sum += (long) s * s;
				}
				level = (float) Math.min(1, Math.sqrt(sum / (double) FRAME) / 6000);
				synchronized (loud) { loud.add(level); }
				int len = enc.encode(pcm, 0, FRAME, pkt, 0, pkt.length);
				out.write(len >> 8);
				out.write(len);
				out.write(pkt, 0, len);
				frames++;
			}
		} catch (Throwable e) {
			DeflinkClient.LOGGER.warn("Recording failed", e);
			failed = true;
		} finally {
			on = false;
			level = 0;
			if (line != null) line.close();
			cur = null;
		}
		if (failed) mc.execute(() -> done.got(null, 0, ""));
		else if (keep) {
			float secs = frames / 50f;
			String wave = wave(loud);
			byte[] file = out.toByteArray();
			mc.execute(() -> done.got(file, secs, wave));
		}
	}

	/** One digit per bar. */
	static String wave(List<Float> loud) {
		float top = 0.05f;
		for (float f : loud) top = Math.max(top, f);
		StringBuilder s = new StringBuilder();
		int n = Math.min(BARS, loud.size());
		for (int i = 0; i < n; i++) {
			int a = i * loud.size() / n, b = Math.max(a + 1, (i + 1) * loud.size() / n);
			float m = 0;
			for (int k = a; k < b; k++) m = Math.max(m, loud.get(k));
			s.append((char) ('0' + Math.round(9 * Math.sqrt(m / top))));
		}
		return s.toString();
	}
}
