package dev.luca.deflink.ui;

import com.google.gson.JsonObject;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.net.Wire;
import dev.luca.deflink.team.Docs;
import dev.luca.deflink.team.Photos;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import org.lwjgl.glfw.GLFW;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** The photo album: a wall of pictures, and one big with its place, date and who was there. */
final class AlbumView extends View {
	private static String open;
	private static long openAt;
	private TextFieldWidget title;

	static void open(String id) { open = id; openAt = System.currentTimeMillis(); }

	@Override
	void init() {
		title = null;
		Docs.Doc d = open == null ? null : Docs.get("photo", open);
		if (d == null) { open = null; return; }
		if (d.by().equals(ts().myUuid()) || ts().isAdmin()) {
			title = s.field(x, y + h - 19, Math.min(220, w / 2), Wire.str(d.d(), "title", ""), "Give it a title...");
			title.setMaxLength(60);
		}
	}

	private void saveTitle() {
		Docs.Doc d = open == null ? null : Docs.get("photo", open);
		if (d == null || title == null || title.getText().equals(Wire.str(d.d(), "title", ""))) return;
		JsonObject o = d.d().deepCopy();
		o.addProperty("title", title.getText().trim());
		Docs.put("photo", d.id(), o);
	}

	/** Draws a photo filling a box (cropped, never stretched). */
	static void picture(DrawContext ctx, Docs.Doc d, int px, int py, int pw, int ph, boolean small) {
		ctx.fill(px, py, px + pw, py + ph, 0xFF08080A);
		Photos.Pic p = Photos.get(d.id(), small);
		if (p == null || p.id() == null) {
			var t = net.minecraft.client.MinecraftClient.getInstance().textRenderer;
			ctx.drawCenteredTextWithShadow(t, p == null ? "Loading..." : "Not available", px + pw / 2, py + ph / 2 - 4, DIM);
			return;
		}
		int sw = p.w(), sh = p.h(), sx = 0, sy = 0;
		if (sw * ph > sh * pw) { int n = sh * pw / ph; sx = (sw - n) / 2; sw = n; } else { int n = sw * ph / pw; sy = (sh - n) / 2; sh = n; }
		ctx.drawTexture(RenderPipelines.GUI_TEXTURED, p.id(), px + 1, py + 1, sx, sy, pw - 2, ph - 2, sw, sh, p.w(), p.h());
	}

	private void step(int dir) {
		List<Docs.Doc> l = Docs.of("photo");
		for (int i = 0; i < l.size(); i++) if (l.get(i).id().equals(open)) { saveTitle(); open(l.get(Math.floorMod(i + dir, l.size())).id()); s.reopen(); return; }
	}

	@Override
	boolean key(KeyInput k) {
		if (open == null) return false;
		if (title != null && title.isFocused()) {
			if (k.key() == GLFW.GLFW_KEY_ENTER) { saveTitle(); title.setFocused(false); return true; }
			return false;
		}
		switch (k.key()) {
			case GLFW.GLFW_KEY_LEFT -> { step(-1); return true; }
			case GLFW.GLFW_KEY_RIGHT -> { step(1); return true; }
			case GLFW.GLFW_KEY_ESCAPE -> { saveTitle(); open = null; s.reopen(); return true; }
			default -> { return false; }
		}
	}

	@Override
	void draw(DrawContext ctx) {
		List<Docs.Doc> l = Docs.of("photo");
		if (open != null) { one(ctx, l); return; }
		String key = DeflinkClient.photoKey.getBoundKeyLocalizedText().getString();
		text(ctx, l.size() + " photo" + (l.size() == 1 ? "" : "s") + "  ·  " + key + " while playing adds one, hold it for a group photo", x, y + 5, w - 200, MUT);
		btn(ctx, x + w - 84, y, 84, 18, "Take a photo", null, Theme.ACC, () -> Photos.take(""));
		btn(ctx, x + w - 172, y, 84, 18, "Group photo", null, 0, dev.luca.deflink.team.GroupPhoto::start);
		if (l.isEmpty()) { empty(ctx, "minecraft:painting", "The album is empty", "Photos are kept with the place, the date and which teammates were there. Everyone in the team sees them."); return; }
		int top = y + 24, cols = Math.max(2, w / 170), gap = 6, cw = (w - gap * (cols - 1)) / cols, ih = cw * 9 / 16, rh = ih + 24 + gap;
		ctx.enableScissor(x - 2, top, x + w + 2, y + h);
		for (int i = 0; i < l.size(); i++) {
			int cx = x + i % cols * (cw + gap), cy = top + i / cols * rh - Math.round(scroll);
			if (cy > y + h || cy + rh < top) continue;
			Docs.Doc d = l.get(i);
			float f = hover("ph" + d.id(), over(cx, cy, cw, ih + 24));
			int up = Math.round(f * 2);
			Theme.card(ctx, cx, cy - up, cx + cw, cy + ih + 24 - up, f);
			picture(ctx, d, cx + 2, cy + 2 - up, cw - 4, ih, true);
			String t = Wire.str(d.d(), "title", "");
			text(ctx, t.isEmpty() ? (Wire.bool(d.d(), "group") ? "Group photo, " : "") + Photos.place(d) : t, cx + 5, cy + ih + 5 - up, cw - 10, TXT);
			text(ctx, d.name() + "  ·  " + ago(Docs.mine(d.time())), cx + 5, cy + ih + 14 - up, cw - 10, DIM);
			area(cx, cy, cw, ih + 24, () -> { open(d.id()); s.reopen(); });
		}
		ctx.disableScissor();
		content = (l.size() + cols - 1) / cols * rh + 24;
	}

	private static final SimpleDateFormat DATE = new SimpleDateFormat("d MMM yyyy, HH:mm", Locale.ENGLISH);

	private void one(DrawContext ctx, List<Docs.Doc> l) {
		content = 0;
		Docs.Doc d = Docs.get("photo", open);
		if (d == null) { open = null; return; }
		int ph = h - 44, pw = Math.min(w, ph * Math.max(1, Wire.num(d.d(), "w", 16)) / Math.max(1, Wire.num(d.d(), "h", 9)));
		ph = pw * Math.max(1, Wire.num(d.d(), "h", 9)) / Math.max(1, Wire.num(d.d(), "w", 16));
		int px = x + (w - pw) / 2;
		float in = Theme.in(openAt, 180);
		int g = Math.round((1 - in) * 8);
		picture(ctx, d, px + g, y + g, pw - 2 * g, ph - 2 * g, false);
		area(px, y, pw, ph, () -> { saveTitle(); open = null; s.reopen(); });
		if (l.size() > 1) {
			btn(ctx, x + 2, y + ph / 2 - 12, 16, 24, "‹", null, 0, () -> step(-1));
			btn(ctx, x + w - 18, y + ph / 2 - 12, 16, 24, "›", null, 0, () -> step(1));
		}
		int ty = y + h - 40;
		String who = "";
		if (d.d().has("with")) { List<String> n = new ArrayList<>(); for (var e : d.d().getAsJsonArray("with")) n.add(e.getAsString()); if (!n.isEmpty()) who = "  ·  with " + String.join(", ", n); }
		text(ctx, "by " + d.name() + who, x, ty, w, TXT);
		text(ctx, DATE.format(new Date(Docs.mine(d.time()))) + "  ·  " + Photos.place(d) + "  ·  " + Wire.num(d.d(), "x", 0) + " " + Wire.num(d.d(), "y", 0) + " " + Wire.num(d.d(), "z", 0), x, ty + 10, w, MUT);
		int bx = x + w;
		btn(ctx, bx -= 46, y + h - 19, 46, 18, "Back", null, 0, () -> { saveTitle(); open = null; s.reopen(); });
		if (Docs.mayRemove("photo", d)) btn(ctx, bx -= 53, y + h - 19, 50, 18, "Delete", null, 0, () -> s.confirm("Delete this photo?", "It's removed for the whole team.", () -> { Docs.remove("photo", d.id()); open = null; }));
		btn(ctx, bx -= 63, y + h - 19, 60, 18, "Save file", null, 0, () -> Docs.file(d.id(), data -> {
			if (data == null) return;
			try {
				var dir = net.fabricmc.loader.api.FabricLoader.getInstance().getGameDir().resolve("screenshots");
				java.nio.file.Files.createDirectories(dir);
				java.nio.file.Files.write(dir.resolve("deflink_" + d.id() + ".jpg"), data);
				ts().notice("Saved in your screenshots folder");
			} catch (Exception e) { ts().notice("Couldn't save it"); }
		}));
		if (title != null) btn(ctx, title.getX() + title.getWidth() + 8, y + h - 19, 36, 18, "Set", null, 0, this::saveTitle);
	}
}
