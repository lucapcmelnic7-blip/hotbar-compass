package dev.luca.deflink.ui;

import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

import java.util.function.IntConsumer;

/** Pick a colour: saturation/brightness square, hue bar, Minecraft dye colours, or type a hex code. */
public class ColorPickerScreen extends PanelScreen {
	private static final int[] DYES = {0xF9FFFE, 0x9D9D97, 0x474F52, 0x1D1D21, 0xB02E26, 0xF9801D, 0xFED83D, 0x80C71F,
			0x5E7C16, 0x169C9C, 0x3AB3DA, 0x3C44AA, 0x8932B8, 0xC74EBD, 0xF38BAA, 0x835432};
	private final IntConsumer done;
	private final int original;
	private float h, s, v;
	private int drag = 0;
	private TextFieldWidget hex;

	public ColorPickerScreen(Screen parent, String title, int rgb, IntConsumer done) {
		super(title, parent, 300, 200);
		this.done = done;
		this.original = rgb;
		set(rgb);
	}

	private void set(int rgb) {
		float r = ((rgb >> 16) & 255) / 255f, g = ((rgb >> 8) & 255) / 255f, b = (rgb & 255) / 255f;
		float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), d = max - min;
		v = max;
		s = max == 0 ? 0 : d / max;
		if (d == 0) h = h; // keep hue for greys
		else if (max == r) h = (((g - b) / d) % 6 + 6) % 6 / 6f;
		else if (max == g) h = ((b - r) / d + 2) / 6f;
		else h = ((r - g) / d + 4) / 6f;
	}

	private int rgb() { return MathHelper.hsvToRgb(h, s, v) & 0xFFFFFF; }

	private int sqX() { return px + 12; }
	private int sqY() { return py + 38; }
	private static final int SQ = 120;

	@Override
	protected void init() {
		super.init();
		int x = px + 160;
		hex = new TextFieldWidget(textRenderer, x, py + 120, 70, 16, Text.literal("Hex"));
		hex.setMaxLength(7);
		hex.setText(String.format("#%06X", rgb()));
		hex.setChangedListener(t -> {
			String c = t.startsWith("#") ? t.substring(1) : t;
			if (c.matches("[0-9a-fA-F]{6}")) set(Integer.parseInt(c, 16));
		});
		addDrawableChild(hex);
		button(px + pw - 196, py + ph - 26, 60, "Reset", () -> { done.accept(-1); close(); });
		button(px + pw - 132, py + ph - 26, 60, "Cancel", this::close);
		button(px + pw - 68, py + ph - 26, 58, "Done", () -> { done.accept(rgb()); close(); });
	}

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		super.render(ctx, mouseX, mouseY, delta);
		int x0 = sqX(), y0 = sqY();
		// saturation (right) x brightness (up), drawn in 4 px cells
		for (int yy = 0; yy < SQ; yy += 4) {
			for (int xx = 0; xx < SQ; xx += 4) {
				int c = MathHelper.hsvToRgb(h, xx / (float) SQ, 1 - yy / (float) SQ);
				ctx.fill(x0 + xx, y0 + yy, x0 + xx + 4, y0 + yy + 4, 0xFF000000 | c);
			}
		}
		int cx = x0 + Math.round(s * SQ), cy = y0 + Math.round((1 - v) * SQ);
		ctx.fill(cx - 3, cy - 1, cx + 4, cy + 2, 0xFF000000);
		ctx.fill(cx - 1, cy - 3, cx + 2, cy + 4, 0xFF000000);
		ctx.fill(cx - 2, cy, cx + 3, cy + 1, 0xFFFFFFFF);
		ctx.fill(cx, cy - 2, cx + 1, cy + 3, 0xFFFFFFFF);
		// hue bar
		int hx = x0 + SQ + 8;
		for (int yy = 0; yy < SQ; yy += 2) ctx.fill(hx, y0 + yy, hx + 12, y0 + yy + 2, 0xFF000000 | MathHelper.hsvToRgb(yy / (float) SQ, 1, 1));
		int hy = y0 + Math.round(h * SQ);
		ctx.fill(hx - 2, hy - 1, hx + 14, hy + 1, 0xFFFFFFFF);
		// dyes
		int dx = px + 160, dy = py + 38;
		for (int i = 0; i < DYES.length; i++) {
			int bx = dx + (i % 8) * 16, by = dy + (i / 8) * 16;
			ctx.fill(bx, by, bx + 14, by + 14, 0xFF000000);
			ctx.fill(bx + 1, by + 1, bx + 13, by + 13, 0xFF000000 | DYES[i]);
		}
		// before / after
		ctx.drawText(textRenderer, "Before", dx, py + 78, MUT, false);
		ctx.drawText(textRenderer, "Now", dx + 64, py + 78, MUT, false);
		ctx.fill(dx, py + 90, dx + 56, py + 110, 0xFF000000 | (original < 0 ? 0x808080 : original));
		ctx.fill(dx + 64, py + 90, dx + 120, py + 110, 0xFF000000 | rgb());
	}

	private void pick(double mx, double my) {
		int x0 = sqX(), y0 = sqY();
		if (drag == 1) {
			s = (float) MathHelper.clamp((mx - x0) / SQ, 0, 1);
			v = (float) MathHelper.clamp(1 - (my - y0) / SQ, 0, 1);
		} else if (drag == 2) {
			h = (float) MathHelper.clamp((my - y0) / SQ, 0, 0.999);
		}
		if (hex != null && !hex.isFocused()) hex.setText(String.format("#%06X", rgb()));
	}

	@Override
	public boolean mouseClicked(Click click, boolean doubled) {
		if (super.mouseClicked(click, doubled)) return true;
		int x0 = sqX(), y0 = sqY();
		double mx = click.x(), my = click.y();
		if (mx >= x0 && mx < x0 + SQ && my >= y0 && my < y0 + SQ) { drag = 1; pick(mx, my); return true; }
		if (mx >= x0 + SQ + 6 && mx < x0 + SQ + 22 && my >= y0 && my < y0 + SQ) { drag = 2; pick(mx, my); return true; }
		int dx = px + 160, dy = py + 38;
		for (int i = 0; i < DYES.length; i++) {
			int bx = dx + (i % 8) * 16, by = dy + (i / 8) * 16;
			if (mx >= bx && mx < bx + 14 && my >= by && my < by + 14) { set(DYES[i]); hex.setText(String.format("#%06X", rgb())); return true; }
		}
		return false;
	}

	@Override
	public boolean mouseDragged(Click click, double dx, double dy) {
		if (drag != 0) { pick(click.x(), click.y()); return true; }
		return super.mouseDragged(click, dx, dy);
	}

	@Override
	public boolean mouseReleased(Click click) {
		drag = 0;
		return super.mouseReleased(click);
	}
}
