package dev.luca.deflink.cosmetics;

import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.player.PlayerEntity;

import java.util.UUID;

/** Someone next to you is doing an emote: one tap of the emote key and you do it with them, in step. */
public final class JoinIn {
	private JoinIn() {}

	private static final double NEAR = 8;

	/** Whom I could join right now, or null. */
	public static PlayerEntity who() {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null || mc.world == null) return null;
		UUID me = mc.player.getUuid();
		String myLead = Cosmetics.leadOf(me);
		PlayerEntity best = null;
		double bd = NEAR * NEAR;
		for (PlayerEntity p : mc.world.getPlayers()) {
			if (p == mc.player || p.isInvisible()) continue;
			double d = p.squaredDistanceTo(mc.player);
			if (d >= bd) continue;
			Object[] e = Cosmetics.emoteOf(p.getUuid());
			if (e == null || ((String) e[0]).startsWith("duo_")) continue;
			String lead = Cosmetics.leadOf(p.getUuid());
			if (lead.equals(Cosmetics.id(me)) || Cosmetics.emoteOf(me) != null && lead.equals(myLead)) continue; // we already dance together
			bd = d;
			best = p;
		}
		return best;
	}

	private static String seen = "";
	private static long seenAt;

	/** The hint above the hotbar (a few seconds for every new emote near me; the key works as long as they go on). */
	public static void render(DrawContext ctx) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null || mc.options.hudHidden || Config.get().panicHidden || mc.currentScreen != null || DeflinkClient.emoteKey.isUnbound()) return;
		PlayerEntity p = who();
		if (p == null || Cosmetics.fighting()) return;
		Object[] e = Cosmetics.emoteOf(p.getUuid());
		if (e == null) return;
		Catalog.Emote em = Catalog.emote((String) e[0]);
		if (em == null) return;
		String key = p.getUuidAsString() + e[0];
		long now = System.currentTimeMillis();
		if (!key.equals(seen)) { seen = key; seenAt = now; }
		long age = now - seenAt;
		if (age > 7000) return;
		int others = Cosmetics.together(Cosmetics.leadOf(p.getUuid())) - 1;
		String k = DeflinkClient.emoteKey.getBoundKeyLocalizedText().getString();
		String t = em.name() + " with " + p.getName().getString() + (others > 0 ? " and " + others + (others == 1 ? " other" : " others") : "");
		var tr = mc.textRenderer;
		int kw = tr.getWidth(k) + 8, tw = kw + tr.getWidth(t) + 14, x = ctx.getScaledWindowWidth() / 2 - tw / 2, y = ctx.getScaledWindowHeight() - 100;
		int a = (int) (255 * Math.min(1, Math.min(age / 200f, (7000 - age) / 400f)));
		if (a < 10) return;
		ctx.fill(x, y, x + tw, y + 17, a * 0xB0 / 255 << 24 | 0x101014);
		ctx.fill(x + 3, y + 3, x + 3 + kw, y + 14, a << 24 | 0xE4E6EC);
		ctx.fill(x + 3, y + 13, x + 3 + kw, y + 14, a << 24 | 0x9A9CA6);
		ctx.drawText(tr, k, x + 7, y + 4, a << 24 | 0x202228, false);
		ctx.drawText(tr, t, x + kw + 9, y + 5, a << 24 | 0xFFFFFF, true);
	}
}
