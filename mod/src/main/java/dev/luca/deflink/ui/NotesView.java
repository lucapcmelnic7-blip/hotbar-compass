package dev.luca.deflink.ui;

import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.net.Wire;
import dev.luca.deflink.team.Docs;
import dev.luca.deflink.team.VoiceNotes;
import net.minecraft.client.gui.DrawContext;

import java.util.List;

/** All voice notes left in the world. */
final class NotesView extends View {
	@Override
	void draw(DrawContext ctx) {
		String key = DeflinkClient.noteKey.getBoundKeyLocalizedText().getString();
		text(ctx, "Hold " + key + " in the world to leave a note where you stand. Look at one and tap " + key + " to listen.", x, y + 5, w - 124, MUT);
		Config c = Config.get();
		btn(ctx, x + w - 118, y, 118, 18, "Show in the world: " + (c.showNotes ? "yes" : "no"), null, c.showNotes ? Theme.ACC : 0, () -> { c.showNotes = !c.showNotes; Config.save(); });
		List<Docs.Doc> l = Docs.of("note");
		if (l.isEmpty()) { empty(ctx, "minecraft:goat_horn", "No voice notes yet", "Leave one at a base entrance, a trap or a shop: teammates hear it when they come by. They stay until someone deletes them."); return; }
		int top = y + 24, rh = 28, cols = w >= 560 ? 2 : 1, cw = (w - 6 * (cols - 1)) / cols;
		ctx.enableScissor(x - 2, top, x + w + 2, y + h);
		for (int i = 0; i < l.size(); i++) {
			Docs.Doc d = l.get(i);
			int cx = x + i % cols * (cw + 6), cy = top + i / cols * (rh + 4) - Math.round(scroll);
			if (cy > y + h || cy + rh < top) continue;
			boolean on = d.id().equals(VoiceNotes.playing()), heard = VoiceNotes.heard(d);
			Theme.card(ctx, cx, cy, cx + cw, cy + rh, hover("vn" + d.id(), over(cx, cy, cw, rh)) * 0.5f);
			if (!heard) ctx.fill(cx + 1, cy + 1, cx + 3, cy + rh - 1, Theme.ACC);
			head(ctx, d.by(), cx + 7, cy + 6, 16);
			float secs = (float) Wire.dbl(d.d(), "s", 0);
			text(ctx, d.name() + (heard ? "" : "  ·  new"), cx + 28, cy + 5, cw - 120, heard ? TXT : Theme.ACC);
			text(ctx, VoiceNotes.where(d) + "  ·  " + ago(Docs.mine(d.time())), cx + 28, cy + 16, cw - 120, DIM);
			btn(ctx, cx + cw - 84, cy + 5, 54, 18, on ? "■ Stop" : "▶ " + Math.round(secs) + "s", null, on ? Theme.ACC : 0, () -> { if (on) VoiceNotes.stopPlaying(); else VoiceNotes.play(d); });
			btn(ctx, cx + cw - 27, cy + 5, 20, 18, "×", null, 0, () -> s.confirm("Delete this voice note?", "It's removed for the whole team.", () -> Docs.remove("note", d.id())));
			if (on) ctx.fill(cx + 1, cy + rh - 3, cx + 1 + Math.round((cw - 2) * Math.min(1, VoiceNotes.playedSeconds() / Math.max(0.1f, secs))), cy + rh - 1, Theme.ACC);
		}
		ctx.disableScissor();
		content = (l.size() + cols - 1) / cols * (rh + 4) + 24;
	}
}
