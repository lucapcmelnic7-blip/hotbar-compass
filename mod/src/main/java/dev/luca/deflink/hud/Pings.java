package dev.luca.deflink.hud;

import dev.luca.deflink.config.Config;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

/** Connection delay in milliseconds: mine in the corner, everybody's in the Tab list, teammates' on their frames. */
public final class Pings {
	private Pings() {}

	/** Mine to the server I'm on, or -1 (single player, or the server hasn't measured it yet). */
	public static int mine() {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null || mc.getNetworkHandler() == null || mc.isInSingleplayer()) return -1;
		var e = mc.getNetworkHandler().getPlayerListEntry(mc.player.getUuid());
		return e == null || e.getLatency() <= 0 ? -1 : e.getLatency();
	}

	public static int color(int ms) { return ms < 0 ? 0xFF8A8C92 : ms < 80 ? 0xFF6FE08A : ms < 150 ? 0xFFD8E85A : ms < 250 ? 0xFFFFB347 : 0xFFFF6B5E; }

	/** Bottom right corner. */
	public static void render(DrawContext ctx) {
		MinecraftClient mc = MinecraftClient.getInstance();
		Config c = Config.get();
		if (!c.myPing || c.panicHidden || mc.options.hudHidden || mc.player == null) return;
		int ms = mine();
		if (ms < 0) return;
		String t = ms + " ms";
		ctx.drawText(mc.textRenderer, t, ctx.getScaledWindowWidth() - mc.textRenderer.getWidth(t) - 4, ctx.getScaledWindowHeight() - 11, color(ms), true);
	}

	/** Small number, right-aligned at x. */
	public static void small(DrawContext ctx, int ms, float x, float y) {
		var tr = MinecraftClient.getInstance().textRenderer;
		String t = ms < 0 ? "?" : String.valueOf(Math.min(ms, 9999));
		var m = ctx.getMatrices();
		m.pushMatrix();
		m.translate(x, y);
		m.scale(0.5f, 0.5f);
		ctx.drawText(tr, t, -tr.getWidth(t), 0, color(ms), true);
		m.popMatrix();
	}
}
