package dev.luca.deflink.browser;

import dev.luca.deflink.config.Config;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;

/** Shows the browser while you play: a window on the HUD (moved, sized and tilted in the editor) and a screen in the world. */
public final class BrowserHud {
	private BrowserHud() {}

	private static long lastVideoJs;

	/** True when something outside the menu shows the browser (so it should keep running). */
	public static boolean inUse() {
		Config c = Config.get();
		return c.browserHud || c.browser3d != 0;
	}

	public static void tick(MinecraftClient mc) {
		SharedScreens.tick(mc);
		if (!Web.installed()) return;
		Config c = Config.get();
		if (inUse() && !Web.ready()) Web.start();
		// keep the video filling the page after it navigates
		if (c.browserVideoOnly && Web.ready() && System.currentTimeMillis() - lastVideoJs > 2500) {
			lastVideoJs = System.currentTimeMillis();
			Web.videoOnly(true);
		}
	}

	/** Window rectangle on screen: centre x, centre y, width, height (GUI pixels). */
	public static float[] rect(int sw, int sh) {
		Config c = Config.get();
		float w = c.bhW * sw, h = w * Web.H / Web.W;
		return new float[]{c.bhX * sw, c.bhY * sh, w, h};
	}

	public static void renderHud(DrawContext ctx) {
		Config c = Config.get();
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!c.browserHud || c.panicHidden || mc.options.hudHidden) return;
		if (mc.currentScreen instanceof BrowserHudEditor) return;
		draw(ctx, ctx.getScaledWindowWidth(), ctx.getScaledWindowHeight(), false);
	}

	static void draw(DrawContext ctx, int sw, int sh, boolean editing) {
		Config c = Config.get();
		Web.frame();
		float[] r = rect(sw, sh);
		var m = ctx.getMatrices();
		m.pushMatrix();
		m.translate(r[0], r[1]);
		m.rotate((float) Math.toRadians(c.bhRot));
		int w = Math.round(r[2]), h = Math.round(r[3]);
		int a = Math.round(c.bhAlpha * 255);
		// frame with a soft shadow
		for (int i = 1; i <= 4; i++) ctx.fill(-w / 2 - i, -h / 2 - i + 2, w / 2 + i, h / 2 + i + 2, (int) (a * 0.18f * (1 - i / 5f)) << 24);
		ctx.fill(-w / 2 - 1, -h / 2 - 1, w / 2 + 1, h / 2 + 1, (a << 24) | 0x0A0A0C);
		if (Web.hasFrame()) {
			int col = (a << 24) | 0xFFFFFF;
			ctx.drawTexture(RenderPipelines.GUI_TEXTURED, Web.TEX, -w / 2, -h / 2, 0f, 0f, w, h, Web.W, Web.H, Web.W, Web.H, col);
		} else {
			var tr = MinecraftClient.getInstance().textRenderer;
			String s = Web.status();
			ctx.fill(-w / 2, -h / 2, w / 2, h / 2, (a << 24) | 0x18181B);
			ctx.drawCenteredTextWithShadow(tr, tr.trimToWidth(s, w - 6), 0, -4, 0xFFB0B2B8);
		}
		if (editing) {
			ctx.fill(-w / 2 - 1, -h / 2 - 1, w / 2 + 1, -h / 2, dev.luca.deflink.ui.Theme.ACC);
			ctx.fill(-w / 2 - 1, h / 2, w / 2 + 1, h / 2 + 1, dev.luca.deflink.ui.Theme.ACC);
			ctx.fill(-w / 2 - 1, -h / 2, -w / 2, h / 2, dev.luca.deflink.ui.Theme.ACC);
			ctx.fill(w / 2, -h / 2, w / 2 + 1, h / 2, dev.luca.deflink.ui.Theme.ACC);
			// resize handle (bottom right) and rotate handle (top middle)
			ctx.fill(w / 2 - 6, h / 2 - 6, w / 2 + 2, h / 2 + 2, dev.luca.deflink.ui.Theme.ACC);
			ctx.fill(-1, -h / 2 - 14, 1, -h / 2, dev.luca.deflink.ui.Theme.ACC);
			ctx.fill(-4, -h / 2 - 18, 4, -h / 2 - 10, dev.luca.deflink.ui.Theme.ACC);
		}
		m.popMatrix();
	}

	// ------------------------------------------------------------------ in the world

	private static volatile Vec3d drawnPos;
	private static volatile float drawnYaw, drawnW, drawnH;
	private static double aimX = -1, aimY = -1;

	/** Browser pixel under the crosshair on the world screen, or null. */
	static double[] aim(MinecraftClient mc) {
		Config c = Config.get();
		Vec3d p = drawnPos;
		if (!c.b3crosshair || c.browser3d == 0 || p == null || mc.player == null || mc.currentScreen != null || !Web.hasFrame()) return null;
		if (c.browser3d == 2 && (mc.world == null || !c.b3dim.equals(mc.world.getRegistryKey().getValue().toString()))) return null;
		double th = Math.toRadians(-drawnYaw + 180);
		Vec3d xAxis = new Vec3d(Math.cos(th), 0, -Math.sin(th)), n = new Vec3d(Math.sin(th), 0, Math.cos(th));
		Vec3d eye = mc.player.getEyePos(), dir = mc.player.getRotationVec(1f);
		double dn = dir.dotProduct(n);
		if (Math.abs(dn) < 1e-4) return null;
		double t = p.subtract(eye).dotProduct(n) / dn;
		if (t <= 0 || t > 12) return null;
		// something solid in front of the screen wins
		if (mc.crosshairTarget != null && mc.crosshairTarget.getType() != net.minecraft.util.hit.HitResult.Type.MISS
				&& mc.crosshairTarget.getPos().squaredDistanceTo(eye) < t * t - 0.01) return null;
		Vec3d hit = eye.add(dir.multiply(t)).subtract(p);
		double u = hit.dotProduct(xAxis), v = hit.y;
		double bx = (u + drawnW / 2) / drawnW * Web.W, by = (drawnH / 2 - v) / drawnH * Web.H;
		if (bx < 0 || by < 0 || bx >= Web.W || by >= Web.H) return null;
		return new double[]{bx, by};
	}

	/** Every tick, before Minecraft handles clicks: aimed at the screen, a click goes to the page instead. */
	public static void crosshairTick(MinecraftClient mc) {
		double[] a = aim(mc);
		if (a == null) { aimX = aimY = -1; return; }
		if (Math.abs(a[0] - aimX) > 0.5 || Math.abs(a[1] - aimY) > 0.5) Web.move(a[0], a[1]);
		aimX = a[0];
		aimY = a[1];
		while (mc.options.attackKey.wasPressed()) press(a, 0);
		while (mc.options.useKey.wasPressed()) press(a, 1);
	}

	private static void press(double[] a, int button) {
		var info = new net.minecraft.client.input.MouseInput(button, 0);
		net.minecraft.client.gui.Click c = new net.minecraft.client.gui.Click(a[0], a[1], info);
		Web.focus(true);
		Web.click(c, a[0], a[1], false);
		Web.release(c, a[0], a[1]);
	}

	/** Mouse wheel while aiming at the screen scrolls the page (true = handled, so the hotbar doesn't move). */
	public static boolean aimScroll(double amount) {
		MinecraftClient mc = MinecraftClient.getInstance();
		double[] a = aim(mc);
		if (a == null) return false;
		mc.execute(() -> Web.scroll(a[0], a[1], amount));
		return true;
	}

	/** Aiming at the screen right now (for the hint and to keep the hand still). */
	public static boolean aiming() { return aimX >= 0; }

	private static Vec3d followPos;
	private static float followYaw;

	/** Put the world screen 2.5 blocks in front of the player, facing them. */
	public static void pinHere() {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null || mc.world == null) return;
		Config c = Config.get();
		Vec3d eye = mc.player.getEyePos();
		Vec3d look = Vec3d.fromPolar(0, mc.player.getYaw()).multiply(2.5);
		c.b3x = eye.x + look.x; c.b3y = eye.y - 0.1; c.b3z = eye.z + look.z;
		c.b3yaw = mc.player.getYaw();
		c.b3dim = mc.world.getRegistryKey().getValue().toString();
		c.browser3d = 2;
		Config.save();
	}

	public static void renderWorld(WorldRenderContext ctx) {
		SharedScreens.render(ctx);
		Config c = Config.get();
		MinecraftClient mc = MinecraftClient.getInstance();
		if (c.browser3d == 0 || c.panicHidden || mc.player == null || mc.world == null) return;
		Web.frame();
		if (!Web.hasFrame()) return;
		MatrixStack m = ctx.matrices();
		VertexConsumerProvider vcp = ctx.consumers();
		if (m == null || vcp == null) return;
		Vec3d cam = mc.gameRenderer.getCamera().getCameraPos();
		Vec3d pos;
		float yaw;
		if (c.browser3d == 2) {
			if (!c.b3dim.equals(mc.world.getRegistryKey().getValue().toString())) return;
			pos = new Vec3d(c.b3x, c.b3y, c.b3z);
			yaw = c.b3yaw;
		} else {
			// floats ahead of you and follows smoothly
			float td = mc.getRenderTickCounter().getTickProgress(false);
			Vec3d eye = mc.player.getCameraPosVec(td);
			float py = mc.player.getYaw(td);
			Vec3d want = eye.add(Vec3d.fromPolar(0, py).multiply(2.6)).add(0, -0.15, 0);
			if (followPos == null || followPos.squaredDistanceTo(want) > 100) { followPos = want; followYaw = py; }
			followPos = followPos.lerp(want, 0.08);
			followYaw += MathHelper.wrapDegrees(py - followYaw) * 0.08f;
			pos = followPos;
			yaw = followYaw;
		}
		float w = c.b3size, h = w * Web.H / Web.W;
		drawnPos = pos;
		drawnYaw = yaw;
		drawnW = w;
		drawnH = h;
		m.push();
		m.translate(pos.x - cam.x, pos.y - cam.y, pos.z - cam.z);
		// face back toward where the player looked from
		m.multiply(new Quaternionf().rotationY((float) Math.toRadians(-yaw + 180)));
		VertexConsumer vc = vcp.getBuffer(RenderLayers.text(Web.TEX));
		MatrixStack.Entry e = m.peek();
		int light = LightmapTextureManager.MAX_LIGHT_COORDINATE;
		int col = 0xFFFFFFFF;
		float x0 = -w / 2, x1 = w / 2, y0 = -h / 2, y1 = h / 2;
		// front
		vc.vertex(e, x0, y1, 0).color(col).texture(0, 0).light(light);
		vc.vertex(e, x0, y0, 0).color(col).texture(0, 1).light(light);
		vc.vertex(e, x1, y0, 0).color(col).texture(1, 1).light(light);
		vc.vertex(e, x1, y1, 0).color(col).texture(1, 0).light(light);
		// back (mirrored, a bit darker)
		int back = 0xFF505050;
		vc.vertex(e, x1, y1, 0).color(back).texture(1, 0).light(light);
		vc.vertex(e, x1, y0, 0).color(back).texture(1, 1).light(light);
		vc.vertex(e, x0, y0, 0).color(back).texture(0, 1).light(light);
		vc.vertex(e, x0, y1, 0).color(back).texture(0, 0).light(light);
		m.pop();
	}
}
