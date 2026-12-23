package dev.luca.deflink.sound;

import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;
import org.lwjgl.PointerBuffer;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.libc.LibCStdlib;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import java.io.ByteArrayInputStream;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Call soundboard: import .mp3 / .ogg / .wav clips, press one and everyone in the call hears it
 * (mixed into your voice, in the Deflink call and in Simple Voice Chat if you have it).
 * Clips are stored as 48 kHz mono 16-bit in the Deflink data folder, at most 3 minutes each.
 */
public final class Soundboard {
	private Soundboard() {}

	public static final int RATE = 48_000;
	private static final int MAX_SECONDS = 180;

	/** The clip playing now (null = none) and an id so every listener (Deflink call, SVC, my speakers) plays it once. */
	private static volatile short[] clip;
	private static volatile String clipName = "";
	private static final AtomicLong clipId = new AtomicLong();
	private static volatile long clipStart;

	public static Path dir() {
		Path d = Config.dataDir().resolve("soundboard");
		try { Files.createDirectories(d); } catch (Exception ignored) {}
		return d;
	}

	public static List<String> list() {
		List<String> out = new ArrayList<>();
		try (var s = Files.list(dir())) {
			s.filter(p -> p.getFileName().toString().endsWith(".pcm")).sorted()
					.forEach(p -> out.add(p.getFileName().toString().replaceFirst("\\.pcm$", "")));
		} catch (Exception ignored) {}
		return out;
	}

	// ------------------------------------------------------------------ playing

	public static boolean playing() {
		short[] c = clip;
		return c != null && (System.nanoTime() - clipStart) / 1e9 * RATE < c.length + RATE / 5;
	}

	public static String current() { return playing() ? clipName : ""; }

	public static void play(String name) {
		try {
			byte[] b = Files.readAllBytes(dir().resolve(safe(name) + ".pcm"));
			short[] s = new short[b.length / 2];
			ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(s);
			clip = s;
			clipName = name;
			clipStart = System.nanoTime();
			long id = clipId.incrementAndGet();
			playLocal(s, id);
			dev.luca.deflink.team.Voice.playBoard();
		} catch (Exception e) {
			DeflinkClient.LOGGER.warn("Soundboard: can't play {}", name, e);
		}
	}

	public static void stop() {
		clip = null;
		clipId.incrementAndGet();
		clipName = "";
		SourceDataLine l = local;
		if (l != null) try { l.stop(); l.flush(); } catch (Exception ignored) {}
	}

	/**
	 * One listener of the soundboard (the Deflink mic thread, the SVC mic thread): adds the next
	 * piece of the clip into its own audio, each at its own pace so nobody skips or doubles it.
	 */
	public static final class Tap {
		private long id = -1;
		private double pos;

		/** Adds the clip into pcm[0..n) at this sample rate. Returns true if anything was added. */
		public boolean mix(short[] pcm, int n, int rate) {
			short[] c = clip;
			long cur = clipId.get();
			if (c == null) { id = cur; return false; }
			if (id != cur) { id = cur; pos = 0; }
			if (pos >= c.length) return false;
			float vol = Config.get().soundboardVolume;
			double step = RATE / (double) rate;
			for (int i = 0; i < n && pos < c.length; i++, pos += step) {
				int v = pcm[i] + Math.round(c[(int) pos] * vol);
				pcm[i] = (short) Math.max(-32768, Math.min(32767, v));
			}
			return true;
		}

		public boolean busy() {
			short[] c = clip;
			return c != null && (id != clipId.get() || pos < c.length);
		}
	}

	// so you hear it too
	private static volatile SourceDataLine local;

	private static void playLocal(short[] s, long myId) {
		Thread t = new Thread(() -> {
			try {
				AudioFormat f = new AudioFormat(RATE, 16, 1, true, false);
				SourceDataLine l = local;
				if (l == null) {
					l = AudioSystem.getSourceDataLine(f);
					l.open(f, RATE / 5 * 2);
					local = l;
				}
				l.stop();
				l.flush();
				l.start();
				float vol = Config.get().soundboardVolume * Config.get().soundboardSelf;
				byte[] b = new byte[s.length * 2];
				for (int i = 0; i < s.length; i++) {
					int v = Math.max(-32768, Math.min(32767, Math.round(s[i] * vol)));
					b[i * 2] = (byte) v;
					b[i * 2 + 1] = (byte) (v >> 8);
				}
				for (int off = 0; off < b.length && clipId.get() == myId; off += 4800) l.write(b, off, Math.min(4800, b.length - off));
				// a little silence behind it pushes the last bit out of the sound card's buffer
				if (clipId.get() == myId) l.write(new byte[RATE / 5 * 2], 0, RATE / 5 * 2);
			} catch (Exception e) {
				DeflinkClient.LOGGER.debug("Soundboard local playback failed", e);
			}
		}, "Deflink soundboard");
		t.setDaemon(true);
		t.start();
	}

	// ------------------------------------------------------------------ importing

	/** Pick a file and import it. Returns a message for the user. */
	public static String importWithPicker() {
		String path = pick();
		if (path == null || path.isBlank()) return "";
		return importFile(Path.of(path));
	}

	public static String importFile(Path p) {
		try {
			if (Files.size(p) > 30_000_000) return "That file is too big (30 MB max)";
			byte[] bytes = Files.readAllBytes(p);
			String fn = p.getFileName().toString();
			String ext = fn.contains(".") ? fn.substring(fn.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT) : "";
			short[] pcm = switch (ext) {
				case "mp3" -> mp3(bytes);
				case "ogg" -> ogg(bytes);
				case "wav" -> wav(bytes);
				default -> null;
			};
			if (pcm == null || pcm.length == 0) return "Couldn't read that sound (use .mp3, .ogg or .wav)";
			boolean cut = pcm.length > MAX_SECONDS * RATE;
			if (cut) pcm = java.util.Arrays.copyOf(pcm, MAX_SECONDS * RATE);
			normalize(pcm);
			String name = safe(fn.replaceFirst("\\.[^.]*$", ""));
			if (name.isEmpty()) name = "sound";
			ByteBuffer out = ByteBuffer.allocate(pcm.length * 2).order(ByteOrder.LITTLE_ENDIAN);
			out.asShortBuffer().put(pcm);
			Files.write(dir().resolve(name + ".pcm"), out.array());
			return "Added \"" + name + "\"" + (cut ? " (cut to " + MAX_SECONDS / 60 + " minutes)" : "");
		} catch (Throwable t) {
			DeflinkClient.LOGGER.warn("Soundboard import failed", t);
			return "Couldn't import that file";
		}
	}

	/** How long a clip is, in seconds. */
	public static double seconds(String name) {
		try { return Files.size(dir().resolve(safe(name) + ".pcm")) / 2.0 / RATE; } catch (Exception e) { return 0; }
	}

	/** How far the clip playing now is (0..1). */
	public static float progress() {
		short[] c = clip;
		return c == null || c.length == 0 ? 0 : (float) Math.min(1, (System.nanoTime() - clipStart) / 1e9 * RATE / c.length);
	}

	public static void delete(String name) {
		try { Files.deleteIfExists(dir().resolve(safe(name) + ".pcm")); } catch (Exception ignored) {}
	}

	private static String safe(String s) {
		String n = s.replaceAll("[^\\p{L}\\p{N} _-]", "").trim();
		return n.length() > 32 ? n.substring(0, 32) : n;
	}

	private static void normalize(short[] s) {
		int peak = 1;
		for (short v : s) peak = Math.max(peak, Math.abs((int) v));
		float g = Math.min(4f, 26000f / peak); // loud enough, never clipping
		for (int i = 0; i < s.length; i++) s[i] = (short) Math.round(s[i] * g);
	}

	/** Any channels / rate to 48 kHz mono. */
	private static short[] toMono48(short[] in, int channels, int rate) {
		int frames = in.length / Math.max(1, channels);
		short[] mono = new short[frames];
		for (int i = 0; i < frames; i++) {
			int sum = 0;
			for (int c = 0; c < channels; c++) sum += in[i * channels + c];
			mono[i] = (short) (sum / channels);
		}
		if (rate == RATE) return mono;
		int outLen = (int) ((long) frames * RATE / rate);
		short[] out = new short[outLen];
		for (int i = 0; i < outLen; i++) {
			double src = i * (double) rate / RATE;
			int a = (int) src;
			double f = src - a;
			int b = Math.min(frames - 1, a + 1);
			out[i] = (short) Math.round(mono[Math.min(a, frames - 1)] * (1 - f) + mono[b] * f);
		}
		return out;
	}

	private static short[] mp3(byte[] bytes) throws Exception { Object[] r = mp3Raw(bytes, MAX_SECONDS); return r == null ? null : toMono48((short[]) r[0], (Integer) r[1], (Integer) r[2]); }

	/** {samples, channels, rate}, or null. */
	static Object[] mp3Raw(byte[] bytes, int maxSeconds) throws Exception {
		javazoom.jl.decoder.Bitstream bs = new javazoom.jl.decoder.Bitstream(new ByteArrayInputStream(bytes));
		javazoom.jl.decoder.Decoder dec = new javazoom.jl.decoder.Decoder();
		java.io.ByteArrayOutputStream raw = new java.io.ByteArrayOutputStream();
		int channels = 0, rate = 0, total = 0;
		try {
			javazoom.jl.decoder.Header h;
			while ((h = bs.readFrame()) != null) {
				javazoom.jl.decoder.SampleBuffer sb = (javazoom.jl.decoder.SampleBuffer) dec.decodeFrame(h, bs);
				channels = sb.getChannelCount();
				rate = sb.getSampleFrequency();
				short[] b = sb.getBuffer();
				int len = sb.getBufferLength();
				byte[] part = new byte[len * 2];
				for (int i = 0; i < len; i++) { part[i * 2] = (byte) b[i]; part[i * 2 + 1] = (byte) (b[i] >> 8); }
				raw.write(part, 0, part.length);
				total += len;
				bs.closeFrame();
				if (rate > 0 && total / Math.max(1, channels) > (long) rate * (maxSeconds + 1)) break;
			}
		} finally {
			bs.close();
		}
		if (channels == 0) return null;
		byte[] r = raw.toByteArray();
		short[] s = new short[r.length / 2];
		for (int i = 0; i < s.length; i++) s[i] = (short) ((r[i * 2] & 0xFF) | (r[i * 2 + 1] << 8));
		return new Object[]{s, channels, rate};
	}

	private static short[] ogg(byte[] bytes) {
		ByteBuffer data = MemoryUtil.memAlloc(bytes.length);
		try (MemoryStack stack = MemoryStack.stackPush()) {
			data.put(bytes).flip();
			IntBuffer channels = stack.mallocInt(1), rate = stack.mallocInt(1);
			ShortBuffer pcm = STBVorbis.stb_vorbis_decode_memory(data, channels, rate);
			if (pcm == null) return null;
			try {
				short[] s = new short[pcm.remaining()];
				pcm.get(s);
				return toMono48(s, channels.get(0), rate.get(0));
			} finally {
				LibCStdlib.free(pcm);
			}
		} finally {
			MemoryUtil.memFree(data);
		}
	}

	private static short[] wav(byte[] b) {
		ByteBuffer bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
		if (b.length < 12 || !"RIFF".equals(new String(b, 0, 4)) || !"WAVE".equals(new String(b, 8, 4))) return null;
		int pos = 12, format = 1, channels = 0, rate = 0, bits = 0, off = -1, len = 0;
		while (pos + 8 <= b.length) {
			String id = new String(b, pos, 4);
			int size = bb.getInt(pos + 4);
			if (size < 0) break;
			if (id.equals("fmt ")) { format = bb.getShort(pos + 8); if (format == -2 && size >= 26) format = bb.getShort(pos + 32); channels = bb.getShort(pos + 10); rate = bb.getInt(pos + 12); bits = bb.getShort(pos + 22); }
			else if (id.equals("data")) { off = pos + 8; len = Math.min(size, b.length - off); break; }
			pos += 8 + size + (size & 1);
		}
		if (off < 0 || channels < 1 || rate < 8000) return null;
		short[] s;
		if (bits == 16) {
			s = new short[len / 2];
			for (int i = 0; i < s.length; i++) s[i] = bb.getShort(off + i * 2);
		} else if (bits == 8) {
			s = new short[len];
			for (int i = 0; i < len; i++) s[i] = (short) (((b[off + i] & 0xFF) - 128) << 8);
		} else if (bits == 24) {
			s = new short[len / 3];
			for (int i = 0; i < s.length; i++) s[i] = bb.getShort(off + i * 3 + 1);
		} else if (bits == 32) {
			boolean floats = format == 3;
			s = new short[len / 4];
			for (int i = 0; i < s.length; i++) s[i] = floats ? (short) Math.max(-32768, Math.min(32767, Math.round(bb.getFloat(off + i * 4) * 32767))) : bb.getShort(off + i * 4 + 2);
		} else return null;
		return toMono48(s, channels, rate);
	}

	/** LWJGL TinyFileDialogs through reflection, so nothing breaks if it's missing. */
	private static String pick() {
		try {
			Class<?> tfd = Class.forName("org.lwjgl.util.tinyfd.TinyFileDialogs");
			Method m = tfd.getMethod("tinyfd_openFileDialog",
					CharSequence.class, CharSequence.class, PointerBuffer.class, CharSequence.class, boolean.class);
			try (MemoryStack stack = MemoryStack.stackPush()) {
				PointerBuffer filters = stack.mallocPointer(3);
				filters.put(stack.UTF8("*.mp3"));
				filters.put(stack.UTF8("*.ogg"));
				filters.put(stack.UTF8("*.wav"));
				filters.flip();
				return (String) m.invoke(null, "Add a sound to the soundboard", "", filters, "Sounds (.mp3 .ogg .wav)", false);
			}
		} catch (Throwable t) {
			DeflinkClient.LOGGER.warn("File picker not available", t);
			return null;
		}
	}
}
