package dev.luca.deflink.hud;

import dev.luca.deflink.config.Config;
import dev.luca.deflink.team.MateState;
import dev.luca.deflink.team.TeamStore;
import dev.luca.deflink.ui.SkinHeads;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix3x2fStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Everything Deflink draws on the HUD except the compass: cards over heads, team frames, pings, deaths, popups. */
public final class TeamHud {
	private TeamHud() {}

	static final Identifier HEART_C = Identifier.ofVanilla("hud/heart/container");
	static final Identifier HEART_F = Identifier.ofVanilla("hud/heart/full");
	static final Identifier HEART_H = Identifier.ofVanilla("hud/heart/half");
	static final Identifier HEART_AF = Identifier.ofVanilla("hud/heart/absorbing_full");
	static final Identifier HEART_AH = Identifier.ofVanilla("hud/heart/absorbing_half");

	public static void render(DrawContext ctx, RenderTickCounter tc) {
		MinecraftClient mc = MinecraftClient.getInstance();
		Config cfg = Config.get();
		if (mc.player == null || cfg.panicHidden) return;
		if (mc.options.hudHidden) return;
		TextRenderer tr = mc.textRenderer;
		int w = ctx.getScaledWindowWidth(), h = ctx.getScaledWindowHeight();
		TeamStore ts = TeamStore.get();
		String myDim = mc.world == null ? "" : mc.world.getRegistryKey().getValue().toString();
		String mySrv = dev.luca.deflink.team.StateSender.currentServer(mc);

		// --- world labels: deaths and pings
		for (TeamStore.Death d : ts.deaths) {
			if (!sameWorld(d.dim, d.server, myDim, mySrv)) continue;
			double[] s = Project.toScreen(d.pos.add(0, 2.5, 0), w, h);
			if (s == null) continue;
			label(ctx, tr, (int) s[0], (int) s[1], d.name + " died  " + Math.round(s[2]) + "m", 0xFFDDDDEE);
			ctx.drawItem(new ItemStack(Items.TOTEM_OF_UNDYING), (int) s[0] - 8, (int) s[1] - 28);
		}
		for (TeamStore.Ping p : ts.pings) {
			if (!sameWorld(p.dim, p.server, myDim, mySrv)) continue;
			double[] s = Project.toScreen(p.pos, w, h);
			if (s == null) continue;
			int col = switch (p.kind) { case "enemy" -> 0xFFFF5555; case "loot" -> 0xFFFFD24A; default -> 0xFF55FFFF; };
			String what = switch (p.kind) { case "enemy" -> "ENEMY"; case "loot" -> "LOOT"; default -> "GO HERE"; };
			int x = (int) s[0], y = (int) s[1];
			ctx.fill(x - 1, y - 14, x + 2, y - 2, col);
			ctx.fill(x - 4, y - 18, x + 5, y - 13, col);
			label(ctx, tr, x, y - 30, what + "  " + Math.round(s[2]) + "m", col);
			ctx.drawCenteredTextWithShadow(tr, (p.target != null ? p.target + " · " : "") + p.name, x, y - 41, 0xFFAAAAAA);
		}

		// --- cards over teammates' heads
		if (cfg.cardStyle != Config.CardStyle.OFF) {
			List<Object[]> cards = new ArrayList<>();
			for (MateState ms : ts.mates()) {
				if (ms.offline || ms.dead || ms.uuid.equals(ts.myUuid())) continue;
				if (!sameWorld(ms.dim, ms.server, myDim, mySrv)) continue;
				Vec3d top = headPos(mc, ms, tc);
				if (top == null) continue;
				double[] s = Project.toScreen(top, w, h);
				if (s == null) continue;
				if (cfg.cardMaxDistance > 0 && s[2] > cfg.cardMaxDistance) continue;
				cards.add(new Object[]{ms, s});
			}
			cards.sort(Comparator.comparingDouble(o -> -((double[]) o[1])[2]));
			for (Object[] o : cards) card(ctx, tr, (MateState) o[0], (double[]) o[1], cfg);
		}

		if (cfg.framesEnabled) frames(ctx, tr, w, h, cfg, ts, mc);
		toasts(ctx, tr, w, h, cfg, ts);
		if (!ts.notice.isEmpty() && System.currentTimeMillis() - ts.noticeTime < 5000) {
			ctx.drawCenteredTextWithShadow(tr, ts.notice, w / 2, h - 75, 0xFFE89868);
		}
	}

	static boolean sameWorld(String dim, String srv, String myDim, String mySrv) {
		if (dim != null && !dim.isEmpty() && !dim.equals(myDim)) return false;
		return srv == null || srv.isEmpty() || srv.equalsIgnoreCase(mySrv);
	}

	/** Above the name tag: from the real entity if we can see it, else from shared coords. */
	static Vec3d headPos(MinecraftClient mc, MateState ms, RenderTickCounter tc) {
		if (mc.world != null) {
			for (AbstractClientPlayerEntity p : mc.world.getPlayers()) {
				if (p.getName().getString().equalsIgnoreCase(ms.name)) {
					return p.getLerpedPos(tc.getTickProgress(true)).add(0, p.getHeight() + 0.75, 0);
				}
			}
		}
		Vec3d sp = ms.smoothPos();
		return sp == null ? null : sp.add(0, 2.55, 0);
	}

	private static void label(DrawContext ctx, TextRenderer tr, int x, int y, String text, int color) {
		int tw = tr.getWidth(text);
		ctx.fill(x - tw / 2 - 3, y - 2, x + tw / 2 + 3, y + 9, 0x70000000);
		ctx.drawText(tr, text, x - tw / 2, y, color, false);
	}

	// ------------------------------------------------------------------ cards

	private static void card(DrawContext ctx, TextRenderer tr, MateState ms, double[] s, Config cfg) {
		double dist = s[2];
		float scale = (float) (cfg.cardSize * MathHelper.clamp(10.0 / Math.max(dist, 1), 0.55, 1.0));
		Matrix3x2fStack m = ctx.getMatrices();
		m.pushMatrix();
		m.translate((float) s[0], (float) s[1]);
		m.scale(scale, scale);
		int bgA = (int) (MathHelper.clamp(cfg.cardBackground, 0f, 0.9f) * 255) << 24;
		if (cfg.cardStyle == Config.CardStyle.COMPACT) {
			int w = 56;
			int x0 = -w / 2, y0 = -14;
			ctx.drawGuiTexture(RenderPipelines.GUI_TEXTURED, HEART_F, x0 + 2, y0 + 2, 9, 9);
			ctx.drawText(tr, hpText(ms), x0 + 13, y0 + 3, 0xFFFFFFFF, true);
			if (cfg.cardTotems && ms.totems >= 0) {
				ctx.drawItem(new ItemStack(Items.TOTEM_OF_UNDYING), x0 + 30, y0 - 2);
				ctx.drawText(tr, String.valueOf(ms.totems), x0 + 46, y0 + 3, ms.totems == 0 ? 0xFFFF5555 : 0xFFFFFFFF, true);
			}
			int low = ms.lowestArmorPercent();
			int dot = low > 50 ? 0xFF55FF55 : low > 25 ? 0xFFFFFF55 : 0xFFFF5555;
			ctx.fill(x0 + w, y0 + 3, x0 + w + 3, y0 + 10, dot);
		} else {
			List<ItemStack> counters = new ArrayList<>();
			if (cfg.cardTotems && ms.totems > 0) counters.add(new ItemStack(Items.TOTEM_OF_UNDYING, ms.totems));
			if (cfg.cardCarts && ms.carts > 0) counters.add(new ItemStack(Items.TNT_MINECART, ms.carts));
			if (cfg.cardPearls && ms.pearls > 0) counters.add(new ItemStack(Items.ENDER_PEARL, Math.min(ms.pearls, 99)));
			if (cfg.cardGapples && ms.gapples > 0) counters.add(new ItemStack(Items.GOLDEN_APPLE, Math.min(ms.gapples, 99)));
			if (cfg.cardCrystals && ms.crystals > 0) counters.add(new ItemStack(Items.END_CRYSTAL, Math.min(ms.crystals, 99)));
			int w = 118;
			int rows = (cfg.cardHearts && !ms.hidden.contains("health") ? 11 : 0)
					+ (cfg.cardArmor && !ms.hidden.contains("armor") ? 20 : 0)
					+ (!counters.isEmpty() ? 18 : 0) + 6;
			int x0 = -w / 2, y0 = -rows - 2;
			ctx.fill(x0 + 1, y0, x0 + w - 1, y0 + rows, bgA);
			ctx.fill(x0, y0 + 1, x0 + 1, y0 + rows - 1, bgA);
			ctx.fill(x0 + w - 1, y0 + 1, x0 + w, y0 + rows - 1, bgA);
			int y = y0 + 3;
			if (cfg.cardHearts && !ms.hidden.contains("health")) {
				hearts(ctx, x0 + 4, y, ms.hp, ms.maxHp, ms.absorption, 9);
				if (ms.maxHp > 20 || ms.absorption > 0) ctx.drawText(tr, hpText(ms), x0 + w - 4 - tr.getWidth(hpText(ms)), y + 1, 0xFFFFFFFF, true);
				y += 11;
			}
			if (cfg.cardArmor && !ms.hidden.contains("armor")) {
				for (int i = 0; i < 4; i++) {
					ItemStack a = ms.armor[i];
					if (a.isEmpty()) continue;
					ctx.drawItem(a, x0 + 3 + i * 17, y);
					ctx.drawStackOverlay(tr, a, x0 + 3 + i * 17, y);
				}
				if (cfg.cardEffects) {
					int ex = x0 + 74;
					for (MateState.Effect e : ms.effects) {
						if (ex > x0 + w - 14) break;
						Identifier id = Identifier.tryParse(e.id);
						if (id == null) continue;
						ctx.drawGuiTexture(RenderPipelines.GUI_TEXTURED, Identifier.of(id.getNamespace(), "mob_effect/" + id.getPath()), ex, y + 2, 12, 12);
						ex += 14;
					}
				}
				y += 20;
			}
			int cx = x0 + 3;
			for (ItemStack st : counters) {
				ctx.drawItem(st, cx, y);
				ctx.drawStackOverlay(tr, st, cx, y);
				cx += 22;
			}
		}
		if (cfg.cardDistance && dist > 8) {
			ctx.drawCenteredTextWithShadow(tr, Math.round(dist) + "m", 0, 2, 0xFFBBBBBB);
		}
		if (cfg.cardHidden && !ms.hidden.isEmpty()) {
			ctx.drawCenteredTextWithShadow(tr, "hides: " + String.join(", ", ms.hidden), 0, cfg.cardDistance && dist > 8 ? 12 : 2, 0xFFFFAA00);
		}
		m.popMatrix();
	}

	static String hpText(MateState ms) {
		float hp = ms.hp + ms.absorption;
		return hp == Math.floor(hp) ? String.valueOf((int) hp) : String.format(java.util.Locale.ROOT, "%.1f", hp);
	}

	/** Vanilla-style row of hearts (10 per row, extra health shown as a number by the caller). */
	static void hearts(DrawContext ctx, int x, int y, float hp, float max, float abs, int step) {
		int total = Math.min(10, Math.max(1, (int) Math.ceil(Math.min(max, 20) / 2)));
		int ihp = (int) Math.ceil(hp);
		for (int i = 0; i < total; i++) {
			int hx = x + i * step;
			ctx.drawGuiTexture(RenderPipelines.GUI_TEXTURED, HEART_C, hx, y, 9, 9);
			if (ihp >= (i + 1) * 2) ctx.drawGuiTexture(RenderPipelines.GUI_TEXTURED, HEART_F, hx, y, 9, 9);
			else if (ihp == i * 2 + 1) ctx.drawGuiTexture(RenderPipelines.GUI_TEXTURED, HEART_H, hx, y, 9, 9);
		}
		int iabs = (int) Math.ceil(abs);
		for (int i = 0; i < Math.min(10 - total, (iabs + 1) / 2); i++) {
			int hx = x + (total + i) * step;
			ctx.drawGuiTexture(RenderPipelines.GUI_TEXTURED, HEART_C, hx, y, 9, 9);
			ctx.drawGuiTexture(RenderPipelines.GUI_TEXTURED, iabs >= (i + 1) * 2 ? HEART_AF : HEART_AH, hx, y, 9, 9);
		}
	}

	public static void head(DrawContext ctx, String uuid, int x, int y, int size) {
		int[] f = SkinHeads.face(uuid);
		float px = size / 8f;
		for (int j = 0; j < 8; j++) {
			for (int i = 0; i < 8; i++) {
				int c = f[j * 8 + i];
				ctx.fill(x + Math.round(i * px), y + Math.round(j * px), x + Math.round((i + 1) * px), y + Math.round((j + 1) * px), c | 0xFF000000);
			}
		}
	}

	// ------------------------------------------------------------------ team frames

	public static int[] framesSize(Config cfg, int count) {
		int fw = 132, fh = 22;
		return cfg.framesVertical ? new int[]{fw, Math.max(fh, count * (fh + 2))} : new int[]{Math.max(fw, count * (fw + 2)), fh};
	}

	private static void frames(DrawContext ctx, TextRenderer tr, int w, int h, Config cfg, TeamStore ts, MinecraftClient mc) {
		List<TeamStore.Member> list = new ArrayList<>();
		for (TeamStore.Member mem : ts.members.values()) if (!mem.uuid.equals(ts.myUuid())) list.add(mem);
		if (list.isEmpty()) return;
		Vec3d me = mc.player.getEntityPos();
		list.sort((a, b) -> {
			MateState sa = ts.mates.get(a.uuid), sb = ts.mates.get(b.uuid);
			if (sa == null || sb == null) return sa == null ? (sb == null ? a.name.compareToIgnoreCase(b.name) : 1) : -1;
			return switch (cfg.frameSort) {
				case NAME -> a.name.compareToIgnoreCase(b.name);
				case DISTANCE -> Double.compare(sa.pos == null ? 1e9 : sa.pos.distanceTo(me), sb.pos == null ? 1e9 : sb.pos.distanceTo(me));
				default -> Float.compare(sa.hp, sb.hp);
			};
		});
		while (list.size() > cfg.framesMax) list.remove(list.size() - 1);
		int[] size = framesSize(cfg, list.size());
		Config.HudPos pos = cfg.framesPos;
		float sc = pos.scale;
		int x = Math.round(pos.ax * w + pos.dx - pos.ax * size[0] * sc);
		int y = Math.round(pos.ay * h + pos.dy - pos.ay * size[1] * sc);
		Matrix3x2fStack m = ctx.getMatrices();
		m.pushMatrix();
		m.translate(x, y);
		m.scale(sc, sc);
		int bg = (int) (MathHelper.clamp(cfg.framesBackground, 0f, 0.9f) * 255) << 24;
		int i = 0;
		for (TeamStore.Member mem : list) {
			int fx = cfg.framesVertical ? 0 : i * 134, fy = cfg.framesVertical ? i * 24 : 0;
			frame(ctx, tr, mem, ts.mates.get(mem.uuid), fx, fy, bg, cfg, me, mc);
			i++;
		}
		m.popMatrix();
	}

	private static void frame(DrawContext ctx, TextRenderer tr, TeamStore.Member mem, MateState ms, int x, int y, int bg, Config cfg, Vec3d me, MinecraftClient mc) {
		ctx.fill(x, y, x + 132, y + 22, bg);
		boolean dead = ms != null && ms.dead;
		boolean off = !mem.online || ms == null || ms.offline;
		long now = System.currentTimeMillis();
		if (!off && !dead) {
			// red flash when they take damage, a slow red pulse while they're low
			long since = now - ms.hurtAt;
			if (since < 400) ctx.fill(x, y, x + 132, y + 22, ((int) (0x60 * (1 - since / 400f)) << 24) | 0xFF2020);
			if (!ms.hidden.contains("health") && ms.hp > 0 && ms.hp <= 6) {
				float pulse = 0.5f + 0.5f * (float) Math.sin(now / 180.0);
				int a = (int) (0x18 + 0x30 * pulse);
				ctx.fill(x, y, x + 132, y + 1, (a * 3 << 24) | 0xFF3030);
				ctx.fill(x, y + 21, x + 132, y + 22, (a * 3 << 24) | 0xFF3030);
			}
		}
		int tx = x + 3;
		if (cfg.frameHead) {
			// green outline while they talk on voice
			if (dev.luca.deflink.team.Voice.speaking.containsKey(mem.uuid)) {
				ctx.fill(x + 2, y + 2, x + 20, y + 20, 0xFF55FF55);
			}
			head(ctx, mem.uuid, x + 3, y + 3, 16);
			if (off) ctx.fill(x + 3, y + 3, x + 19, y + 19, 0xA0101014);
			tx = x + 22;
		}
		if (cfg.frameName) ctx.drawText(tr, mem.name, tx, y + 2, off ? 0xFF888888 : 0xFFFFFFFF, true);
		if (off) {
			ctx.drawText(tr, "offline", tx, y + 12, 0xFF666666, true);
			return;
		}
		if (dead) {
			ctx.drawText(tr, "dead", tx, y + 12, 0xFFFF5555, true);
		} else if (cfg.frameHearts && !ms.hidden.contains("health")) {
			Matrix3x2fStack m = ctx.getMatrices();
			m.pushMatrix();
			m.translate(tx, y + 12);
			m.scale(0.7f, 0.7f);
			hearts(ctx, 0, 0, ms.hp, ms.maxHp, cfg.frameAbsorption ? ms.absorption : 0, 8);
			m.popMatrix();
		}
		int rx = x + 130;
		if (cfg.frameTotems && ms.totems >= 0) {
			String t = String.valueOf(ms.totems);
			ctx.drawText(tr, t, rx - tr.getWidth(t), y + 2, ms.totems == 0 ? 0xFFFF5555 : 0xFFFFFFFF, true);
			Matrix3x2fStack m = ctx.getMatrices();
			m.pushMatrix();
			m.translate(rx - tr.getWidth(t) - 11, y + 1);
			m.scale(0.62f, 0.62f);
			ctx.drawItem(new ItemStack(Items.TOTEM_OF_UNDYING), 0, 0);
			m.popMatrix();
		}
		if (cfg.frameDistance && ms.pos != null && !dead) {
			String d = Math.round(ms.pos.distanceTo(me)) + "m";
			if (cfg.frameArrow) d = arrow(mc, ms.pos) + " " + d;
			ctx.drawText(tr, d, rx - tr.getWidth(d), y + 12, 0xFFAAAAAA, true);
		}
		if (cfg.frameArmor && !ms.hidden.contains("armor")) {
			int low = ms.lowestArmorPercent();
			if (low < 100) ctx.fill(x + 129, y + 20, x + 132, y + 22, low > 50 ? 0xFF55FF55 : low > 25 ? 0xFFFFFF55 : 0xFFFF5555);
		}
		if (cfg.frameHidden && !ms.hidden.isEmpty()) ctx.fill(x, y + 20, x + 3, y + 22, 0xFFFFAA00);
	}

	static String arrow(MinecraftClient mc, Vec3d target) {
		float b = Project.bearing(mc.player.getEntityPos(), target);
		float yaw = (mc.player.getYaw() + 180f) % 360f;
		float rel = ((b - yaw) % 360 + 360) % 360;
		String[] arr = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};
		return arr[Math.round(rel / 45f) & 7];
	}

	// ------------------------------------------------------------------ toasts

	private static void toasts(DrawContext ctx, TextRenderer tr, int w, int h, Config cfg, TeamStore ts) {
		if (ts.toasts.isEmpty()) return;
		Config.HudPos pos = cfg.toastPos;
		int tw = 170;
		int x = Math.round(pos.ax * w + pos.dx - pos.ax * tw);
		int y = Math.round(pos.ay * h + pos.dy);
		long now = System.currentTimeMillis();
		for (TeamStore.Toast t : new ArrayList<>(ts.toasts)) {
			if (t.request != null && t.request.dismissed) continue;
			float age = (now - t.time) / 250f;
			long life = t.request != null ? 15_000 : 6_000;
			long left = life - (now - t.time);
			// slide in from the side, slide out the same way at the end
			int slide = age < 1 ? (int) ((1 - age) * 30) : left < 250 ? (int) ((1 - Math.max(0, left) / 250f) * 30) : 0;
			ctx.fill(x + slide, y, x + tw + slide, y + 26, 0xB0000000);
			ctx.fill(x + slide, y, x + 2 + slide, y + 26, t.color);
			// thin bar showing how long it stays
			int barW = (int) ((tw - 2) * Math.max(0, Math.min(1, left / (float) life)));
			ctx.fill(x + 2 + slide, y + 25, x + 2 + slide + barW, y + 26, (t.color & 0x00FFFFFF) | 0x90000000);
			int tx = x + 6 + slide;
			if (t.item != null) {
				Identifier id = Identifier.tryParse(t.item);
				if (id != null && Registries.ITEM.containsId(id)) {
					Item it = Registries.ITEM.get(id);
					ctx.drawItem(new ItemStack(it), tx, y + 5);
					tx += 20;
				}
			}
			ctx.drawText(tr, tr.trimToWidth(t.text, x + tw + slide - tx - 4), tx, y + 4, 0xFFFFFFFF, true);
			if (t.sub != null) ctx.drawText(tr, tr.trimToWidth(t.sub, x + tw + slide - tx - 4), tx, y + 14, 0xFFAAAAAA, true);
			y += 28;
		}
	}
}
