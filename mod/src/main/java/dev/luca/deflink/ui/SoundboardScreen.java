package dev.luca.deflink.ui;

import dev.luca.deflink.config.Config;
import dev.luca.deflink.sound.Soundboard;
import dev.luca.deflink.team.Voice;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.List;

/** Soundboard: press a sound, everyone in the call hears it (and people on Simple Voice Chat too). */
public class SoundboardScreen extends PanelScreen {
	private String status = "";
	private int page = 0;

	public SoundboardScreen(Screen parent) {
		super("Soundboard", parent, 340, 250);
	}

	@Override
	protected void init() {
		super.init();
		Config c = Config.get();
		int x = px + 10, w = pw - 20, y = py + 44;
		List<String> sounds = Soundboard.list();
		int cols = 3, bw = (w - (cols - 1) * 4) / cols;
		int rows = Math.max(1, (ph - 38 - 80) / 22), perPage = rows * cols;
		int pages = Math.max(1, (sounds.size() + perPage - 1) / perPage);
		page = Math.min(page, pages - 1);
		for (int i = page * perPage; i < Math.min(sounds.size(), (page + 1) * perPage); i++) {
			int k = i - page * perPage;
			String n = sounds.get(i);
			int bx = x + (k % cols) * (bw + 4), by = y + (k / cols) * 22;
			button(bx, by, bw - 16, textRenderer.trimToWidth(n, bw - 22), () -> {
				Soundboard.play(n);
				status = Voice.inCall ? "Playing \"" + n + "\"" : "Playing \"" + n + "\" (join the call so others hear it)";
			});
			button(bx + bw - 15, by, 15, "×", () -> { Soundboard.delete(n); status = "Removed \"" + n + "\""; rebuild(); });
		}
		if (pages > 1) {
			button(x, py + ph - 74, 20, "<", () -> { page = Math.max(0, page - 1); rebuild(); });
			button(x + 24, py + ph - 74, 20, ">", () -> { page = Math.min(pages - 1, page + 1); rebuild(); });
		}
		int by = py + ph - 50;
		button(x, by, 90, "Add sound…", () -> {
			if (picking) return;
			picking = true;
			// on its own thread: the file window and reading the sound would freeze the game
			Thread t = new Thread(() -> {
				String r;
				try { r = Soundboard.importWithPicker(); } finally { picking = false; }
				client.execute(() -> { if (!r.isEmpty()) status = r; if (client.currentScreen == this) rebuild(); });
			}, "Deflink sound import");
			t.setDaemon(true);
			t.start();
		});
		button(x + 94, by, 60, "Stop", Soundboard::stop);
		button(x + 158, by, w - 158, "For others: " + Math.round(c.soundboardVolume * 100) + "%", () -> {
			c.soundboardVolume = c.soundboardVolume >= 1.0f ? 0.2f : Math.round((c.soundboardVolume + 0.2f) * 10) / 10f;
			Config.save();
			rebuild();
		});
		button(x, by + 24, 154, "For me: " + Math.round(c.soundboardSelf * 100) + "%", () -> {
			c.soundboardSelf = c.soundboardSelf >= 1.0f ? 0f : Math.round((c.soundboardSelf + 0.25f) * 100) / 100f;
			Config.save();
			rebuild();
		});
		button(x + 158, by + 24, w - 158, "Done", this::close);
	}

	private static volatile boolean picking;

	private void rebuild() { clearAndInit(); }

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		super.render(ctx, mouseX, mouseY, delta);
		int x = px + 10;
		if (Soundboard.list().isEmpty())
			ctx.drawCenteredTextWithShadow(textRenderer, "No sounds yet. Add an .mp3, .ogg or .wav (up to 3 minutes).", px + pw / 2, py + 80, MUT);
		String s = Soundboard.playing() ? "♪ " + Soundboard.current() : status;
		if (!s.isEmpty()) ctx.drawText(textRenderer, textRenderer.trimToWidth(s, pw - 70), x + 50, py + ph - 68, Soundboard.playing() ? GOOD : MUT, false);
		boolean svc = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("voicechat");
		String note = Voice.inCall ? (svc ? "Plays in the Deflink call and in Simple Voice Chat" : "Plays in the Deflink call")
				: svc ? "Not in a Deflink call: plays in Simple Voice Chat" : "Not in a call: only you hear it";
		ctx.drawText(textRenderer, textRenderer.trimToWidth(note, pw - 20), x, py + 33, DIM, false);
	}
}
