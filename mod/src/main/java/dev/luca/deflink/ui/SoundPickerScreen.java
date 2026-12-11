package dev.luca.deflink.ui;

import dev.luca.deflink.team.Warnings;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Browse every game sound: search, click to hear it, "Use" to pick it. */
public class SoundPickerScreen extends PanelScreen {
	private final Consumer<String> done;
	private final List<String> all = new ArrayList<>();
	private List<String> shown = new ArrayList<>();
	private TextFieldWidget search;
	private int scroll = 0;
	private String chosen;
	private static final int ROW = 12;

	public SoundPickerScreen(Screen parent, String current, Consumer<String> done) {
		super("Pick a sound", parent, 360, 250);
		this.done = done;
		this.chosen = current;
		for (Identifier id : Registries.SOUND_EVENT.getIds()) all.add(id.toString());
		all.sort(String::compareTo);
		// the good alert sounds first
		List<String> top = new ArrayList<>();
		for (String[] s : Warnings.SOUNDS) top.add(s[1]);
		all.removeAll(top);
		all.addAll(0, top);
	}

	@Override
	protected void init() {
		super.init();
		search = new TextFieldWidget(textRenderer, px + 10, py + 36, pw - 20, 18, Text.literal("Search"));
		search.setPlaceholder(Text.literal("Search sounds (bell, totem, levelup, pling...)"));
		search.setChangedListener(s -> { scroll = 0; filter(); });
		addDrawableChild(search);
		setInitialFocus(search);
		button(px + pw - 170, py + ph - 26, 76, "Cancel", this::close);
		button(px + pw - 90, py + ph - 26, 80, "Use", () -> {
			if (chosen != null) done.accept(chosen);
			close();
		});
		filter();
	}

	private void filter() {
		String q = search.getText().trim().toLowerCase(Locale.ROOT).replace(' ', '.');
		shown = new ArrayList<>();
		for (String s : all) if (q.isEmpty() || s.contains(q)) shown.add(s);
	}

	private int rows() { return (ph - 62 - 32) / ROW; }

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		super.render(ctx, mouseX, mouseY, delta);
		int x = px + 10, y0 = py + 60, w = pw - 20;
		ctx.fill(x - 1, y0 - 1, x + w + 1, y0 + rows() * ROW + 1, 0xFF0E0E10);
		for (int i = 0; i < rows() && scroll + i < shown.size(); i++) {
			String s = shown.get(scroll + i);
			int y = y0 + i * ROW;
			boolean h = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + ROW;
			if (s.equals(chosen)) ctx.fill(x, y, x + w, y + ROW, 0xFF6A4632);
			else if (h) ctx.fill(x, y, x + w, y + ROW, 0xFF2C2C32);
			String nice = s.startsWith("minecraft:") ? s.substring(10) : s;
			ctx.drawText(textRenderer, "▶ " + nice, x + 4, y + 2, s.equals(chosen) ? 0xFFFFFFFF : TXT, false);
		}
		ctx.drawText(textRenderer, shown.size() + " sounds  ·  click to listen", x, py + ph - 20, MUT, false);
	}

	@Override
	public boolean mouseClicked(Click click, boolean doubled) {
		if (super.mouseClicked(click, doubled)) return true;
		int x = px + 10, y0 = py + 60;
		int i = (int) ((click.y() - y0) / ROW);
		if (click.x() >= x && click.x() < px + pw - 10 && click.y() >= y0 && i < rows() && scroll + i < shown.size()) {
			chosen = shown.get(scroll + i);
			Warnings.playId(chosen);
			if (doubled) { done.accept(chosen); close(); }
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double h, double v) {
		scroll = Math.max(0, Math.min(Math.max(0, shown.size() - rows()), scroll - (int) Math.signum(v) * 3));
		return true;
	}
}
