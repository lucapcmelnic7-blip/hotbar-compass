package dev.luca.deflink.sound;

import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.Identifier;
import org.lwjgl.PointerBuffer;
import org.lwjgl.openal.AL10;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.libc.LibCStdlib;

import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Plays your own .ogg / .wav files instead of the totem, shield-break and mace sounds.
 * Works for sounds happening near you (volume fades with distance, like vanilla).
 */
public final class CustomSounds {
	private CustomSounds() {}

	public enum Slot {
		TOTEM("totem", "Totem pop"),
		SHIELD_BREAK("shield_break", "Shield break"),
		MACE_HIT("mace_hit", "Mace hit");

		public final String fileKey;
		public final String label;

		Slot(String fileKey, String label) {
			this.fileKey = fileKey;
			this.label = label;
		}

		public String get(Config c) {
			return switch (this) {
				case TOTEM -> c.totemSound;
				case SHIELD_BREAK -> c.shieldBreakSound;
				case MACE_HIT -> c.maceHitSound;
			};
		}

		public void set(Config c, String file) {
			switch (this) {
				case TOTEM -> c.totemSound = file;
				case SHIELD_BREAK -> c.shieldBreakSound = file;
				case MACE_HIT -> c.maceHitSound = file;
			}
		}
	}

	private static final float HEAR_DISTANCE = 16f;
	private static final Map<String, Integer> buffers = new HashMap<>();
	private static final List<Integer> playing = new ArrayList<>();

	public static Path soundsDir() {
		return Config.dataDir().resolve("sounds");
	}

	private static Slot slotFor(Identifier id) {
		if (!"minecraft".equals(id.getNamespace())) return null;
		String p = id.getPath();
		if (p.equals("item.totem.use")) return Slot.TOTEM;
		if (p.equals("item.shield.break")) return Slot.SHIELD_BREAK;
		if (p.startsWith("item.mace.smash")) return Slot.MACE_HIT;
		return null;
	}

	/** Called for every sound the game plays. Returns true if we played our own sound instead. */
	public static boolean tryReplace(SoundInstance sound) {
		try {
			Slot slot = slotFor(sound.getId());
			if (slot == null) return false;
			Config cfg = Config.get();
			String file = slot.get(cfg);
			if (file == null) return false;

			MinecraftClient mc = MinecraftClient.getInstance();
			float gain = cfg.customSoundVolume * mc.options.getSoundVolume(sound.getCategory());
			if (!sound.isRelative() && mc.player != null) {
				double dx = sound.getX() - mc.player.getX();
				double dy = sound.getY() - mc.player.getY();
				double dz = sound.getZ() - mc.player.getZ();
				double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
				gain *= (float) Math.max(0.0, 1.0 - dist / HEAR_DISTANCE);
			}
			if (gain <= 0.001f) return true; // too far away: stay silent, like vanilla would
			return play(soundsDir().resolve(file), gain);
		} catch (Throwable t) {
			DeflinkClient.LOGGER.warn("Custom sound failed, using the normal one", t);
			return false;
		}
	}

	/** Test button in the menu. */
	public static boolean preview(Slot slot) {
		String file = slot.get(Config.get());
		if (file == null) return false;
		float master = MinecraftClient.getInstance().options.getSoundVolume(SoundCategory.MASTER);
		return play(soundsDir().resolve(file), Config.get().customSoundVolume * Math.max(master, 0.2f));
	}

	private static boolean play(Path path, float gain) {
		if (!Files.isRegularFile(path)) return false;
		while (AL10.alGetError() != AL10.AL_NO_ERROR) {} // an old error from something else is not ours
		int buffer = buffer(path);
		if (buffer == 0) return false;
		int source = AL10.alGenSources();
		if (AL10.alGetError() != AL10.AL_NO_ERROR || source == 0) return false;
		AL10.alSourcei(source, AL10.AL_BUFFER, buffer);
		AL10.alSourcei(source, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE);
		AL10.alSource3f(source, AL10.AL_POSITION, 0f, 0f, 0f);
		AL10.alSourcef(source, AL10.AL_GAIN, Math.min(gain, 2f));
		AL10.alSourcePlay(source);
		playing.add(source);
		return true;
	}

	/** A file from our folder, at any pitch. */
	public static boolean playFile(String name, float gain, float pitch) {
		if (!play(soundsDir().resolve(Path.of(name).getFileName()), gain)) return false;
		AL10.alSourcef(playing.get(playing.size() - 1), AL10.AL_PITCH, Math.max(0.5f, Math.min(2, pitch)));
		return true;
	}

	// ------------------------------------------------------------ songs

	public static Path songsDir() { return Config.dataDir().resolve("music"); }

	/** Loads a whole song (not on the game thread). 0 = can't. */
	public static int song(String name) {
		try {
			byte[] b = Files.readAllBytes(songsDir().resolve(Path.of(name).getFileName()));
			String n = name.toLowerCase(Locale.ROOT);
			int buf = AL10.alGenBuffers();
			boolean ok;
			if (n.endsWith(".mp3")) {
				Object[] r = Soundboard.mp3Raw(b, 420);
				ok = r != null;
				if (ok) {
					short[] s = (short[]) r[0];
					ShortBuffer sb = MemoryUtil.memAllocShort(s.length);
					try { sb.put(s).flip(); AL10.alBufferData(buf, (Integer) r[1] == 1 ? AL10.AL_FORMAT_MONO16 : AL10.AL_FORMAT_STEREO16, sb, (Integer) r[2]); } finally { MemoryUtil.memFree(sb); }
				}
			} else ok = n.endsWith(".wav") ? loadWav(buf, b) : loadOgg(buf, b);
			if (ok) return buf;
			AL10.alDeleteBuffers(buf);
		} catch (Throwable t) { DeflinkClient.LOGGER.warn("Song {} can't be read", name, t); }
		return 0;
	}

	public static int loop(int buffer, float gain) {
		int s = AL10.alGenSources();
		AL10.alSourcei(s, AL10.AL_BUFFER, buffer);
		AL10.alSourcei(s, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE);
		AL10.alSourcei(s, AL10.AL_LOOPING, AL10.AL_TRUE);
		AL10.alSourcef(s, AL10.AL_GAIN, gain);
		AL10.alSourcePlay(s);
		return s;
	}

	/** false = the source is gone (the sound engine restarted). */
	public static boolean volume(int s, float gain) { if (!AL10.alIsSource(s)) return false; AL10.alSourcef(s, AL10.AL_GAIN, gain); return true; }

	/** buffer -1 = the one the source plays. */
	public static void free(int s, int buffer) {
		if (s != 0 && AL10.alIsSource(s)) { if (buffer < 0) buffer = AL10.alGetSourcei(s, AL10.AL_BUFFER); AL10.alSourceStop(s); AL10.alDeleteSources(s); }
		if (buffer > 0 && AL10.alIsBuffer(buffer)) AL10.alDeleteBuffers(buffer);
	}

	/** The system's file window, off the game thread; then runs on the game thread with the file, or null. */
	public static void choose(String title, String kinds, Consumer<Path> then) {
		Thread t = new Thread(() -> {
			String f = null;
			try (MemoryStack stack = MemoryStack.stackPush()) {
				String[] k = kinds.split(" ");
				PointerBuffer p = stack.mallocPointer(k.length);
				for (String q : k) p.put(stack.UTF8(q));
				p.flip();
				f = org.lwjgl.util.tinyfd.TinyFileDialogs.tinyfd_openFileDialog(title, "", p, kinds, false);
			} catch (Throwable e) { DeflinkClient.LOGGER.warn("File picker not available", e); }
			String g = f;
			MinecraftClient.getInstance().execute(() -> then.accept(g == null ? null : Path.of(g)));
		}, "Deflink file picker");
		t.setDaemon(true);
		t.start();
	}

	/** Frees finished sounds. Called every client tick. */
	public static void tick() {
		if (playing.isEmpty()) return;
		Iterator<Integer> it = playing.iterator();
		while (it.hasNext()) {
			int src = it.next();
			if (!AL10.alIsSource(src)) { it.remove(); continue; } // the sound engine was restarted
			if (AL10.alGetSourcei(src, AL10.AL_SOURCE_STATE) != AL10.AL_PLAYING) {
				AL10.alDeleteSources(src);
				it.remove();
			}
		}
	}

	private static int buffer(Path path) {
		String key;
		try {
			key = path.toAbsolutePath() + "@" + Files.getLastModifiedTime(path).toMillis();
		} catch (Exception e) {
			return 0;
		}
		Integer cached = buffers.get(key);
		// after F3+T or a new audio device the old ones are gone
		if (cached != null && AL10.alIsBuffer(cached)) return cached;
		int buf = load(path);
		if (buf != 0) buffers.put(key, buf);
		return buf;
	}

	private static int load(Path path) {
		String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
		try {
			byte[] bytes = Files.readAllBytes(path);
			int buf = AL10.alGenBuffers();
			boolean ok = name.endsWith(".wav") ? loadWav(buf, bytes) : loadOgg(buf, bytes);
			if (!ok || AL10.alGetError() != AL10.AL_NO_ERROR) {
				AL10.alDeleteBuffers(buf);
				DeflinkClient.LOGGER.warn("Could not load sound {}", path);
				return 0;
			}
			return buf;
		} catch (Exception e) {
			DeflinkClient.LOGGER.warn("Could not read sound {}", path, e);
			return 0;
		}
	}

	private static boolean loadOgg(int buf, byte[] bytes) {
		ByteBuffer data = MemoryUtil.memAlloc(bytes.length);
		try (MemoryStack stack = MemoryStack.stackPush()) {
			data.put(bytes).flip();
			IntBuffer channels = stack.mallocInt(1);
			IntBuffer rate = stack.mallocInt(1);
			ShortBuffer pcm = STBVorbis.stb_vorbis_decode_memory(data, channels, rate);
			if (pcm == null) return false;
			try {
				int format = channels.get(0) == 1 ? AL10.AL_FORMAT_MONO16 : AL10.AL_FORMAT_STEREO16;
				if (channels.get(0) > 2) return false;
				AL10.alBufferData(buf, format, pcm, rate.get(0));
			} finally {
				LibCStdlib.free(pcm);
			}
			return true;
		} finally {
			MemoryUtil.memFree(data);
		}
	}

	private static boolean loadWav(int buf, byte[] b) {
		ByteBuffer bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
		if (b.length < 12 || !"RIFF".equals(new String(b, 0, 4)) || !"WAVE".equals(new String(b, 8, 4))) return false;
		int pos = 12, fmt = -1, channels = 0, rate = 0, bits = 0, dataOff = -1, dataLen = 0;
		while (pos + 8 <= b.length) {
			String id = new String(b, pos, 4);
			int size = bb.getInt(pos + 4);
			if (size < 0) break;
			if (id.equals("fmt ")) {
				fmt = bb.getShort(pos + 8) & 0xFFFF;
				channels = bb.getShort(pos + 10);
				rate = bb.getInt(pos + 12);
				bits = bb.getShort(pos + 22);
			} else if (id.equals("data")) {
				dataOff = pos + 8;
				dataLen = Math.min(size, b.length - dataOff);
				break;
			}
			pos += 8 + size + (size & 1);
		}
		if (fmt != 1 || dataOff < 0 || (bits != 8 && bits != 16) || channels < 1 || channels > 2) return false;
		int format = channels == 1
				? (bits == 8 ? AL10.AL_FORMAT_MONO8 : AL10.AL_FORMAT_MONO16)
				: (bits == 8 ? AL10.AL_FORMAT_STEREO8 : AL10.AL_FORMAT_STEREO16);
		ByteBuffer pcm = MemoryUtil.memAlloc(dataLen);
		try {
			pcm.put(b, dataOff, dataLen).flip();
			AL10.alBufferData(buf, format, pcm, rate);
		} finally {
			MemoryUtil.memFree(pcm);
		}
		return true;
	}

	// ------------------------------------------------------------ upload

	/**
	 * Opens the system file picker (on a background thread), copies the chosen file into
	 * the Deflink folder and saves it in the config. The callback gets a status message.
	 */
	public static void pickFile(Slot slot, Consumer<String> done) {
		Thread t = new Thread(() -> {
			String chosen = openDialog();
			MinecraftClient.getInstance().execute(() -> {
				if (chosen == null) {
					done.accept(null);
					return;
				}
				done.accept(install(slot, Path.of(chosen)));
			});
		}, "Deflink file picker");
		t.setDaemon(true);
		t.start();
	}

	/** Copies a sound file into our folder. Returns a message for the menu. */
	public static String install(Slot slot, Path source) {
		String name = source.getFileName().toString();
		String lower = name.toLowerCase(Locale.ROOT);
		if (!lower.endsWith(".ogg") && !lower.endsWith(".wav")) return "Only .ogg and .wav files work";
		try {
			Files.createDirectories(soundsDir());
			String ext = lower.substring(lower.lastIndexOf('.'));
			String target = slot.fileKey + ext;
			Files.copy(source, soundsDir().resolve(target), StandardCopyOption.REPLACE_EXISTING);
			Config cfg = Config.get();
			slot.set(cfg, target);
			Config.save();
			buffers.clear();
			if (buffer(soundsDir().resolve(target)) == 0) {
				slot.set(cfg, null);
				Config.save();
				return "That file could not be read (use 16-bit .wav or .ogg)";
			}
			return slot.label + ": " + name;
		} catch (Exception e) {
			DeflinkClient.LOGGER.warn("Could not copy sound", e);
			return "Could not copy the file";
		}
	}

	public static void reset(Slot slot) {
		slot.set(Config.get(), null);
		Config.save();
	}

	/** Uses LWJGL TinyFileDialogs through reflection, so the mod still loads if it is missing. */
	private static String openDialog() {
		try {
			Class<?> tfd = Class.forName("org.lwjgl.util.tinyfd.TinyFileDialogs");
			Method m = tfd.getMethod("tinyfd_openFileDialog",
					CharSequence.class, CharSequence.class, PointerBuffer.class, CharSequence.class, boolean.class);
			try (MemoryStack stack = MemoryStack.stackPush()) {
				PointerBuffer filters = stack.mallocPointer(2);
				filters.put(stack.UTF8("*.ogg"));
				filters.put(stack.UTF8("*.wav"));
				filters.flip();
				return (String) m.invoke(null, "Choose a sound (.ogg or .wav)", "", filters, "Sound files", false);
			}
		} catch (Throwable t) {
			DeflinkClient.LOGGER.warn("File picker not available", t);
			return null;
		}
	}

	public static boolean filePickerAvailable() {
		try {
			Class.forName("org.lwjgl.util.tinyfd.TinyFileDialogs");
			return true;
		} catch (Throwable t) {
			return false;
		}
	}
}
