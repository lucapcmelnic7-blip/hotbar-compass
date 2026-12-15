package dev.defynex.worldsmith.client;

import dev.defynex.worldsmith.Worldsmith;
import net.minecraft.client.MinecraftClient;
import net.minecraft.sound.SoundCategory;
import org.lwjgl.openal.AL10;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.libc.LibCStdlib;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/** Dimension music from the server's sounds folder: decoded once, looped by OpenAL with no gap, faded in and out. */
public final class Audio {
	private Audio() {}

	private static final Map<String, Integer> buffers = new HashMap<>();
	private static String wanted = "";
	private static float wantedVolume = 0.8f;
	private static int source = 0, fadingOut = 0;
	private static String playing = "";
	private static float gain = 0f, outGain = 0f;

	private static String base = "";
	private static String forced = null;

	public static void music(String name, float volume) {
		String n = name == null ? "" : name;
		if (!n.equals(base)) forced = null; // a new dimension's music cancels an effect's override
		base = n;
		wantedVolume = volume <= 0 ? 0.8f : volume;
		wanted = forced != null ? forced : base;
	}

	/** Music from an effect: a sound name, "" for silence, or null to go back to the dimension's music. */
	public static void force(String name) {
		forced = name;
		wanted = forced != null ? forced : base;
		if (forced != null && !forced.isEmpty()) SoundCache.want(forced);
	}

	public static void stopAll() {
		wanted = "";
		base = "";
		forced = null;
		kill(source);
		kill(fadingOut);
		source = fadingOut = 0;
		playing = "";
	}

	private static void kill(int src) {
		if (src == 0) return;
		try { AL10.alSourceStop(src); AL10.alDeleteSources(src); } catch (Throwable ignored) {}
	}

	private static float volumeScale() {
		var o = MinecraftClient.getInstance().options;
		return o.getSoundVolume(SoundCategory.MASTER) * o.getSoundVolume(SoundCategory.MUSIC);
	}

	public static void tick() {
		try {
			if (!wanted.equals(playing)) {
				// old track fades out while the new one fades in
				kill(fadingOut);
				fadingOut = source;
				outGain = gain;
				source = 0;
				gain = 0f;
				playing = wanted;
				if (!wanted.isEmpty()) {
					Path f = SoundCache.file(wanted);
					if (f == null) { playing = ""; SoundCache.want(wanted); }
					else source = start(f);
				}
			}
			float scale = volumeScale();
			if (source != 0) {
				gain = Math.min(1f, gain + 0.02f);
				AL10.alSourcef(source, AL10.AL_GAIN, gain * wantedVolume * scale);
			}
			if (fadingOut != 0) {
				outGain -= 0.03f;
				if (outGain <= 0) { kill(fadingOut); fadingOut = 0; }
				else AL10.alSourcef(fadingOut, AL10.AL_GAIN, outGain * wantedVolume * scale);
			}
		} catch (Throwable t) {
			Worldsmith.LOGGER.warn("Music error", t);
			stopAll();
		}
	}

	private static int start(Path f) {
		Integer buf = buffers.get(f.toString());
		if (buf == null) {
			buf = load(f);
			if (buf == 0) return 0;
			buffers.put(f.toString(), buf);
		}
		int src = AL10.alGenSources();
		AL10.alSourcei(src, AL10.AL_BUFFER, buf);
		AL10.alSourcei(src, AL10.AL_LOOPING, AL10.AL_TRUE);
		AL10.alSourcei(src, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE);
		AL10.alSource3f(src, AL10.AL_POSITION, 0f, 0f, 0f);
		AL10.alSourcef(src, AL10.AL_GAIN, 0f);
		AL10.alSourcePlay(src);
		return src;
	}

	private static int load(Path path) {
		try {
			byte[] bytes = Files.readAllBytes(path);
			ByteBuffer data = MemoryUtil.memAlloc(bytes.length);
			try (MemoryStack stack = MemoryStack.stackPush()) {
				data.put(bytes).flip();
				IntBuffer channels = stack.mallocInt(1), rate = stack.mallocInt(1);
				ShortBuffer pcm = STBVorbis.stb_vorbis_decode_memory(data, channels, rate);
				if (pcm == null || channels.get(0) > 2) return 0;
				try {
					int buf = AL10.alGenBuffers();
					AL10.alBufferData(buf, channels.get(0) == 1 ? AL10.AL_FORMAT_MONO16 : AL10.AL_FORMAT_STEREO16, pcm, rate.get(0));
					return buf;
				} finally {
					LibCStdlib.free(pcm);
				}
			} finally {
				MemoryUtil.memFree(data);
			}
		} catch (Exception e) {
			Worldsmith.LOGGER.warn("Could not load music {}", path, e);
			return 0;
		}
	}
}
