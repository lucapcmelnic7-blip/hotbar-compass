package dev.luca.deflink.team;

import com.google.gson.JsonObject;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.hud.Circles;
import dev.luca.deflink.hud.Project;
import dev.luca.deflink.hud.TeamHud;
import dev.luca.deflink.net.StandIn;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.net.Wire;
import dev.luca.deflink.opus.OpusApplication;
import dev.luca.deflink.opus.OpusDecoder;
import dev.luca.deflink.opus.OpusEncoder;
import dev.luca.deflink.opus.OpusSignal;
import dev.luca.deflink.ui.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.math.Vec3d;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.TargetDataLine;
import java.io.ByteArrayOutputStream;

/**
 * Voice notes left at a spot in the world: hold the key, talk, let go. Teammates see a floating note there and press the
 * key while looking at it to listen. They stay until someone deletes them.
 * File: "DN", then every 20 ms Opus packet with a 2-byte length.
 */
public final class VoiceNotes {
	private VoiceNotes() {}

	private static final int RATE = 48_000, FRAME = 960, MAX_SECONDS = 90;

	private static volatile boolean recording;
	private static volatile float level;
	private static long pressedAt, recordAt;
	private static boolean wasDown;
	private static volatile String playing = "";
	private static volatile long playAt;
	private static volatile int playId;
	private static Docs.Doc aimed;

	public static boolean recording() { return recording; }
	public static String playing() { return playing; }
	/** Seconds into the note that's playing. */
	public static float playedSeconds() { return playing.isEmpty() ? 0 : (System.currentTimeMillis() - playAt) / 1000f; }

	private static Vec3d pos(Docs.Doc d) { return new Vec3d(Wire.dbl(d.d(), "x", 0), Wire.dbl(d.d(), "y", 0), Wire.dbl(d.d(), "z", 0)); }

	public static boolean heard(Docs.Doc d) {
		String me = TeamStore.get().myUuid();
		return d.by().equals(me) || d.d().has("heard") && d.d().getAsJsonObject("heard").has(me);
	}

	public static String where(Docs.Doc d) {
		String dim = Wire.str(d.d(), "dim", "").replace("minecraft:", "").replace("the_", "");
		return Math.round(Wire.dbl(d.d(), "x", 0)) + " " + Math.round(Wire.dbl(d.d(), "y", 0)) + " " + Math.round(Wire.dbl(d.d(), "z", 0)) + (dim.equals("overworld") ? "" : " · " + dim);
	}

	static boolean here(Docs.Doc d, MinecraftClient mc) {
		return mc.world != null && Wire.str(d.d(), "dim", "").equals(mc.world.getRegistryKey().getValue().toString())
				&& TeamHud.sameServer(Wire.str(d.d(), "srv", ""), StateSender.currentServer(mc));
	}

	/** Every tick: the key. */
	public static void tick(MinecraftClient mc) {
		boolean down = mc.player != null && mc.currentScreen == null && DeflinkClient.held(DeflinkClient.noteKey);
		long now = System.currentTimeMillis();
		if (down && !wasDown) pressedAt = now;
		if (down && !recording && now - pressedAt > 300 && pressedAt > 0) {
			pressedAt = 0; // once per press
			if (!TeamClient.get().isOnline()) TeamStore.get().notice("Voice notes need your team");
			else record();
		}
		if (!down && wasDown) {
			if (recording) recording = false; // the thread finishes and saves
			else if (now - pressedAt <= 300) {
				if (aimed != null) { if (playing.equals(aimed.id())) stopPlaying(); else play(aimed); }
				else TeamStore.get().notice("Hold " + DeflinkClient.noteKey.getBoundKeyLocalizedText().getString() + " to leave a voice note here");
			}
		}
		wasDown = down;
		if (recording && now - recordAt > MAX_SECONDS * 1000L) recording = false;
		if (mc.player == null) recording = false;
	}

	private static void record() {
		MinecraftClient mc = MinecraftClient.getInstance();
		Vec3d at = mc.player.getEyePos();
		JsonObject d = new JsonObject();
		d.addProperty("x", Math.round(at.x * 10) / 10.0);
		d.addProperty("y", Math.round(at.y * 10) / 10.0);
		d.addProperty("z", Math.round(at.z * 10) / 10.0);
		d.addProperty("dim", mc.world.getRegistryKey().getValue().toString());
		d.addProperty("srv", StateSender.currentServer(mc));
		recording = true;
		recordAt = System.currentTimeMillis();
		StandIn.background(() -> {
			TargetDataLine line = null;
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			int frames = 0;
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
				while (recording) {
					int got = 0;
					while (got < buf.length && recording) { int n = line.read(buf, got, buf.length - got); if (n > 0) got += n; }
					if (got < buf.length) break;
					long sum = 0;
					for (int i = 0; i < FRAME; i++) {
						int s = Math.max(-32768, Math.min(32767, Math.round((short) (buf[i * 2] & 255 | buf[i * 2 + 1] << 8) * gain)));
						pcm[i] = (short) s;
						sum += (long) s * s;
					}
					level = (float) Math.min(1, Math.sqrt(sum / (double) FRAME) / 6000);
					int len = enc.encode(pcm, 0, FRAME, pkt, 0, pkt.length);
					out.write(len >> 8);
					out.write(len);
					out.write(pkt, 0, len);
					frames++;
				}
			} catch (Exception e) {
				DeflinkClient.LOGGER.warn("Voice note failed", e);
				mc.execute(() -> TeamStore.get().notice("No microphone found"));
				return;
			} finally {
				recording = false;
				level = 0;
				if (line != null) line.close();
			}
			float secs = frames / 50f;
			byte[] data = out.toByteArray();
			mc.execute(() -> {
				if (secs < 0.6f) { TeamStore.get().notice("Too short, nothing saved"); return; }
				String id = Docs.newId();
				d.addProperty("s", Math.round(secs * 10) / 10.0);
				Docs.putFile(id, data);
				Docs.put("note", id, d);
				TeamStore.get().notice("Voice note left here (" + Math.round(secs) + "s)");
			});
		});
	}

	public static void stopPlaying() { playId++; playing = ""; }

	public static void play(Docs.Doc d) {
		int my = ++playId;
		playing = d.id();
		playAt = System.currentTimeMillis();
		Docs.file(d.id(), data -> {
			if (my != playId) return;
			if (data == null) { playing = ""; TeamStore.get().notice("This voice note isn't on the host's PC any more"); return; }
			if (!heard(d)) Docs.heard(d.id());
			playAt = System.currentTimeMillis();
			StandIn.background(() -> {
				SourceDataLine line = null;
				try {
					AudioFormat f = new AudioFormat(RATE, 16, 1, true, false);
					line = AudioSystem.getSourceDataLine(f);
					line.open(f, FRAME * 2 * 12);
					line.start();
					OpusDecoder dec = new OpusDecoder(RATE, 1);
					short[] pcm = new short[FRAME * 6];
					byte[] b = new byte[FRAME * 12];
					float gain = Math.max(0.05f, Config.get().voiceVolume);
					int p = 2;
					while (p + 2 <= data.length && my == playId) {
						int len = (data[p] & 255) << 8 | data[p + 1] & 255;
						p += 2;
						if (len <= 0 || len > 1275 || p + len > data.length) break;
						int n = dec.decode(data, p, len, pcm, 0, FRAME, false);
						p += len;
						for (int i = 0; i < n; i++) { int s = Math.max(-32768, Math.min(32767, Math.round(pcm[i] * gain))); b[i * 2] = (byte) s; b[i * 2 + 1] = (byte) (s >> 8); }
						line.write(b, 0, n * 2);
					}
					if (my == playId) line.drain();
				} catch (Exception e) {
					DeflinkClient.LOGGER.warn("Can't play the voice note", e);
				} finally {
					if (line != null) line.close();
					if (my == playId) playing = "";
				}
			});
		});
	}

	// ------------------------------------------------------------------ on the HUD

	/** Notes floating at their spots, and the recording light. */
	public static void render(DrawContext ctx, TextRenderer tr, int w, int h) {
		MinecraftClient mc = MinecraftClient.getInstance();
		aimed = null;
		long now = System.currentTimeMillis();
		if (Config.get().showNotes && mc.player != null) {
			double best = 26;
			Vec3d eye = mc.player.getEyePos();
			for (Docs.Doc d : Docs.of("note")) {
				if (!here(d, mc)) continue;
				Vec3d p = pos(d);
				double dist = p.distanceTo(eye);
				if (dist > 64) continue;
				double[] s = Project.toScreen(p.add(0, Theme.moves() ? Math.sin(now / 600.0 + d.time()) * 0.06 : 0, 0), w, h);
				if (s == null) continue;
				float x = (float) s[0], y = (float) s[1];
				boolean heard = heard(d), on = d.id().equals(playing);
				double off = Math.hypot(x - w / 2.0, y - h / 2.0);
				boolean near = dist < 7 && off < 26;
				float r = (float) Math.max(4, Math.min(11, 34 / Math.max(3, dist)));
				int col = heard && !on ? 0x9AA0AA : Theme.ACC & 0xFFFFFF, a = dist > 40 ? (int) (255 * (64 - dist) / 24) : 255;
				if (!heard && Theme.moves()) { float ph = now % 1600 / 1600f; Circles.ring(ctx, x, y, r + ph * r, 1.2f, (int) (a * 0.6f * (1 - ph)) << 24 | col); }
				Circles.disc(ctx, x, y, r, a * 0xD0 / 255 << 24 | 0x14151A);
				Circles.ring(ctx, x, y, r, 1.3f, a << 24 | col);
				// little sound bars, moving while it plays
				int bars = 5;
				float bw = r / 5f;
				for (int i = 0; i < bars; i++) {
					double v = on ? 0.3 + 0.7 * Math.abs(Math.sin(now / 110.0 + i * 1.7)) : new double[]{0.35, 0.7, 1, 0.55, 0.3}[i];
					float bh = (float) (r * 0.62 * v);
					float bx = x + (i - 2) * bw * 1.45f;
					var m = ctx.getMatrices();
					m.pushMatrix();
					m.translate(bx - bw / 2, y - bh);
					m.scale(bw, bh * 2);
					ctx.fill(0, 0, 1, 1, a << 24 | col);
					m.popMatrix();
				}
				if (near && off < best) { best = off; aimed = d; }
				if (dist < 24 && off < 60) {
					String t = d.name() + " · " + Math.round(Wire.dbl(d.d(), "s", 0)) + "s";
					ctx.fill((int) x - tr.getWidth(t) / 2 - 3, (int) (y + r + 3), (int) x + tr.getWidth(t) / 2 + 3, (int) (y + r + 14), 0x90000000);
					ctx.drawText(tr, t, (int) x - tr.getWidth(t) / 2, (int) (y + r + 5), 0xFFE8E8EC, false);
				}
			}
			if (aimed != null && !recording) {
				String k = DeflinkClient.noteKey.getBoundKeyLocalizedText().getString();
				String t = aimed.id().equals(playing) ? "[" + k + "] Stop" : "[" + k + "] Listen";
				ctx.drawCenteredTextWithShadow(tr, t, w / 2, h / 2 + 34, Theme.ACC);
			}
		}
		if (recording) {
			String t = "Recording a voice note  " + String.format(java.util.Locale.ROOT, "%.1fs", (now - recordAt) / 1000f) + "  ·  let go to leave it here";
			int tw = tr.getWidth(t), x = w / 2 - tw / 2, y = h / 2 + 40;
			ctx.fill(x - 16, y - 5, x + tw + 6, y + 13, 0xB0000000);
			Circles.disc(ctx, x - 7, y + 4, 3 + level * 3, now / 400 % 2 == 0 ? 0xFFFF4040 : 0xFFB02020);
			ctx.drawText(tr, t, x, y, 0xFFFFFFFF, false);
			ctx.fill(x, y + 11, x + (int) (tw * level), y + 12, Theme.ACC);
		}
	}
}
