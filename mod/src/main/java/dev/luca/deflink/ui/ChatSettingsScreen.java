package dev.luca.deflink.ui;

import dev.luca.deflink.config.Config;
import dev.luca.deflink.team.Quiet;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Quiet hours, quiet fights, and who sees what I've read. */
class ChatSettingsScreen extends PanelScreen {
	ChatSettingsScreen(Screen parent) { super("Quiet hours and chat", parent, 330, 206); }

	private void toggle(int y, String label, BooleanSupplier get, Consumer<Boolean> set) {
		addDrawableChild(DButton.make(Text.literal(label + ": " + (get.getAsBoolean() ? "ON" : "OFF")), b -> { set.accept(!get.getAsBoolean()); Config.save(); clearAndInit(); }).dimensions(px + 10, y, pw - 20, 19).build());
	}

	@Override
	protected void init() {
		super.init();
		Config c = Config.get();
		int hw = (pw - 24) / 2;
		toggle(py + 36, "Quiet hours", () -> c.quietHours, v -> c.quietHours = v);
		addDrawableChild(new DeflinkScreen.Slider(px + 10, py + 58, hw, 0, 47, c.quietFrom, v -> "From " + Quiet.clock((int) Math.round(v)), v -> c.quietFrom = (int) Math.round(v)));
		addDrawableChild(new DeflinkScreen.Slider(px + 14 + hw, py + 58, hw, 0, 47, c.quietTo, v -> "Until " + Quiet.clock((int) Math.round(v)), v -> c.quietTo = (int) Math.round(v)));
		toggle(py + 104, "Quiet while I fight", () -> c.quietFight, v -> c.quietFight = v);
		toggle(py + 142, "Others see what I've read", () -> c.showSeen, v -> c.showSeen = v);
		button(px + 10, py + ph - 27, pw - 20, "Done", this::close);
	}

	@Override
	public void removed() { Config.save(); }

	@Override
	public void render(DrawContext ctx, int mx, int my, float d) {
		super.render(ctx, mx, my, d);
		para(ctx, "Nothing pops up or rings. Warnings about teammates in danger still do.", px + 11, py + 81, pw - 22, DIM);
		para(ctx, "No chat sounds in a fight, one line about it after.", px + 11, py + 127, pw - 22, DIM);
	}
}
