package dev.defynex.purgatory.client;

import dev.defynex.purgatory.net.Net;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.lwjgl.glfw.GLFW;

/** A quiet question: the world darkens, the words hang in the middle, the answers wait below. */
public class ChoiceScreen extends Screen {
	private final String id, prompt;
	private final String[] options;
	private int sel = 0, age = 0;
	private boolean done;

	public ChoiceScreen(String id, String prompt, String[] options) {
		super(Text.empty());
		this.id = id;
		this.prompt = prompt;
		this.options = options;
	}

	@Override
	public boolean shouldPause() { return false; }

	@Override
	public void tick() { age++; }

	private int optionY(int i) { return height / 2 + 6 + i * 20; }

	private void pick(int i) {
		if (done) return;
		done = true;
		if (client != null) client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_CHAIN_PLACE, 0.6f, 0.5f));
		ClientPlayNetworking.send(new Net.Answer(id, i));
		close();
	}

	private void move(int d) {
		sel = (sel + d + options.length) % options.length;
		if (client != null) client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_WOODEN_BUTTON_CLICK_ON, 0.5f, 0.3f));
	}

	@Override
	public boolean keyPressed(KeyInput key) {
		int k = key.key();
		if (k == GLFW.GLFW_KEY_ESCAPE) { pick(-1); return true; }
		if (k == GLFW.GLFW_KEY_UP || k == GLFW.GLFW_KEY_W) { move(-1); return true; }
		if (k == GLFW.GLFW_KEY_DOWN || k == GLFW.GLFW_KEY_S) { move(1); return true; }
		if (k == GLFW.GLFW_KEY_ENTER || k == GLFW.GLFW_KEY_SPACE || k == GLFW.GLFW_KEY_KP_ENTER) { pick(sel); return true; }
		if (k >= GLFW.GLFW_KEY_1 && k < GLFW.GLFW_KEY_1 + options.length) { pick(k - GLFW.GLFW_KEY_1); return true; }
		return super.keyPressed(key);
	}

	@Override
	public boolean mouseClicked(Click click, boolean doubled) {
		if (age < 8) return true;
		for (int i = 0; i < options.length; i++) {
			int y = optionY(i);
			if (click.y() >= y - 4 && click.y() < y + 14 && Math.abs(click.x() - width / 2.0) < 90) { pick(i); return true; }
		}
		return true;
	}

	@Override
	public void mouseMoved(double mx, double my) {
		for (int i = 0; i < options.length; i++) {
			int y = optionY(i);
			if (my >= y - 4 && my < y + 14 && Math.abs(mx - width / 2.0) < 90 && sel != i) { sel = i; }
		}
	}

	@Override
	public void close() {
		if (!done) { done = true; ClientPlayNetworking.send(new Net.Answer(id, -1)); }
		super.close();
	}

	@Override
	public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
		float a = Math.min(1f, (age + delta) / 12f);
		ctx.fillGradient(0, 0, width, height, (int) (a * 0.55f * 255) << 24, (int) (a * 0.85f * 255) << 24);
	}

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		renderBackground(ctx, mouseX, mouseY, delta);
		float a = Math.min(1f, (age + delta) / 14f);
		int A = (int) (a * 255) << 24;
		// the question, large and grey
		var m = ctx.getMatrices();
		m.pushMatrix();
		m.translate(width / 2f, height / 2f - 34);
		m.scale(2f, 2f);
		Text q = Text.literal(prompt).formatted(Formatting.ITALIC);
		ctx.drawText(textRenderer, q, -textRenderer.getWidth(q) / 2, 0, A | 0x9AA6B2, false);
		m.popMatrix();
		ctx.fill(width / 2 - 40, height / 2 - 8, width / 2 + 40, height / 2 - 7, (int) (a * 0.5f * 255) << 24 | 0x5A6470);
		for (int i = 0; i < options.length; i++) {
			float oa = Math.min(1f, Math.max(0f, (age + delta - 10 - i * 4) / 10f));
			int OA = (int) (oa * 255) << 24;
			int y = optionY(i);
			boolean on = i == sel;
			String s = options[i];
			int tw = textRenderer.getWidth(s);
			int col = on ? 0xE8D9A8 : 0x6E7883;
			ctx.drawText(textRenderer, s, width / 2 - tw / 2, y, OA | col, false);
			if (on) {
				float flick = 0.75f + 0.25f * (float) Math.sin((age + delta) * 0.5);
				int la = (int) (oa * flick * 255) << 24;
				ctx.drawText(textRenderer, "•", width / 2 - tw / 2 - 12, y, la | 0xE8B860, false);
				ctx.drawText(textRenderer, "•", width / 2 + tw / 2 + 6, y, la | 0xE8B860, false);
			}
		}
	}
}
