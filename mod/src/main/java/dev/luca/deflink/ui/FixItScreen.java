package dev.luca.deflink.ui;

import dev.luca.deflink.net.Doctor;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;

/** One button that checks everything and says what to do. */
public class FixItScreen extends PanelScreen {
	private Doctor doctor = new Doctor();
	private ButtonWidget again;

	public FixItScreen(Screen parent) {
		super("Fix-it", parent, 360, 230);
		doctor.start();
	}

	@Override
	protected void init() {
		super.init();
		again = button(px + pw - 170, py + ph - 26, 76, "Check again", () -> {
			doctor = new Doctor();
			doctor.start();
		});
		button(px + pw - 90, py + ph - 26, 80, "Done", this::close);
	}

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		again.active = doctor.done;
		super.render(ctx, mouseX, mouseY, delta);
		int x = px + 12, y = py + 38, w = pw - 24;
		long now = System.currentTimeMillis();
		for (Doctor.Check c : doctor.checks) {
			int col = switch (c.state) {
				case OK -> GOOD;
				case WARN -> WARN;
				case FAIL -> BAD;
				case SKIP -> DIM;
				case CHECKING -> MUT;
			};
			String mark = switch (c.state) {
				case OK -> "✔";
				case WARN -> "!";
				case FAIL -> "✘";
				case SKIP -> "-";
				case CHECKING -> new String[]{"◐", "◓", "◑", "◒"}[(int) (now / 120 % 4)];
			};
			ctx.drawText(textRenderer, mark, x, y, col, true);
			ctx.drawText(textRenderer, c.name, x + 12, y, TXT, false);
			ctx.drawText(textRenderer, textRenderer.trimToWidth(c.result, w - 130), x + 120, y, col, false);
			y += 11;
			if (!c.advice.isEmpty()) y = para(ctx, c.advice, x + 12, y, w - 12, MUT) + 2;
			y += 4;
		}
		int sc = doctor.summary.startsWith("All good") ? GOOD : doctor.summary.startsWith("Found") ? BAD : TXT;
		ctx.drawText(textRenderer, doctor.summary, x, py + ph - 20, sc, true);
		ctx.drawText(textRenderer, "v" + Doctor.version(), px + pw - textRenderer.getWidth("v" + Doctor.version()) - 10, py + 10, DIM, false);
	}
}
