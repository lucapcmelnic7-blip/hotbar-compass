package dev.luca.deflink.ui;

import dev.luca.deflink.team.Polls;
import dev.luca.deflink.team.TeamStore;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/** Ask the team something, or plan an event. It goes into the team chat. */
class PollScreen extends PanelScreen {
	private static String q = "", opts = "", time = "";
	private final boolean event;
	private String wrong = "";

	PollScreen(Screen parent, boolean event) { super(event ? "New event" : "New poll", parent, 320, 158); this.event = event; }

	private TextFieldWidget field(int y, String v, String hint, int max, java.util.function.Consumer<String> set) {
		TextFieldWidget f = new DField(textRenderer, px + 10, y, pw - 20, 18, Text.literal(hint));
		f.setMaxLength(max);
		f.setText(v);
		f.setPlaceholder(Text.literal(hint));
		f.setChangedListener(t -> { set.accept(t); wrong = ""; });
		addDrawableChild(f);
		return f;
	}

	@Override
	protected void init() {
		super.init();
		setInitialFocus(field(py + 48, q, event ? "e.g. Raid the end city" : "e.g. Where do we build?", 120, t -> q = t));
		field(py + 86, event ? time : opts, event ? "20:00, tomorrow 18:30, in 30 min" : "Mesa, Under spawn, At the lake", 200, t -> { if (event) time = t; else opts = t; });
		button(px + 10, py + ph - 28, (pw - 24) / 2, "Cancel", this::close);
		button(px + 14 + (pw - 24) / 2, py + ph - 28, (pw - 24) / 2, "Send to the team", this::create);
	}

	private void create() {
		if (q.isBlank()) { wrong = event ? "What's the event?" : "What's the question?"; return; }
		long at = event ? Polls.parseTime(time) : 0;
		if (event && at == 0) { wrong = "When is it? Write it like 20:00"; return; }
		if (!dev.luca.deflink.net.TeamClient.get().isOnline()) { wrong = "Not connected to your team"; return; }
		Polls.create(q.trim(), List.of(opts.split(",")), at);
		q = opts = time = "";
		TeamStore.get().openChat = "team";
		close();
	}

	@Override
	public boolean keyPressed(KeyInput k) {
		if (k.key() == GLFW.GLFW_KEY_ENTER || k.key() == GLFW.GLFW_KEY_KP_ENTER) { create(); return true; }
		return super.keyPressed(k);
	}

	@Override
	public void render(DrawContext ctx, int mx, int my, float d) {
		super.render(ctx, mx, my, d);
		ctx.drawText(textRenderer, event ? "What" : "Question", px + 11, py + 37, MUT, false);
		ctx.drawText(textRenderer, event ? "When" : "Answers, split by commas (empty = Yes, No)", px + 11, py + 75, MUT, false);
		String t = wrong;
		int c = BAD;
		if (t.isEmpty() && event && !time.isBlank()) { long at = Polls.parseTime(time); t = at == 0 ? "I don't understand that time" : Polls.when(at) + ", " + Polls.until(at); c = at == 0 ? BAD : GOOD; }
		else if (t.isEmpty() && event) { t = "Everyone gets a reminder 10 minutes before."; c = DIM; }
		ctx.drawText(textRenderer, t, px + 11, py + 111, c, false);
	}
}
