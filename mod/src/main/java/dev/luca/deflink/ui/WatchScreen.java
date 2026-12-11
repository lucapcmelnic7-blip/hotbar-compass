package dev.luca.deflink.ui;

import dev.luca.deflink.team.RemoteControl;
import dev.luca.deflink.team.ScreenShare;
import dev.luca.deflink.team.TeamStore;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.option.GameOptions;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/** Watch a teammate's screen, and (if they allow it) control their game. */
public class WatchScreen extends Screen {
	private final Screen parent;
	private final String uuid;
	private ButtonWidget controlBtn;
	private boolean grabbed;
	private double lastMx = Double.NaN, lastMy = Double.NaN;
	private int fx, fy, fw, fh; // where the picture is drawn

	public WatchScreen(Screen parent, String uuid) {
		super(Text.literal("Watching"));
		this.parent = parent;
		this.uuid = uuid;
		if (!uuid.equals(ScreenShare.watching)) ScreenShare.requestWatch(uuid);
	}

	@Override
	public boolean shouldPause() { return false; }

	@Override
	public boolean shouldCloseOnEsc() { return RemoteControl.controlling == null; }

	@Override
	protected void init() {
		controlBtn = addDrawableChild(ButtonWidget.builder(Text.literal("Take control"), b -> {
			if (RemoteControl.controlling != null) RemoteControl.stopControlling();
			else RemoteControl.requestControl(uuid);
		}).dimensions(width - 196, 4, 96, 18).build());
		addDrawableChild(ButtonWidget.builder(Text.literal("Stop watching"), b -> close()).dimensions(width - 98, 4, 94, 18).build());
	}

	@Override
	public void close() {
		release();
		ScreenShare.stopWatching();
		if (client != null) client.setScreen(parent);
	}

	@Override
	public void removed() {
		release();
	}

	private void grab() {
		if (grabbed || client == null) return;
		grabbed = true;
		GLFW.glfwSetInputMode(client.getWindow().getHandle(), GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_DISABLED);
		lastMx = Double.NaN;
	}

	private void release() {
		if (!grabbed || client == null) return;
		grabbed = false;
		GLFW.glfwSetInputMode(client.getWindow().getHandle(), GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_NORMAL);
	}

	@Override
	public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
		ctx.fill(0, 0, width, height, 0xFF0A0A0C);
	}

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		boolean ctl = RemoteControl.controlling != null;
		// pointer only while their menu is open (to click in it); otherwise the mouse turns their head
		if (ctl && !ScreenShare.remoteScreenOpen) grab(); else release();
		controlBtn.setMessage(Text.literal(ctl ? "Give back" : "Take control"));
		controlBtn.active = ScreenShare.hasFrame();
		super.render(ctx, mouseX, mouseY, delta);
		String name = TeamStore.get().nameOf(uuid);
		ctx.drawText(textRenderer, name, 8, 9, 0xFFE89868, true);
		String info = ScreenShare.hasFrame() ? ScreenShare.fps + " fps  ·  " + ScreenShare.kbps + " KB/s" : "";
		ctx.drawText(textRenderer, info, 14 + textRenderer.getWidth(name), 9, 0xFF8A8C92, false);
		// the picture, as big as fits under the top bar, keeping its shape
		int top = 26;
		if (ScreenShare.hasFrame() && ScreenShare.frameW() > 0) {
			double ar = ScreenShare.frameW() / (double) ScreenShare.frameH();
			fw = width - 8;
			fh = (int) (fw / ar);
			if (fh > height - top - 4) { fh = height - top - 4; fw = (int) (fh * ar); }
			fx = (width - fw) / 2;
			fy = top + (height - top - 4 - fh) / 2;
			ctx.fill(fx - 1, fy - 1, fx + fw + 1, fy + fh + 1, ctl ? 0xFFE89868 : 0xFF2A2A30);
			var m = ctx.getMatrices();
			m.pushMatrix();
			m.translate(fx, fy);
			m.scale(fw / (float) ScreenShare.frameW(), fh / (float) ScreenShare.frameH());
			ctx.drawTexture(RenderPipelines.GUI_TEXTURED, ScreenShare.FRAME_ID, 0, 0, 0f, 0f,
					ScreenShare.frameW(), ScreenShare.frameH(), ScreenShare.frameW(), ScreenShare.frameH());
			m.popMatrix();
			if (System.currentTimeMillis() - ScreenShare.lastFrameAt > 3000)
				ctx.drawCenteredTextWithShadow(textRenderer, "Picture paused (slow connection)...", width / 2, fy + 8, 0xFFFFD24A);
		} else {
			String st = ScreenShare.watchState.isEmpty() ? "Waiting..." : ScreenShare.watchState;
			ctx.drawCenteredTextWithShadow(textRenderer, st, width / 2, height / 2 - 4, 0xFFB8BAC0);
			ctx.drawCenteredTextWithShadow(textRenderer, name + " has to press R to allow it.", width / 2, height / 2 + 8, 0xFF64666E);
		}
		String cs = ctl ? (ScreenShare.remoteScreenOpen ? "Controlling · click in their menu · E closes it · Esc = give back"
				: "Controlling · move with your keys and mouse · Esc = give back") : RemoteControl.controlState;
		if (!cs.isEmpty()) ctx.drawCenteredTextWithShadow(textRenderer, cs, width / 2, height - 12, ctl ? 0xFFE89868 : 0xFFB8BAC0);
	}

	// ------------------------------------------------------------------ input while controlling

	private int bit(KeyInput key) {
		GameOptions o = client.options;
		if (o.forwardKey.matchesKey(key)) return RemoteControl.FORWARD;
		if (o.backKey.matchesKey(key)) return RemoteControl.BACK;
		if (o.leftKey.matchesKey(key)) return RemoteControl.LEFT;
		if (o.rightKey.matchesKey(key)) return RemoteControl.RIGHT;
		if (o.jumpKey.matchesKey(key)) return RemoteControl.JUMP;
		if (o.sneakKey.matchesKey(key)) return RemoteControl.SNEAK;
		if (o.sprintKey.matchesKey(key)) return RemoteControl.SPRINT;
		return 0;
	}

	@Override
	public boolean keyPressed(KeyInput key) {
		if (RemoteControl.controlling != null) {
			if (key.key() == GLFW.GLFW_KEY_ESCAPE) { RemoteControl.stopControlling(); return true; }
			GameOptions o = client.options;
			int b = bit(key);
			if (b != 0) { RemoteControl.outHeld |= b; return true; }
			for (int i = 0; i < 9; i++) if (o.hotbarKeys[i].matchesKey(key)) { RemoteControl.outEvents.add("slot:" + i); return true; }
			if (o.dropKey.matchesKey(key)) { RemoteControl.outEvents.add("drop"); return true; }
			if (o.swapHandsKey.matchesKey(key)) { RemoteControl.outEvents.add("swap"); return true; }
			if (o.inventoryKey.matchesKey(key)) { RemoteControl.outEvents.add("inv"); return true; }
			return true;
		}
		return super.keyPressed(key);
	}

	@Override
	public boolean keyReleased(KeyInput key) {
		if (RemoteControl.controlling != null) {
			int b = bit(key);
			if (b != 0) RemoteControl.outHeld &= ~b;
			return true;
		}
		return super.keyReleased(key);
	}

	@Override
	public boolean mouseClicked(Click click, boolean doubled) {
		if (RemoteControl.controlling != null) {
			if (ScreenShare.remoteScreenOpen) {
				if (super.mouseClicked(click, doubled)) return true;
				sendClick(click, true);
				return true;
			}
			int b = click.button() == 0 ? RemoteControl.ATTACK : click.button() == 1 ? RemoteControl.USE : 0;
			if (b != 0) {
				RemoteControl.outHeld |= b;
				RemoteControl.outEvents.add(click.button() == 0 ? "attack" : "use");
			}
			return true;
		}
		return super.mouseClicked(click, doubled);
	}

	@Override
	public boolean mouseReleased(Click click) {
		if (RemoteControl.controlling != null) {
			if (ScreenShare.remoteScreenOpen) { sendClick(click, false); return true; }
			if (click.button() == 0) RemoteControl.outHeld &= ~RemoteControl.ATTACK;
			if (click.button() == 1) RemoteControl.outHeld &= ~RemoteControl.USE;
			return true;
		}
		return super.mouseReleased(click);
	}

	private void sendClick(Click click, boolean down) {
		if (fw <= 0 || fh <= 0) return;
		double rx = (click.x() - fx) / fw, ry = (click.y() - fy) / fh;
		if (rx < 0 || ry < 0 || rx > 1 || ry > 1) return;
		com.google.gson.JsonObject c = new com.google.gson.JsonObject();
		c.addProperty("b", click.button());
		c.addProperty("x", Math.round(rx * 10000) / 10000.0);
		c.addProperty("y", Math.round(ry * 10000) / 10000.0);
		c.addProperty("d", down);
		RemoteControl.outEvents.add(c);
	}

	@Override
	public void mouseMoved(double mouseX, double mouseY) {
		if (grabbed && RemoteControl.controlling != null) {
			if (!Double.isNaN(lastMx)) {
				// same feel as moving your own mouse in game
				double gs = client.getWindow().getScaleFactor();
				double sens = client.options.getMouseSensitivity().getValue() * 0.6 + 0.2;
				double k = sens * sens * sens * 8.0;
				RemoteControl.outDx += (mouseX - lastMx) * gs * k;
				RemoteControl.outDy += (mouseY - lastMy) * gs * k;
			}
			lastMx = mouseX;
			lastMy = mouseY;
			return;
		}
		lastMx = Double.NaN;
		super.mouseMoved(mouseX, mouseY);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double h, double v) {
		if (RemoteControl.controlling != null && !ScreenShare.remoteScreenOpen && v != 0) {
			RemoteControl.outEvents.add("scroll:" + (int) Math.signum(v));
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, h, v);
	}
}
