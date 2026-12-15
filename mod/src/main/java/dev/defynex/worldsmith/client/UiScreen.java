package dev.defynex.worldsmith.client;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

import java.util.*;
import java.util.function.*;

/** Shared look and controls for Worldsmith screens: palette, rows, picker, buttons. */
abstract class UiScreen extends Screen {
	int px, py, pw, ph, cx, cy, cw, ch;
	int scroll = 0, contentHeight = 0;
	final List<Row> rows = new ArrayList<>();
	Row dragRow;
	Picker picker;
	TextFieldWidget searchField;

	UiScreen(Text title) { super(title); }

	abstract void changed();

	abstract void rebuild();

	/** Draws the rows clipped to the content area, with a scrollbar. */
	void drawRows(DrawContext ctx, int mx, int my) {
		ctx.enableScissor(cx, cy, cx + cw, cy + ch);
		int y = cy + 2 - scroll;
		for (Row r : rows) {
			r.y = y;
			r.layout(y);
			r.draw(ctx, mx, my);
			y += r.h + 4;
		}
		contentHeight = y + scroll - cy;
		ctx.disableScissor();
		if (contentHeight > ch) {
			int barH = Math.max(16, ch * ch / contentHeight), barY = cy + (int) ((ch - barH) * (scroll / (float) Math.max(1, contentHeight - ch)));
			ctx.fill(cx + cw - 2, barY, cx + cw, barY + barH, 0xFF4A4A52);
		}
	}

	boolean clickRows(double mx, double my) {
		if (mx >= cx && mx < cx + cw && my >= cy && my < cy + ch) {
			for (Row r : new ArrayList<>(rows)) {
				if (my >= r.y && my < r.y + r.h && r.click(mx, my)) { dragRow = r; return true; }
			}
		}
		return false;
	}

	/** Picker handling shared by screens. Returns true when the picker swallowed the click. */
	boolean pickerClick(double mx, double my) {
		if (picker == null) return false;
		int[] b = pickerBox();
		if (searchField.isMouseOver(mx, my)) { searchField.setFocused(true); setFocused(searchField); return true; }
		List<String> f = picker.filtered();
		int ly = b[1] + 46;
		for (int i = 0; i < 18 && i + picker.scroll < f.size(); i++) {
			int y = ly + i * 12;
			if (y + 12 > b[1] + b[3] - 6) break;
			if (mx >= b[0] + 8 && mx < b[0] + b[2] - 8 && my >= y && my < y + 12) {
				Consumer<String> d = picker.done;
				String v = f.get(i + picker.scroll);
				picker = null;
				d.accept(v);
				return true;
			}
		}
		if (mx < b[0] || mx > b[0] + b[2] || my < b[1] || my > b[1] + b[3]) picker = null;
		return true;
	}

	// palette
	static final int BG = 0xFF1C1C1F, SIDE = 0xFF161618, CARD = 0xFF222227, LINE = 0xFF2C2C33, ACC = 0xFFE89868, ACC_DIM = 0xFF8C5A3E,
			TXT = 0xFFEBECF0, MUT = 0xFF96989F, DIM = 0xFF64666E, TRACK = 0xFF3A3A42, RED = 0xFFE06060;

	TextFieldWidget textField(String value, int max, Consumer<String> onChange) {
		TextFieldWidget f = new TextFieldWidget(textRenderer, 0, 0, 100, 16, Text.empty());
		f.setMaxLength(max);
		f.setText(value == null ? "" : value);
		f.setCursorToStart(false);
		f.setChangedListener(onChange);
		f.visible = false;
		addDrawableChild(f);
		return f;
	}

	static String pct(double v) { return Math.round(v * 100) + "%"; }

	static String pretty(String id) {
		String s = id.startsWith("minecraft:") ? id.substring(10) : id;
		s = s.replace('_', ' ');
		return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}

	static String pretty(Enum<?> e) { return pretty(e.name().toLowerCase(Locale.ROOT)); }

	// ================================================================== picker overlay

	void openPicker(String title, List<String> options, Consumer<String> done) {
		picker = new Picker(title, options, done);
		searchField.setText("");
		setFocused(searchField);
		searchField.setFocused(true);
	}

	class Picker {
		final String title;
		final List<String> options;
		final Consumer<String> done;
		String query = "";
		int scroll = 0;

		Picker(String title, List<String> options, Consumer<String> done) {
			this.title = title;
			this.options = options;
			this.done = done;
		}

		List<String> filtered() {
			String q = query.toLowerCase(Locale.ROOT).trim();
			if (q.isEmpty()) return options;
			List<String> out = new ArrayList<>();
			for (String o : options) if (o.toLowerCase(Locale.ROOT).contains(q) || pretty(o).toLowerCase(Locale.ROOT).contains(q)) out.add(o);
			return out;
		}
	}

	int[] pickerBox() {
		int w = Math.min(300, pw - 40), h = Math.min(260, ph - 30);
		return new int[]{(width - w) / 2, (height - h) / 2, w, h};
	}

	// ================================================================== drawing helpers

	void flatButton(DrawContext ctx, int x, int y, int w, int h, String label, boolean enabled, int mx, int my, boolean danger) {
		boolean hov = enabled && mx >= x && mx < x + w && my >= y && my < y + h;
		ctx.fill(x, y, x + w, y + h, danger ? 0xFF4A2222 : hov ? 0xFF33333A : 0xFF2A2A30);
		ctx.fill(x, y + h - 1, x + w, y + h, hov ? ACC : 0xFF1A1A1E);
		int c = !enabled ? DIM : danger ? 0xFFFFB0B0 : hov ? TXT : 0xFFCFD1D6;
		String t = textRenderer.trimToWidth(label, w - 6);
		ctx.drawText(textRenderer, t, x + (w - textRenderer.getWidth(t)) / 2, y + (h - 8) / 2, c, false);
	}

	void selector(DrawContext ctx, int x, int y, int w, String value, int mx, int my) {
		boolean hov = mx >= x && mx < x + w && my >= y && my < y + 16;
		ctx.fill(x, y, x + w, y + 16, hov ? 0xFF2E2E35 : 0xFF26262B);
		ctx.drawText(textRenderer, "◀", x + 5, y + 4, hov && mx < x + w / 2 ? ACC : MUT, false);
		ctx.drawText(textRenderer, "▶", x + w - 11, y + 4, hov && mx >= x + w / 2 ? ACC : MUT, false);
		String t = textRenderer.trimToWidth(value, w - 32);
		ctx.drawText(textRenderer, t, x + (w - textRenderer.getWidth(t)) / 2, y + 4, TXT, false);
	}

	void drawTooltip(DrawContext ctx, String text, int mx, int my) {
		int w = textRenderer.getWidth(text) + 8;
		int x = mx + 8, y = my + 12;
		ctx.fill(x, y, x + w, y + 14, 0xF0101012);
		ctx.drawText(textRenderer, text, x + 4, y + 3, TXT, false);
	}

	int labelW() { return Math.min(130, cw * 2 / 5); }

	// ================================================================== rows

	abstract class Row {
		int y, h = 18;

		void layout(int y) {}

		abstract void draw(DrawContext ctx, int mx, int my);

		boolean click(double mx, double my) { return false; }

		boolean drag(double mx, double my) { return false; }

		void release() {}

		void label(DrawContext ctx, String text) {
			ctx.drawText(textRenderer, textRenderer.trimToWidth(text, labelW() - 6), cx + 2, y + 5, 0xFFB8BAC0, false);
		}

		int ctrlX() { return cx + labelW(); }

		int ctrlW() { return cw - labelW() - 8; }
	}

	class HeaderRow extends Row {
		final String text, action;
		final Runnable run;

		HeaderRow(String text) { this(text, null, null); }

		HeaderRow(String text, String action, Runnable run) {
			this.text = text;
			this.action = action;
			this.run = run;
			h = 20;
		}

		@Override
		void draw(DrawContext ctx, int mx, int my) {
			ctx.drawText(textRenderer, text.toUpperCase(Locale.ROOT), cx + 2, y + 8, ACC, false);
			ctx.fill(cx + 4 + textRenderer.getWidth(text.toUpperCase(Locale.ROOT)) + 4, y + 12, cx + cw - (action == null ? 8 : 70), y + 13, LINE);
			if (action != null) flatButton(ctx, cx + cw - 66, y + 3, 58, 15, action, true, mx, my, false);
		}

		@Override
		boolean click(double mx, double my) {
			if (action != null && mx >= cx + cw - 66 && mx < cx + cw - 8) { run.run(); return true; }
			return false;
		}
	}

	class NoteRow extends Row {
		final String text;

		NoteRow(String text) { this.text = text; }

		@Override
		void layout(int y) { h = Math.max(10, textRenderer.wrapLines(Text.literal(text), cw - 12).size() * 10); }

		@Override
		void draw(DrawContext ctx, int mx, int my) {
			int yy = y;
			for (var l : textRenderer.wrapLines(Text.literal(text), cw - 12)) {
				ctx.drawText(textRenderer, l, cx + 2, yy, DIM, false);
				yy += 10;
			}
		}
	}

	class SwitchRow extends Row {
		final String text;
		final BooleanSupplier get;
		final Consumer<Boolean> set;

		SwitchRow(String text, BooleanSupplier get, Consumer<Boolean> set) { this.text = text; this.get = get; this.set = set; }

		@Override
		void draw(DrawContext ctx, int mx, int my) {
			label(ctx, text);
			boolean on = get.getAsBoolean();
			int x = ctrlX(), sy = y + 3;
			boolean hov = mx >= x && mx < x + 26 && my >= sy && my < sy + 12;
			ctx.fill(x, sy, x + 26, sy + 12, on ? (hov ? 0xFFF0A878 : ACC) : (hov ? 0xFF46464F : TRACK));
			int kx = on ? x + 15 : x + 1;
			ctx.fill(kx, sy + 1, kx + 10, sy + 11, 0xFFF4F4F6);
			ctx.drawText(textRenderer, on ? "On" : "Off", x + 32, y + 5, on ? TXT : DIM, false);
		}

		@Override
		boolean click(double mx, double my) {
			if (mx >= ctrlX() && mx < ctrlX() + 60) {
				set.accept(!get.getAsBoolean());
				changed();
				rebuild();
				return true;
			}
			return false;
		}
	}

	class SliderRow extends Row {
		final String text;
		final double min, max, step;
		final DoubleSupplier get;
		final DoubleConsumer set;
		final DoubleFunction<String> fmt;

		SliderRow(String text, double min, double max, double step, DoubleSupplier get, DoubleConsumer set, DoubleFunction<String> fmt) {
			this.text = text; this.min = min; this.max = max; this.step = step; this.get = get; this.set = set; this.fmt = fmt;
		}

		int trackW() { return ctrlW() - 70; }

		@Override
		void draw(DrawContext ctx, int mx, int my) {
			label(ctx, text);
			double v = MathHelper.clamp(get.getAsDouble(), min, max), k = (v - min) / (max - min);
			int x = ctrlX(), w = trackW(), ty = y + 8;
			boolean hov = mx >= x - 4 && mx < x + w + 4 && my >= y && my < y + h;
			ctx.fill(x, ty, x + w, ty + 3, TRACK);
			ctx.fill(x, ty, x + (int) (w * k), ty + 3, hov || dragRow == this ? 0xFFF0A878 : ACC);
			int kx = x + (int) (w * k);
			ctx.fill(kx - 3, ty - 4, kx + 3, ty + 7, 0xFF000000);
			ctx.fill(kx - 2, ty - 3, kx + 2, ty + 6, 0xFFF4F4F6);
			ctx.drawText(textRenderer, fmt.apply(v), x + w + 10, y + 5, TXT, false);
		}

		@Override
		boolean click(double mx, double my) {
			if (mx >= ctrlX() - 4 && mx < ctrlX() + trackW() + 4) { drag(mx, my); return true; }
			return false;
		}

		@Override
		boolean drag(double mx, double my) {
			double k = MathHelper.clamp((mx - ctrlX()) / trackW(), 0, 1);
			double v = min + k * (max - min);
			v = Math.round(v / step) * step;
			set.accept(MathHelper.clamp(v, min, max));
			changed();
			return true;
		}
	}

	class ChoiceRow<E extends Enum<E>> extends Row {
		final String text;
		final E[] values;
		final Supplier<E> get;
		final Consumer<E> set;
		final boolean rebuildOnChange;

		ChoiceRow(String text, E[] values, Supplier<E> get, Consumer<E> set, boolean rebuildOnChange) {
			this.text = text; this.values = values; this.get = get; this.set = set; this.rebuildOnChange = rebuildOnChange;
		}

		@Override
		void draw(DrawContext ctx, int mx, int my) {
			label(ctx, text);
			selector(ctx, ctrlX(), y + 1, Math.min(ctrlW(), 180), pretty(get.get()), mx, my);
		}

		@Override
		boolean click(double mx, double my) {
			int x = ctrlX(), w = Math.min(ctrlW(), 180);
			if (mx < x || mx >= x + w) return false;
			int dir = mx < x + w / 2.0 ? values.length - 1 : 1;
			set.accept(values[(get.get().ordinal() + dir) % values.length]);
			changed();
			rebuild();
			return true;
		}
	}

	class PickRow extends Row {
		final String text;
		final Supplier<String> value;
		final Runnable open;

		PickRow(String text, Supplier<String> value, Runnable open) { this.text = text; this.value = value; this.open = open; }

		@Override
		void draw(DrawContext ctx, int mx, int my) {
			label(ctx, text);
			int x = ctrlX(), w = Math.min(ctrlW(), 180);
			boolean hov = mx >= x && mx < x + w && my >= y && my < y + 17;
			ctx.fill(x, y + 1, x + w, y + 17, hov ? 0xFF2E2E35 : 0xFF26262B);
			ctx.drawText(textRenderer, textRenderer.trimToWidth(value.get(), w - 50), x + 6, y + 5, TXT, false);
			ctx.drawText(textRenderer, "Change", x + w - 6 - textRenderer.getWidth("Change"), y + 5, hov ? ACC : MUT, false);
		}

		@Override
		boolean click(double mx, double my) {
			if (mx >= ctrlX() && mx < ctrlX() + Math.min(ctrlW(), 180)) { open.run(); return true; }
			return false;
		}
	}

	class ButtonsRow extends Row {
		final String[] labels;
		final Runnable[] actions;

		ButtonsRow(String[] labels, Runnable[] actions) { this.labels = labels; this.actions = actions; }

		@Override
		void draw(DrawContext ctx, int mx, int my) {
			int w = (cw - 8 - (labels.length - 1) * 4) / labels.length;
			for (int i = 0; i < labels.length; i++) flatButton(ctx, cx + 2 + i * (w + 4), y, w, 18, labels[i], true, mx, my, false);
		}

		@Override
		boolean click(double mx, double my) {
			int w = (cw - 8 - (labels.length - 1) * 4) / labels.length;
			for (int i = 0; i < labels.length; i++) {
				int x = cx + 2 + i * (w + 4);
				if (mx >= x && mx < x + w) { actions[i].run(); return true; }
			}
			return false;
		}
	}

	class FieldRow extends Row {
		final String text;
		final TextFieldWidget field;

		FieldRow(String text, TextFieldWidget field) { this.text = text; this.field = field; }

		@Override
		void layout(int y) {
			field.setX(ctrlX());
			field.setY(y + 1);
			field.setWidth(ctrlW());
		}

		@Override
		void draw(DrawContext ctx, int mx, int my) { label(ctx, text); }
	}

	class ColorRow extends Row {
		final String text;
		final IntSupplier get;
		final IntConsumer set;
		boolean open;
		float hue, sat, val;
		int mode; // 1 square, 2 hue

		ColorRow(String text, IntSupplier get, IntConsumer set) { this.text = text; this.get = get; this.set = set; }

		@Override
		void layout(int y) { h = open ? 96 : 18; }

		void read() {
			int c = get.getAsInt();
			float r = (c >> 16 & 255) / 255f, g = (c >> 8 & 255) / 255f, b = (c & 255) / 255f;
			float mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b)), d = mx - mn;
			val = mx;
			sat = mx == 0 ? 0 : d / mx;
			if (d == 0) hue = 0;
			else if (mx == r) hue = ((g - b) / d % 6 + 6) % 6 / 6f;
			else if (mx == g) hue = ((b - r) / d + 2) / 6f;
			else hue = ((r - g) / d + 4) / 6f;
		}

		int sqX() { return ctrlX(); }
		int sqW() { return Math.min(ctrlW(), 180); }

		@Override
		void draw(DrawContext ctx, int mx, int my) {
			label(ctx, text);
			int c = get.getAsInt(), x = ctrlX();
			ctx.fill(x, y + 2, x + 30, y + 16, 0xFF000000);
			ctx.fill(x + 1, y + 3, x + 29, y + 15, 0xFF000000 | c);
			ctx.drawText(textRenderer, String.format(Locale.ROOT, "#%06X", c), x + 36, y + 5, TXT, false);
			ctx.drawText(textRenderer, open ? "Done" : "Edit", x + 36 + textRenderer.getWidth("#000000") + 10, y + 5,
					mx >= x && mx < x + 120 && my >= y && my < y + 18 ? ACC : MUT, false);
			if (!open) return;
			int sx = sqX(), sw = sqW(), sy = y + 22, sh = 56;
			int cell = 4;
			for (int i = 0; i < sw; i += cell)
				for (int j = 0; j < sh; j += cell)
					ctx.fill(sx + i, sy + j, Math.min(sx + sw, sx + i + cell), Math.min(sy + sh, sy + j + cell), 0xFF000000 | hsv(hue, (i + 2f) / sw, 1 - (j + 2f) / sh));
			for (int i = 0; i < sw; i += 2) ctx.fill(sx + i, sy + sh + 6, Math.min(sx + sw, sx + i + 2), sy + sh + 14, 0xFF000000 | hsv((float) i / sw, 1, 1));
			int kx = sx + (int) (sat * (sw - 1)), ky = sy + (int) ((1 - val) * (sh - 1));
			ctx.fill(kx - 2, ky - 2, kx + 3, ky + 3, 0xFF000000);
			ctx.fill(kx - 1, ky - 1, kx + 2, ky + 2, 0xFFFFFFFF);
			int hx = sx + (int) (hue * (sw - 1));
			ctx.fill(hx - 1, sy + sh + 4, hx + 2, sy + sh + 16, 0xFFFFFFFF);
		}

		@Override
		boolean click(double mx, double my) {
			int x = ctrlX();
			if (my < y + 18) {
				if (mx >= x && mx < x + 120) { open = !open; read(); return true; }
				return false;
			}
			if (!open) return false;
			int sx = sqX(), sw = sqW(), sy = y + 22, sh = 56;
			if (mx >= sx && mx < sx + sw && my >= sy && my < sy + sh) { mode = 1; return drag(mx, my); }
			if (mx >= sx && mx < sx + sw && my >= sy + sh + 4 && my < sy + sh + 16) { mode = 2; return drag(mx, my); }
			return false;
		}

		@Override
		boolean drag(double mx, double my) {
			int sx = sqX(), sw = sqW(), sy = y + 22, sh = 56;
			if (mode == 1) {
				sat = (float) MathHelper.clamp((mx - sx) / sw, 0, 1);
				val = (float) MathHelper.clamp(1 - (my - sy) / sh, 0, 1);
			} else if (mode == 2) {
				hue = (float) MathHelper.clamp((mx - sx) / sw, 0, 0.9999);
			} else return false;
			set.accept(hsv(hue, sat, val));
			changed();
			return true;
		}

		@Override
		void release() { mode = 0; }
	}

	static int hsv(float h, float s, float v) {
		return MathHelper.hsvToRgb(MathHelper.clamp(h, 0f, 0.9999f), MathHelper.clamp(s, 0f, 1f), MathHelper.clamp(v, 0f, 1f)) & 0xFFFFFF;
	}

	void drawPicker(DrawContext ctx, int mx, int my) {
		int[] b = pickerBox();
		ctx.fill(0, 0, width, height, 0x80000000);
		ctx.fill(b[0] - 1, b[1] - 1, b[0] + b[2] + 1, b[1] + b[3] + 1, 0xFF000000);
		ctx.fill(b[0], b[1], b[0] + b[2], b[1] + b[3], BG);
		ctx.fill(b[0], b[1], b[0] + b[2], b[1] + 1, ACC);
		ctx.drawText(textRenderer, picker.title, b[0] + 8, b[1] + 8, TXT, false);
		searchField.setX(b[0] + 8);
		searchField.setY(b[1] + 22);
		searchField.setWidth(b[2] - 16);
		searchField.render(ctx, mx, my, 0);
		if (searchField.getText().isEmpty()) ctx.drawText(textRenderer, "Search...", b[0] + 12, b[1] + 26, DIM, false);
		List<String> f = picker.filtered();
		int ly = b[1] + 46;
		for (int i = 0; i < 18 && i + picker.scroll < f.size(); i++) {
			int y = ly + i * 12;
			if (y + 12 > b[1] + b[3] - 6) break;
			String o = f.get(i + picker.scroll);
			boolean hov = mx >= b[0] + 8 && mx < b[0] + b[2] - 8 && my >= y && my < y + 12;
			if (hov) ctx.fill(b[0] + 6, y, b[0] + b[2] - 6, y + 12, 0xFF2A2420);
			ctx.drawText(textRenderer, pretty(o), b[0] + 12, y + 2, hov ? ACC : TXT, false);
			String ns = o.contains(":") && !o.startsWith("minecraft:") ? o.substring(0, o.indexOf(':')) : "";
			if (!ns.isEmpty()) ctx.drawText(textRenderer, ns, b[0] + b[2] - 12 - textRenderer.getWidth(ns), y + 2, DIM, false);
		}
		ctx.drawText(textRenderer, f.size() + " found", b[0] + b[2] - 10 - textRenderer.getWidth(f.size() + " found"), b[1] + 8, DIM, false);
	}


	/** A selector over a list of strings, with an optional way to show each value. */
	class TextChoiceRow extends Row {
		final String text;
		final String[] values;
		final Supplier<String> get;
		final Consumer<String> set;
		final Function<String, String> show;

		TextChoiceRow(String text, String[] values, Supplier<String> get, Consumer<String> set) {
			this(text, values, get, set, v -> pretty(v.toLowerCase(Locale.ROOT)));
		}

		TextChoiceRow(String text, String[] values, Supplier<String> get, Consumer<String> set, Function<String, String> show) {
			this.text = text; this.values = values; this.get = get; this.set = set; this.show = show;
		}

		@Override
		void draw(DrawContext ctx, int mx, int my) {
			label(ctx, text);
			selector(ctx, ctrlX(), y + 1, Math.min(ctrlW(), 200), show.apply(get.get()), mx, my);
		}

		@Override
		boolean click(double mx, double my) {
			int x = ctrlX(), w = Math.min(ctrlW(), 200);
			if (mx < x || mx >= x + w) return false;
			int i = Arrays.asList(values).indexOf(get.get());
			int dir = mx < x + w / 2.0 ? values.length - 1 : 1;
			set.accept(values[(Math.max(0, i) + dir) % values.length]);
			changed();
			rebuild();
			return true;
		}
	}
}
