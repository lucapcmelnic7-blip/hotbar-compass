package dev.luca.deflink.ui;

import dev.luca.deflink.team.Status;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

/** Pick what your team sees over your head. */
public class StatusScreen extends PanelScreen {
	private TextFieldWidget own;

	public StatusScreen(Screen parent) { super("Your status", parent, 320, 190); }

	private void pick(String s) { Status.set(s); close(); }

	@Override
	protected void init() {
		super.init();
		int x = px + 10, w = pw - 20, y = py + 52, bw = (w - 8) / 3;
		for (int i = 0; i < Status.READY.length; i++) {
			String[] r = Status.READY[i];
			boolean on = r[0].equals(Status.chosen());
			addDrawableChild(DButton.make(Text.literal(r[0] + (on ? " ✔" : "")), b -> pick(on ? "" : r[0])).icon(new ItemStack(Registries.ITEM.get(Identifier.of(r[1]))))
					.dimensions(x + i % 3 * (bw + 4), y + i / 3 * 23, bw, 20).build());
		}
		y += 75;
		boolean ready = false;
		for (String[] r : Status.READY) ready |= r[0].equals(Status.chosen());
		own = new TextFieldWidget(textRenderer, x + 1, y + 1, w - 64, 18, Text.literal("Status"));
		own.setMaxLength(Status.MAX);
		own.setPlaceholder(Text.literal("Or write your own..."));
		own.setText(ready ? "" : Status.chosen());
		addDrawableChild(own);
		button(x + w - 58, y, 58, "Set", () -> { if (!own.getText().isBlank()) pick(own.getText()); });
		button(x, py + ph - 28, (w - 4) / 2, "No status", () -> pick(""));
		button(x + (w - 4) / 2 + 4, py + ph - 28, w - (w - 4) / 2 - 4, "Close", this::close);
	}

	@Override
	public boolean keyPressed(KeyInput k) {
		if (own != null && own.isFocused() && (k.key() == GLFW.GLFW_KEY_ENTER || k.key() == GLFW.GLFW_KEY_KP_ENTER) && !own.getText().isBlank()) { pick(own.getText()); return true; }
		return super.keyPressed(k);
	}

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		super.render(ctx, mouseX, mouseY, delta);
		ctx.drawText(textRenderer, "Your team sees it over your head until you close the game.", px + 10, py + 36, MUT, false);
	}
}
