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
		controlBtn = addDrawableChild(DButton.make(Text.literal("Take control"), b -> {
			if (RemoteControl.controlling != null) RemoteControl.stopControlling();
			else RemoteControl.requestControl(uuid);
		}).dimensions(width - 196, 4, 96, 18).build());
		addDrawableChild(DButton.make(Text.literal("Stop watching"), b -> close()).dimensions(width - 98, 4, 94, 18).build());
		var c = dev.luca.deflink.config.Config.get();
		addDrawableChild(DButton.make(Text.literal(resLabel(c.shareRes)), b -> {
			int[] opts = {480, 720, 1080, 1440};
			int i = 0;
			while (i < opts.length && opts[i] != c.shareRes) i++;
			c.shareRes = opts[(i + 1) % opts.length];
			dev.luca.deflink.config.Config.save();
			ScreenShare.settingsChanged();
			b.setMessage(Text.literal(resLabel(c.shareRes)));
		}).dimensions(width - 290, 4, 90, 18).build());
		addDrawableChild(DButton.make(Text.literal(c.shareFps + " fps"), b -> {
			int[] opts = {10, 20, 30, 60};
			int i = 0;
			while (i < opts.length && opts[i] != c.shareFps) i++;
			c.shareFps = opts[(i + 1) % opts.length];
			dev.luca.deflink.config.Config.save();
			ScreenShare.settingsChanged();
			b.setMessage(Text.literal(c.shareFps + " fps"));
		}).dimensions(width - 346, 4, 52, 18).build());
	}

	private static String resLabel(int r) { return r == 0 ? "1440p" : r + "p"; }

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
		if (ctl && !ScreenShare.remoteScreenOpen()) grab(); else release();
		controlBtn.setMessage(Text.literal(ctl ? "Give back" : "Take control"));
		controlBtn.active = ScreenShare.hasFrame();
		super.render(ctx, mouseX, mouseY, delta);
		String name = TeamStore.get().nameOf(uuid);
		ctx.drawText(textRenderer, name, 8, 9, dev.luca.deflink.ui.Theme.ACC, true);
		String info = ScreenShare.hasFrame() ? ScreenShare.fps() + " fps  ·  " + ScreenShare.kbps() + " KB/s" + (dev.luca.deflink.stream.Lines.straight(uuid) ? "  ·  direct, " + dev.luca.deflink.stream.Lines.ping(uuid) + " ms" : "  ·  through the team host") : "";
		ctx.drawText(textRenderer, info, 14 + textRenderer.getWidth(name), 9, 0xFF8A8C92, false);
		// the picture, as big as fits under the top bar, keeping its shape
		int top = 26;
		String cs = ctl ? (ScreenShare.remoteScreenOpen() ? "Controlling · use their menu like your own · Shift+Esc = give back"
				: "Controlling · every key works (E, Q, 1-9, F5...) · Esc = give back") : RemoteControl.controlState;
		// the hint gets its own strip under the picture, so it never covers their hotbar or a menu
		int bottom = cs.isEmpty() ? 4 : 16;
		if (ScreenShare.hasFrame() && ScreenShare.frameW() > 0) {
			double ar = ScreenShare.frameW() / (double) ScreenShare.frameH();
			int availH = height - top - bottom;
			fw = width - 8;
			fh = (int) (fw / ar);
			if (fh > availH) { fh = availH; fw = (int) (fh * ar); }
			fx = (width - fw) / 2;
			fy = top + (availH - fh) / 2;
			ctx.fill(fx - 1, fy - 1, fx + fw + 1, fy + fh + 1, ctl ? dev.luca.deflink.ui.Theme.ACC : 0xFF2A2A30);
			var m = ctx.getMatrices();
			m.pushMatrix();
			m.translate(fx, fy);
			m.scale(fw / (float) ScreenShare.frameW(), fh / (float) ScreenShare.frameH());
			ctx.drawTexture(RenderPipelines.GUI_TEXTURED, ScreenShare.picture(), 0, 0, 0f, 0f,
					ScreenShare.frameW(), ScreenShare.frameH(), ScreenShare.frameW(), ScreenShare.frameH());
			m.popMatrix();
			if (System.currentTimeMillis() - ScreenShare.lastFrameAt() > 3000)
				ctx.drawCenteredTextWithShadow(textRenderer, "Picture paused (slow connection)...", width / 2, fy + 8, 0xFFFFD24A);
		} else {
			String st = ScreenShare.watchState.isEmpty() ? "Waiting..." : ScreenShare.watchState;
			ctx.drawCenteredTextWithShadow(textRenderer, st, width / 2, height / 2 - 4, 0xFFB8BAC0);
			ctx.drawCenteredTextWithShadow(textRenderer, name + " has to accept it in the popup.", width / 2, height / 2 + 8, 0xFF64666E);
		}
		if (!cs.isEmpty()) ctx.drawCenteredTextWithShadow(textRenderer, cs, width / 2, height - 12, ctl ? dev.luca.deflink.ui.Theme.ACC : 0xFFB8BAC0);
	}

	// ------------------------------------------------------------------ input while controlling

	@Override
	public boolean keyPressed(KeyInput key) {
		if (RemoteControl.controlling != null) {
			if (key.key() == GLFW.GLFW_KEY_ESCAPE && !ScreenShare.remoteScreenOpen()) { RemoteControl.stopControlling(); return true; }
			// Esc with their menu open closes their menu; Shift+Esc gives back control any time
			if (key.key() == GLFW.GLFW_KEY_ESCAPE && (key.modifiers() & GLFW.GLFW_MOD_SHIFT) != 0) { RemoteControl.stopControlling(); return true; }
			RemoteControl.key(key, true);
			return true;
		}
		return super.keyPressed(key);
	}

	@Override
	public boolean keyReleased(KeyInput key) {
		if (RemoteControl.controlling != null) {
			RemoteControl.key(key, false);
			return true;
		}
		return super.keyReleased(key);
	}

	private boolean inFrame(double x, double y) {
		return fw > 0 && x >= fx && y >= fy && x < fx + fw && y < fy + fh;
	}

	@Override
	public boolean mouseClicked(Click click, boolean doubled) {
		if (RemoteControl.controlling != null) {
			if (ScreenShare.remoteScreenOpen()) {
				if (!inFrame(click.x(), click.y()) && super.mouseClicked(click, doubled)) return true;
				if (inFrame(click.x(), click.y())) RemoteControl.pointer((click.x() - fx) / fw, (click.y() - fy) / fh);
			}
			RemoteControl.button(click.button(), true);
			return true;
		}
		return super.mouseClicked(click, doubled);
	}

	@Override
	public boolean mouseReleased(Click click) {
		if (RemoteControl.controlling != null) {
			RemoteControl.button(click.button(), false);
			return true;
		}
		return super.mouseReleased(click);
	}

	private long lastPointer;

	@Override
	public void mouseMoved(double mouseX, double mouseY) {
		if (RemoteControl.controlling != null) {
			if (grabbed) {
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
			long now = System.currentTimeMillis();
			if (ScreenShare.remoteScreenOpen() && inFrame(mouseX, mouseY) && now - lastPointer > 30) {
				lastPointer = now;
				RemoteControl.pointer((mouseX - fx) / fw, (mouseY - fy) / fh);
			}
		}
		lastMx = Double.NaN;
		super.mouseMoved(mouseX, mouseY);
	}

	@Override
	public boolean mouseDragged(Click click, double dx, double dy) {
		if (RemoteControl.controlling != null && ScreenShare.remoteScreenOpen() && inFrame(click.x(), click.y())) {
			RemoteControl.pointer((click.x() - fx) / fw, (click.y() - fy) / fh);
			return true;
		}
		return super.mouseDragged(click, dx, dy);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double h, double v) {
		if (RemoteControl.controlling != null && v != 0) {
			RemoteControl.scroll(v);
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, h, v);
	}
}
