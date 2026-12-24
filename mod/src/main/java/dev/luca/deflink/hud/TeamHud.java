package dev.luca.deflink.hud;

import dev.luca.deflink.config.Config;
import dev.luca.deflink.team.StateSender;
import dev.luca.deflink.team.MateState;
import dev.luca.deflink.team.TeamStore;
import dev.luca.deflink.ui.Theme;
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
		if (mc.player == null) return;
		TextRenderer tr = mc.textRenderer;
		Theme.frame();
		long nowMs = System.currentTimeMillis();
		hpDt = hpAt == 0 ? 0 : Math.min(0.1f, (nowMs - hpAt) / 1000f);
		hpAt = nowMs;
		int w = ctx.getScaledWindowWidth(), h = ctx.getScaledWindowHeight();
		liveBanners(ctx, tr, w); // always shown, even with everything hidden
		if (cfg.panicHidden || mc.options.hudHidden) return;
		TeamStore ts = TeamStore.get();
		String myDim = mc.world == null ? "" : mc.world.getRegistryKey().getValue().toString();
		String mySrv = dev.luca.deflink.team.StateSender.currentServer(mc);

		// --- world labels: deaths and pings
		for (TeamStore.Death d : ts.deaths) {
			if (!sameWorldAs(d.name, d.dim, d.server, myDim, mySrv)) continue;
			double[] s = Project.toScreen(d.pos.add(0, 1.6, 0), w, h);
			if (s != null) death(ctx, tr, d, s, w, h);
		}
		if (cfg.showWaypoints) {
			for (TeamStore.Waypoint wp : ts.waypoints) {
				if (!sameWorld(wp.dim, wp.server, myDim, mySrv)) continue;
				waypoint(ctx, tr, wp, w, h, mc);
			}
		}
		for (TeamStore.Ping p : ts.pings) {
			if (!sameWorldAs(p.name, p.dim, p.server, myDim, mySrv)) continue;
			ping(ctx, tr, p, w, h, cfg);
		}

		// --- cards over teammates' heads
		if (cfg.cardStyle != Config.CardStyle.OFF) {
			List<Object[]> cards = new ArrayList<>();
			for (MateState ms : ts.mates()) {
				if (ms.offline || ms.dead || ms.uuid.equals(ts.myUuid())) continue;
				if (!sameWorldAs(ms.name, ms.dim, ms.server, myDim, mySrv)) continue;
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

		dev.luca.deflink.team.VoiceNotes.render(ctx, tr, w, h);
		pinned(ctx, tr, w, h, cfg);
		if (cfg.framesEnabled) frames(ctx, tr, w, h, cfg, ts, mc);
		if (cfg.armorHud) armorHud(ctx, tr, w, h, mc);
		if (cfg.killFeed) killFeed(ctx, tr, w, h, ts);
		if (cfg.voiceList) voiceList(ctx, tr, w, h, ts, mc);
		toasts(ctx, tr, w, h, cfg, ts);
		String pet = mc.currentScreen == null ? dev.luca.deflink.cosmetics.Pets.lookedAt(mc) : null;
		if (pet != null) ctx.drawCenteredTextWithShadow(tr, pet, w / 2, h / 2 + 12, 0xE0FFFFFF);
		if (!ts.notice.isEmpty() && System.currentTimeMillis() - ts.noticeTime < 5000) {
			long age = System.currentTimeMillis() - ts.noticeTime;
			float k = Math.min(Theme.in(ts.noticeTime, 200), Theme.moves() ? Math.min(1, (5000 - age) / 300f) : 1);
			int tw = tr.getWidth(ts.notice), nx = w / 2 - tw / 2 - 8, ny = h - 82 + Math.round((1 - k) * 8), a = (int) (k * 255);
			if (a > 10 && mc.currentScreen == null) {
				glass(ctx, nx, ny, tw + 16, 15, a * 0xB8 / 255, 0);
				ctx.fill(nx + 2, ny + 14, nx + 2 + (int) ((tw + 12) * Math.max(0, 1 - age / 5000f)), ny + 15, a << 24 | Theme.ACC & 0xFFFFFF);
				ctx.drawText(tr, ts.notice, nx + 8, ny + 4, a << 24 | 0xFFFFFF, true);
			}
		}
	}

	// ------------------------------------------------------------------ pings (CS2 style)

	public static int pingColor(String kind) {
		return switch (kind) {
			case "enemy", "danger" -> 0xFFFF4A4A;
			case "loot" -> 0xFFFFD24A;
			case "defend" -> 0xFF5A8CFF;
			case "help" -> 0xFFFF9A3C;
			default -> 0xFF55FFFF;
		};
	}

	static String pingLabel(String kind) {
		return switch (kind) {
			case "enemy" -> "ENEMY";
			case "danger" -> "DANGER";
			case "loot" -> "LOOT";
			case "defend" -> "DEFEND";
			case "help" -> "HELP";
			default -> "GO HERE";
		};
	}

	static ItemStack pingIcon(String kind) {
		return new ItemStack(switch (kind) {
			case "enemy" -> Items.IRON_SWORD;
			case "danger" -> Items.TNT;
			case "loot" -> Items.CHEST;
			case "defend" -> Items.SHIELD;
			case "help" -> Items.GOLDEN_APPLE;
			default -> Items.COMPASS;
		});
	}

	/** A ping on a player follows that player (just above their head) while they're loaded; otherwise the spot. */
	public static net.minecraft.util.math.Vec3d livePos(TeamStore.Ping p) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (p.target != null && !p.target.isEmpty() && mc.world != null) {
			float td = mc.getRenderTickCounter().getTickProgress(true);
			for (AbstractClientPlayerEntity o : mc.world.getPlayers())
				if (o.getName().getString().equalsIgnoreCase(p.target)) {
					p.pos = o.getLerpedPos(td).add(0, o.getHeight() + 0.5, 0); // keep the last spot when they leave
					return p.pos;
				}
		}
		return p.pos;
	}

	/**
	 * A CS2-style ping: a round badge with an icon and a colored ring, a small pin pointing at the exact
	 * spot, rings pulsing out of it, the type above and the distance below. Off screen it sits on the edge
	 * with an arrow.
	 */
	private static void ping(DrawContext ctx, TextRenderer tr, TeamStore.Ping p, int w, int h, Config cfg) {
		long now = System.currentTimeMillis();
		long age = now - p.time;
		long life = cfg.pingSeconds * 1000L;
		if (age > life) return;
		double[] s = Project.toScreenOrEdge(livePos(p), w, h, 18);
		int col = pingColor(p.kind) & 0xFFFFFF;
		float fade = Math.min(1f, (life - age) / 1000f);
		int a = (int) (255 * fade);
		float x = (float) s[0], y = (float) s[1];
		String dist = Math.round(s[2]) + "m";
		boolean danger = p.kind.equals("danger") || p.kind.equals("enemy");
		// pops in: grows past full size, then settles
		float t = Math.min(1f, age / 220f);
		float pop = t < 1 ? (float) (1 + Math.sin(t * Math.PI) * 0.35) * t : 1f;
		float R = 8.5f * pop;
		if (s[3] == 1) {
			float cy = y - 14; // badge floats above the exact spot; the pin points down to it
			// pulse rings from the spot (two, offset), faster for danger
			int period = danger ? 700 : 1100;
			for (int k = 0; k < 2; k++) {
				float ph = ((age + k * period / 2) % period) / (float) period;
				int ra = (int) (a * (1 - ph) * 0.7f);
				Circles.ring(ctx, x, y, 3 + ph * 16, 1.2f, (ra << 24) | col);
			}
			Circles.disc(ctx, x, y, 1.6f, (a << 24) | col);
			// the pin: a thin line from the badge down to the spot
			ctx.fill((int) x, (int) (cy + R - 1), (int) x + 1, (int) y - 2, ((a * 3 / 4) << 24) | col);
			// badge: soft shadow, dark glass, colored ring, icon
			Circles.disc(ctx, x, cy + 1, R + 1.5f, ((a / 3) << 24));
			Circles.disc(ctx, x, cy, R, ((a * 0xD0 / 255) << 24) | 0x15161A);
			Circles.ring(ctx, x, cy, R, 1.6f, (a << 24) | col);
			if (danger && age < 1600 && (age / 200) % 2 == 0) Circles.ring(ctx, x, cy, R + 3, 1f, ((a / 2) << 24) | col);
			if (a > 40) {
				var m = ctx.getMatrices();
				m.pushMatrix();
				m.translate(x, cy);
				float ic = 0.62f * pop;
				m.scale(ic, ic);
				ctx.drawItem(pingIcon(p.kind), -8, -8);
				m.popMatrix();
			}
			// label pill above, distance and who below
			String label = pingLabel(p.kind) + (p.target != null && !p.target.isEmpty() ? " · " + p.target : "");
			int tw = tr.getWidth(label);
			int ly = (int) (cy - R - 13);
			ctx.fill((int) x - tw / 2 - 4, ly - 2, (int) x + tw / 2 + 4, ly + 9, (Math.min(a, 0xA0) << 24) | 0x0E0E10);
			ctx.fill((int) x - tw / 2 - 4, ly + 9, (int) x + tw / 2 + 4, ly + 10, (a << 24) | col);
			ctx.drawText(tr, label, (int) x - tw / 2, ly, (a << 24) | 0xFFFFFF, false);
			ctx.drawCenteredTextWithShadow(tr, dist + "  " + p.name, (int) x, (int) y + 5, (a << 24) | 0xC8C8CC);
		} else {
			// off screen: the badge on the edge with an arrow pointing toward it
			double ang = s[4];
			float bx = (float) (x - Math.cos(ang) * 10), by = (float) (y - Math.sin(ang) * 10);
			arrowHead(ctx, (int) x, (int) y, ang, (a << 24) | col);
			Circles.disc(ctx, bx, by, 7, ((a * 0xD0 / 255) << 24) | 0x15161A);
			Circles.ring(ctx, bx, by, 7, 1.4f, (a << 24) | col);
			var m = ctx.getMatrices();
			m.pushMatrix();
			m.translate(bx, by);
			m.scale(0.5f, 0.5f);
			ctx.drawItem(pingIcon(p.kind), -8, -8);
			m.popMatrix();
			ctx.drawCenteredTextWithShadow(tr, dist, (int) bx, (int) by + 9, (a << 24) | col);
		}
	}

	/** Where someone died: a skull badge with their name, fading as time runs out. */
	private static void death(DrawContext ctx, TextRenderer tr, TeamStore.Death d, double[] s, int w, int h) {
		float x = (float) s[0], y = (float) s[1];
		float left = 1 - (System.currentTimeMillis() - d.time) / (Config.get().deathBeaconSeconds * 1000f);
		double off = Math.hypot(x - w / 2.0, y - h / 2.0);
		float r = off < 70 ? 9 : 7;
		Circles.disc(ctx, x, y + 1, r + 1.5f, 0x50000000);
		Circles.disc(ctx, x, y, r, 0xD015161A);
		Circles.ring(ctx, x, y, r, 1.4f, 0xFFB9BECC);
		var m = ctx.getMatrices();
		m.pushMatrix();
		m.translate(x, y);
		m.scale(r / 13f, r / 13f);
		ctx.drawItem(new ItemStack(Items.SKELETON_SKULL), -8, -8);
		m.popMatrix();
		Heads.draw(ctx, d.from, x + r * 0.45f, y + r * 0.35f, 6, 0xFFFFFFFF);
		if (off < 70) {
			String t = d.name + " died here · " + Math.round(s[2]) + "m", t2 = Math.max(0, (int) (left * Config.get().deathBeaconSeconds / 60)) + " min left";
			int tw = tr.getWidth(t);
			glass(ctx, (int) x - tw / 2 - 4, (int) (y + r + 4), tw + 8, 13, 0xA8, 0);
			ctx.drawText(tr, t, (int) x - tw / 2, (int) (y + r + 7), 0xFFE4E6EE, false);
			ctx.fill((int) x - tw / 2 - 3, (int) (y + r + 16), (int) x - tw / 2 - 3 + (int) ((tw + 6) * Math.max(0, left)), (int) (y + r + 17), 0xFFB9BECC);
		} else ctx.drawCenteredTextWithShadow(tr, Math.round(s[2]) + "m", (int) x, (int) (y + r + 3), 0xFFB9BECC);
	}

	private static int pinnedBottom;

	/** The project you pinned, and an event that's about to start. */
	private static void pinned(DrawContext ctx, TextRenderer tr, int w, int h, Config cfg) {
		int y = Math.max(h / 2 - 60, cfg.toastPos.ax > 0.5f && cfg.toastPos.ay < 0.5f ? toastBottom : 0); // below the popups
		pinnedBottom = 0;
		long now = System.currentTimeMillis();
		dev.luca.deflink.team.Docs.Doc ev = null;
		for (var d : dev.luca.deflink.team.Docs.of("poll")) {
			long at = dev.luca.deflink.team.Polls.at(d);
			if (at > now && at - now < 900_000 && dev.luca.deflink.team.Polls.myVote(d) != 2 && (ev == null || at < dev.luca.deflink.team.Polls.at(ev))) ev = d;
		}
		if (ev != null) {
			long s = (dev.luca.deflink.team.Polls.at(ev) - now) / 1000;
			String t = dev.luca.deflink.net.Wire.str(ev.d(), "q", ""), c = s / 60 + ":" + String.format(java.util.Locale.ROOT, "%02d", s % 60);
			t = tr.trimToWidth(t, 110);
			int tw = Math.max(tr.getWidth(t) + tr.getWidth(c) + 30, 80), x = w - tw - 4;
			glass(ctx, x, y, tw, 16, 0xA0, Theme.ACC);
			ctx.drawText(tr, t, x + 7, y + 4, 0xFFFFFFFF, true);
			ctx.drawText(tr, c, x + tw - 6 - tr.getWidth(c), y + 4, s < 60 ? 0xFFFF7A6B : Theme.ACC, true);
			y += 20;
			pinnedBottom = y;
		}
		var p = cfg.pinnedProject.isEmpty() ? null : dev.luca.deflink.team.Docs.get("project", cfg.pinnedProject);
		if (p == null) return;
		var goals = dev.luca.deflink.team.Projects.goals(p.d());
		String srv = dev.luca.deflink.net.Wire.str(p.d(), "srv", "");
		int n = Math.min(6, goals.size()), pw = 118, ph = 17 + n * 13, x = w - pw - 4;
		float all = dev.luca.deflink.team.Projects.progress(p.d());
		pinnedBottom = y + ph + 6;
		glass(ctx, x, y, pw, ph, 0x98, all >= 1 ? Theme.GOOD : Theme.ACC);
		String pc = (int) (all * 100) + "%";
		ctx.drawText(tr, tr.trimToWidth(dev.luca.deflink.net.Wire.str(p.d(), "title", ""), pw - 40), x + 7, y + 4, 0xFFFFFFFF, true);
		ctx.drawText(tr, pc, x + pw - 5 - tr.getWidth(pc), y + 4, all >= 1 ? Theme.GOOD : Theme.ACC, true);
		for (int i = 0; i < n; i++) {
			var g = goals.get(i);
			int gy = y + 16 + i * 13, have = dev.luca.deflink.team.Projects.have(g.item(), srv);
			var m = ctx.getMatrices();
			m.pushMatrix();
			m.translate(x + 6, gy);
			m.scale(0.7f, 0.7f);
			ctx.drawItem(new ItemStack(g.item()), 0, 0);
			m.popMatrix();
			String c = Math.min(have, 99999) + "/" + g.want();
			ctx.drawText(tr, c, x + 20, gy + 1, have >= g.want() ? Theme.GOOD : 0xFFD5D7DE, true);
			Theme.bar(ctx, x + 20, gy + 9, pw - 26, 3, have / (float) g.want(), have >= g.want() ? Theme.GOOD : Theme.ACC);
		}
	}



	/** A pixel arrow head pointing along the angle. */
	private static void arrowHead(DrawContext ctx, int x, int y, double ang, int c) {
		double cos = Math.cos(ang), sin = Math.sin(ang);
		for (int d = 0; d < 7; d++) {
			int half = d / 2;
			for (int o = -half; o <= half; o++) {
				int px = (int) Math.round(x - cos * d - sin * o), py = (int) Math.round(y - sin * d + cos * o);
				ctx.fill(px, py, px + 1, py + 1, c);
			}
		}
	}

	static boolean sameWorld(String dim, String srv, String myDim, String mySrv) {
		if (dim != null && !dim.isEmpty() && !dim.equals(myDim)) return false;
		return srv == null || srv.isEmpty() || sameServer(srv, mySrv);
	}

	/**
	 * Same world as a teammate? If I can see them, yes (this covers LAN worlds, different spellings of the
	 * same address, proxies...). Otherwise compare the server addresses loosely.
	 */
	public static boolean sameWorldAs(String who, String dim, String srv, String myDim, String mySrv) {
		// asked for every teammate, ping and marker every frame: remember the answer for a moment
		long now = System.currentTimeMillis();
		if (now - sameAt > 250) { sameAt = now; SAME.clear(); }
		String key = who + "|" + dim + "|" + srv + "|" + myDim;
		Boolean b = SAME.get(key);
		if (b == null) SAME.put(key, b = sameWorldNow(who, dim, srv, myDim, mySrv));
		return b;
	}

	private static final java.util.Map<String, Boolean> SAME = new java.util.HashMap<>();
	private static long sameAt;

	private static boolean sameWorldNow(String who, String dim, String srv, String myDim, String mySrv) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world != null && who != null) {
			for (AbstractClientPlayerEntity p : mc.world.getPlayers()) if (p.getName().getString().equalsIgnoreCase(who)) return true;
		}
		TeamStore ts = TeamStore.get();
		if (who != null && who.equalsIgnoreCase(ts.myName())) return true;
		// in my tab list = on my server for sure (LAN, Essential worlds and proxies all give different addresses)
		if (who != null && mc.getNetworkHandler() != null && mc.getNetworkHandler().getPlayerListEntry(who) != null)
			return dim == null || dim.isEmpty() || dim.equals(myDim);
		return sameWorld(dim, srv, myDim, mySrv);
	}

	/** "Play.Example.net:25565" and "play.example.net" are the same server. */
	public static String normServer(String s) {
		if (s == null) return "";
		s = s.trim().toLowerCase(java.util.Locale.ROOT);
		if (s.endsWith(":25565")) s = s.substring(0, s.length() - 6);
		if (s.endsWith(".")) s = s.substring(0, s.length() - 1);
		return s;
	}

	public static boolean sameServer(String a, String b) {
		String x = normServer(a), y = normServer(b);
		if (x.equals(y)) return true;
		// mc.example.net vs play.example.net vs example.net: same main domain counts
		return !x.isEmpty() && !y.isEmpty() && !x.matches("[0-9.:]+") && root(x).equals(root(y));
	}

	private static String root(String host) {
		int c = host.indexOf(':');
		if (c >= 0) host = host.substring(0, c);
		String[] p = host.split("\\.");
		return p.length >= 2 ? p[p.length - 2] + "." + p[p.length - 1] : host;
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


	// ------------------------------------------------------------------ cards

	public static void card(DrawContext ctx, TextRenderer tr, MateState ms, double[] s, Config cfg) {
		double dist = s[2];
		float scale = (float) (cfg.cardSize * MathHelper.clamp(10.0 / Math.max(dist, 1), 0.55, 1.0));
		Matrix3x2fStack m = ctx.getMatrices();
		m.pushMatrix();
		m.translate((float) s[0], (float) s[1]);
		m.scale(scale, scale);
		int bgA = (int) (MathHelper.clamp(cfg.cardBackground, 0f, 0.9f) * 255) << 24;
		if (cfg.cardStyle == Config.CardStyle.MINIMAL) {
			// just a heart and the health number, colored by how hurt they are
			String hp = hpText(ms);
			int tw = tr.getWidth(hp) + 12;
			float f = ms.maxHp <= 0 ? 1 : Math.min(1f, (ms.hp + ms.absorption) / ms.maxHp);
			int col = f > 0.6f ? 0xFFFFFFFF : f > 0.3f ? 0xFFFFD24A : 0xFFFF5555;
			if (bgA != 0) ctx.fill(-tw / 2 - 2, -13, tw / 2 + 2, -2, bgA);
			if (!ms.status.isEmpty()) title(ctx, tr, ms, -25, cfg);
			ctx.drawGuiTexture(RenderPipelines.GUI_TEXTURED, HEART_F, -tw / 2, -12, 9, 9);
			ctx.drawText(tr, hp, -tw / 2 + 11, -11, col, true);
		} else if (cfg.cardStyle == Config.CardStyle.BAR) {
			// a slim health bar (absorption in gold) with totems at the end
			int w = 60, x0 = -w / 2, y0 = -9;
			hpBar(ctx, ms, x0 - 1, y0 - 2, w + 2, 7, true);
			title(ctx, tr, ms, y0 - 12, cfg);
			if (ms.hurtAt > 0 && System.currentTimeMillis() - ms.hurtAt < 300) ctx.fill(x0, y0, x0 + w, y0 + 4, 0x60FFFFFF);
			if (cfg.cardTotems && ms.totems >= 0) {
				Matrix3x2fStack mm = ctx.getMatrices();
				mm.pushMatrix();
				mm.translate(x0 + w + 3, y0 - 4);
				mm.scale(0.75f, 0.75f);
				ctx.drawItem(new ItemStack(Items.TOTEM_OF_UNDYING), 0, 0);
				mm.popMatrix();
				ctx.drawText(tr, String.valueOf(ms.totems), x0 + w + 16, y0 - 1, ms.totems == 0 ? 0xFFFF5555 : 0xFFFFFFFF, true);
			}
			ctx.drawText(tr, hpText(ms), x0 - 3 - tr.getWidth(hpText(ms)), y0 - 2, 0xFFFFFFFF, true);
		} else if (cfg.cardStyle == Config.CardStyle.COMPACT) {
			int w = 56;
			int x0 = -w / 2, y0 = -14;
			if (!ms.status.isEmpty()) title(ctx, tr, ms, y0 - 11, cfg);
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
			boolean showBar = cfg.cardHotbar && ms.hotbar != null;
			boolean showHand = cfg.cardHand && !showBar && !ms.hand.isEmpty();
			int rows = (cfg.cardHearts && !ms.hidden.contains("health") ? 11 : 0)
					+ (cfg.cardArmor && !ms.hidden.contains("armor") ? (cfg.cardDurability ? 26 : 20) : 0)
					+ (showBar ? 15 : 0)
					+ (!counters.isEmpty() || showHand ? 18 : 0) + 6;
			int x0 = -w / 2, y0 = -rows - 2;
			title(ctx, tr, ms, y0 - 9, cfg);
			ctx.fill(x0 + 1, y0, x0 + w - 1, y0 + rows, bgA);
			ctx.fill(x0, y0 + 1, x0 + 1, y0 + rows - 1, bgA);
			ctx.fill(x0 + w - 1, y0 + 1, x0 + w, y0 + rows - 1, bgA);
			ctx.fill(x0 + 2, y0, x0 + w - 2, y0 + 1, 0xC0000000 | TeamStore.get().teamColor); // team colour strip
			if (ms.hurtAt > 0 && Theme.moves()) { float hf = 1 - (System.currentTimeMillis() - ms.hurtAt) / 350f; if (hf > 0) ctx.fill(x0, y0, x0 + w, y0 + rows, (int) (hf * 90) << 24 | 0xFF3020); }
			int y = y0 + 3;
			if (cfg.cardHearts && !ms.hidden.contains("health")) {
				if (cfg.cardBar) {
					hpBar(ctx, ms, x0 + 4, y + 1, w - 30, 7, true);
					ctx.drawText(tr, hpText(ms), x0 + w - 4 - tr.getWidth(hpText(ms)), y + 1, 0xFFFFFFFF, true);
				} else {
					hearts(ctx, x0 + 4, y, ms.hp, ms.maxHp, ms.absorption, 9);
					if (ms.maxHp > 20 || ms.absorption > 0) ctx.drawText(tr, hpText(ms), x0 + w - 4 - tr.getWidth(hpText(ms)), y + 1, 0xFFFFFFFF, true);
				}
				y += 11;
			}
			if (cfg.cardArmor && !ms.hidden.contains("armor")) {
				for (int i = 0; i < 4; i++) {
					ItemStack a = ms.armor[i];
					if (a.isEmpty()) continue;
					ctx.drawItem(a, x0 + 3 + i * 17, y);
					ctx.drawStackOverlay(tr, a, x0 + 3 + i * 17, y);
					if (cfg.cardDurability && a.isDamageable()) durability(ctx, tr, a, x0 + 3 + i * 17 + 8, y + 16);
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
				y += cfg.cardDurability ? 26 : 20;
			}
			if (showBar) {
				// their hotbar, small, with the held slot lit up
				for (int i = 0; i < 9; i++) {
					int sx = x0 + 4 + i * 12;
					boolean sel = i == ms.selected;
					ctx.fill(sx, y, sx + 11, y + 11, sel ? dev.luca.deflink.ui.Theme.acc(0xC0) : 0x60000000);
					if (sel) ctx.fill(sx + 1, y + 1, sx + 10, y + 10, 0xA0141416);
					ItemStack st = ms.hotbar.get(i);
					if (st.isEmpty()) continue;
					Matrix3x2fStack hm = ctx.getMatrices();
					hm.pushMatrix();
					hm.translate(sx + 1.5f, y + 1.5f);
					hm.scale(0.5f, 0.5f);
					ctx.drawItem(st, 0, 0);
					hm.popMatrix();
					if (st.getCount() > 1) {
						hm.pushMatrix();
						hm.translate(sx + 11, y + 6);
						hm.scale(0.5f, 0.5f);
						String n = String.valueOf(st.getCount());
						ctx.drawText(tr, n, -tr.getWidth(n), 0, 0xFFFFFFFF, true);
						hm.popMatrix();
					}
				}
				y += 15;
			}
			int cx = x0 + 3;
			if (showHand) {
				ctx.fill(cx - 1, y - 1, cx + 17, y + 17, dev.luca.deflink.ui.Theme.acc(0x60));
				ctx.drawItem(ms.hand, cx, y);
				ctx.drawStackOverlay(tr, ms.hand, cx, y);
				cx += 22;
			}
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

	/** This week's award, floating above the card. */
	private static void title(DrawContext ctx, TextRenderer tr, MateState ms, int y, Config cfg) {
		if (!ms.status.isEmpty()) {
			// what they're up to comes first, in a small pill with its icon
			int tw = tr.getWidth(ms.status), x = -(tw + 13) / 2;
			ctx.fill(x - 3, y - 2, x + tw + 16, y + 9, 0x90101014);
			var im = ctx.getMatrices();
			im.pushMatrix();
			im.translate(x, y - 1);
			im.scale(0.55f, 0.55f);
			Item it = Registries.ITEM.get(Identifier.of(dev.luca.deflink.team.Status.icon(ms.status)));
			ctx.drawItem(new ItemStack(it), 0, 0);
			im.popMatrix();
			ctx.drawText(tr, ms.status, x + 13, y, dev.luca.deflink.team.Status.color(ms.status), false);
			y -= 12;
		}
		if (!cfg.showAwards) return;
		var t = dev.luca.deflink.team.Awards.of(ms.uuid);
		if (t == null) return;
		String s = "✦ " + t.title() + " ✦";
		int col = dev.luca.deflink.team.Awards.color(t.group());
		if (Theme.fancy()) col = Theme.mix(col, 0xFFFFFFFF, (float) (Math.sin(System.currentTimeMillis() / 500.0) * 0.5 + 0.5) * 0.35f);
		ctx.drawText(tr, s, -tr.getWidth(s) / 2, y, col, true);
	}

	/** A team waypoint: a small flag badge with its name and distance (fainter when far away). */
	private static void waypoint(DrawContext ctx, TextRenderer tr, TeamStore.Waypoint wp, int w, int h, MinecraftClient mc) {
		double[] s = Project.toScreen(wp.pos.add(0, 1.2, 0), w, h);
		if (s == null) return;
		float x = (float) s[0], y = (float) s[1];
		int col = wp.color & 0xFFFFFF;
		// near the crosshair = full detail, otherwise just the pin
		double off = Math.hypot(x - w / 2.0, y - h / 2.0);
		boolean look = off < 60;
		float grow = WP.merge(wp.id, 0f, Float::sum);
		grow += ((look ? 1 : 0) - grow) * (Theme.moves() ? Math.min(1, hpDt * 12) : 1);
		WP.put(wp.id, grow);
		int a = 0xB0 + (int) (0x4F * grow);
		float r = 5 + grow * 2, cy = y - 7 - grow * 2;
		// a map pin: round head with a point standing on the spot
		for (int i = 0; i < 6; i++) { int half = Math.max(0, Math.round((6 - i) * r / 9f) - 1); ctx.fill((int) x - half, (int) (cy + r - 1) + i, (int) x + half + 1, (int) (cy + r) + i, a << 24 | col); }
		Circles.disc(ctx, x, cy + 1, r + 1.4f, 0x50000000);
		Circles.disc(ctx, x, cy, r, a << 24 | col);
		Circles.disc(ctx, x, cy, r * 0.62f, a << 24 | 0x15161A);
		Circles.disc(ctx, x, cy, r * 0.3f, a << 24 | col);
		if (grow > 0.5f && Theme.fancy()) { float ph = System.currentTimeMillis() % 1500 / 1500f; Circles.ring(ctx, x, y, 2 + ph * 10, 1, (int) (160 * (1 - ph) * grow) << 24 | col); }
		String d = Math.round(s[2]) + "m";
		if (look) {
			int nw = tr.getWidth(wp.name), dw = tr.getWidth(d), tw = nw + dw + 14, bx = (int) x - tw / 2, by = (int) (cy - r - 17);
			glass(ctx, bx, by, tw, 14, 0xB0, 0xFF000000 | col);
			ctx.drawText(tr, wp.name, bx + 6, by + 3, 0xFFFFFFFF, true);
			ctx.drawText(tr, d, bx + tw - 4 - dw, by + 3, 0xFF000000 | lighten(col), true);
		} else ctx.drawCenteredTextWithShadow(tr, d, (int) x, (int) y + 2, a << 24 | 0xC8C8CC);
	}

	private static final java.util.Map<String, Float> WP = new java.util.HashMap<>();

	private static final java.util.Map<String, Long> lastTalk = new java.util.HashMap<>();

	/**
	 * Discord-style list of who's talking: heads with a green ring while they speak. People stay on the
	 * list for a while after talking, fading out.
	 */
	private static void voiceList(DrawContext ctx, TextRenderer tr, int w, int h, TeamStore ts, MinecraftClient mc) {
		long now = System.currentTimeMillis();
		for (var e : dev.luca.deflink.team.Voice.speaking.entrySet()) lastTalk.put(e.getKey(), e.getValue());
		if (dev.luca.deflink.team.Voice.isTalking()) lastTalk.put(ts.myUuid(), now);
		lastTalk.values().removeIf(t -> now - t > 12_000);
		if (lastTalk.isEmpty()) return;
		List<java.util.Map.Entry<String, Long>> rows = new ArrayList<>(lastTalk.entrySet());
		rows.sort((a, b) -> ts.nameOf(a.getKey()).compareToIgnoreCase(ts.nameOf(b.getKey())));
		int x = 6, y = h / 2 - rows.size() * 9;
		for (var r : rows) {
			String u = r.getKey();
			boolean me = u.equals(ts.myUuid());
			boolean talking = me ? dev.luca.deflink.team.Voice.isTalking() : now - r.getValue() < 400;
			long since = now - r.getValue();
			int a = since > 9000 ? (int) (255 * (12000 - since) / 3000f) : 255;
			if (a < 10) continue;
			String name = me ? "You" : ts.nameOf(u);
			int tw = tr.getWidth(name);
			ctx.fill(x - 2, y - 2, x + 22 + tw, y + 14, (Math.min(a, 0x90) << 24));
			head(ctx, u, x, y, 12);
			if (talking) { // drawn over the head, so it's never hidden behind it
				float pulse = (float) (Math.sin(now / 120.0) * 0.5 + 0.5);
				Circles.ring(ctx, x + 6, y + 6, 8.5f + pulse, 1.6f, (a << 24) | 0x43B581);
			}
			ctx.drawText(tr, name, x + 18, y + 2, (a << 24) | (talking ? 0xFFFFFF : 0xB0B0B8), true);
			y += 18;
		}
	}

	/** Team colour made readable as text (never too dark). */
	static int lighten(int rgb) {
		int r = rgb >> 16 & 0xFF, g = rgb >> 8 & 0xFF, b = rgb & 0xFF;
		int max = Math.max(r, Math.max(g, b));
		if (max < 160) { float k = 160f / Math.max(1, max); r = Math.min(255, (int) (r * k + 30)); g = Math.min(255, (int) (g * k + 30)); b = Math.min(255, (int) (b * k + 30)); }
		return r << 16 | g << 8 | b;
	}

	/** Kill feed on the right: teammates' kills in green, teammates dying in red. */
	private static void killFeed(DrawContext ctx, TextRenderer tr, int w, int h, TeamStore ts) {
		long now = System.currentTimeMillis();
		int y = Math.max(h / 3, Math.max(pinnedBottom, Config.get().toastPos.ax > 0.5f && Config.get().toastPos.ay < 0.5f ? toastBottom : 0) + 2); // under the other things on the right
		for (TeamStore.Kill k : new ArrayList<>(ts.kills)) {
			long age = now - k.time;
			if (age > 8000) continue;
			int a = age > 7000 ? (int) (255 * (8000 - age) / 1000f) : 255;
			if (a < 8) continue;
			String sword = " ⚔ ";
			int tw = tr.getWidth(k.killer) + tr.getWidth(sword) + tr.getWidth(k.victim);
			int x = w - tw - 10;
			int slide = age < 200 ? (int) ((1 - age / 200f) * 20) : 0;
			int bg = k.teamDeath ? 0x60500000 : k.teamKill ? 0x60004010 : 0x60000000;
			ctx.fill(x - 4 + slide, y - 2, w - 4 + slide, y + 10, (Math.min(a, 0x90) << 24) | (bg & 0xFFFFFF));
			if (k.teamDeath || k.teamKill) ctx.fill(w - 6 + slide, y - 2, w - 4 + slide, y + 10, (a << 24) | (k.teamDeath ? 0xFF4A4A : 0x4CD94C));
			int cx = x + slide;
			ctx.drawText(tr, k.killer, cx, y, (a << 24) | (k.teamKill ? 0x7CE07C : 0xFF8080), true);
			cx += tr.getWidth(k.killer);
			ctx.drawText(tr, sword, cx, y, (a << 24) | 0xCCCCCC, true);
			cx += tr.getWidth(sword);
			ctx.drawText(tr, k.victim, cx, y, (a << 24) | (k.teamDeath ? 0x7CE07C : 0xFF8080), true);
			y += 13;
		}
	}

	/** "You're live" and "X is controlling you" banners at the top. */
	private static void liveBanners(DrawContext ctx, TextRenderer tr, int w) {
		TeamStore ts = TeamStore.get();
		long now = System.currentTimeMillis();
		int y = 3;
		if (dev.luca.deflink.team.RemoteControl.isControlled()) {
			String t = ts.nameOf(dev.luca.deflink.team.RemoteControl.controlledBy) + " is controlling your game  ·  Esc = stop";
			int tw = tr.getWidth(t);
			ctx.fill(w / 2 - tw / 2 - 8, y, w / 2 + tw / 2 + 8, y + 14, 0xD0300808);
			ctx.fill(w / 2 - tw / 2 - 8, y + 13, w / 2 + tw / 2 + 8, y + 14, 0xFFFF4A4A);
			ctx.drawText(tr, t, w / 2 - tw / 2, y + 3, 0xFFFFFFFF, false);
			y += 17;
		}
		if (dev.luca.deflink.team.ScreenShare.isSharing()) {
			List<String> names = new ArrayList<>();
			for (String u : dev.luca.deflink.team.ScreenShare.watchers()) names.add(ts.nameOf(u));
			String t = "LIVE  " + String.join(", ", names) + " watching";
			int tw = tr.getWidth(t) + 8;
			ctx.fill(w / 2 - tw / 2 - 4, y, w / 2 + tw / 2 + 4, y + 12, 0xA0000000);
			Circles.disc(ctx, w / 2f - tw / 2f + 3, y + 6, 2.5f, (now / 500) % 2 == 0 ? 0xFFFF3030 : 0xFF801818);
			ctx.drawText(tr, t, w / 2 - tw / 2 + 8, y + 2, 0xFFFFFFFF, false);
		}
	}

	/** Your own armor and held item with durability, left of the hotbar. */
	private static void armorHud(DrawContext ctx, TextRenderer tr, int w, int h, MinecraftClient mc) {
		if (mc.player == null || mc.options.hudHidden) return;
		java.util.List<ItemStack> items = new ArrayList<>();
		for (net.minecraft.entity.EquipmentSlot slot : new net.minecraft.entity.EquipmentSlot[]{
				net.minecraft.entity.EquipmentSlot.HEAD, net.minecraft.entity.EquipmentSlot.CHEST,
				net.minecraft.entity.EquipmentSlot.LEGS, net.minecraft.entity.EquipmentSlot.FEET,
				net.minecraft.entity.EquipmentSlot.MAINHAND, net.minecraft.entity.EquipmentSlot.OFFHAND}) {
			ItemStack st = mc.player.getEquippedStack(slot);
			if (!st.isEmpty() && st.isDamageable()) items.add(st);
		}
		int x = w / 2 - 91 - 26 - items.size() * 0, y = h - 22 - items.size() * 18;
		for (ItemStack st : items) {
			ctx.drawItem(st, x, y);
			int pct = durabilityPercent(st);
			ctx.drawText(tr, pct + "%", x - 2 - tr.getWidth(pct + "%"), y + 4, pct > 50 ? 0xFF7CE07C : pct > 20 ? 0xFFFFD24A : 0xFFFF5555, true);
			y += 18;
		}
	}

	/** Durability % in small text, centered on x, colored green to red. */
	public static void durability(DrawContext ctx, TextRenderer tr, ItemStack st, int x, int y) {
		int pct = durabilityPercent(st);
		String t = pct + "%";
		int col = pct > 50 ? 0xFF7CE07C : pct > 20 ? 0xFFFFD24A : 0xFFFF5555;
		Matrix3x2fStack m = ctx.getMatrices();
		m.pushMatrix();
		m.translate(x, y);
		m.scale(0.6f, 0.6f);
		ctx.drawText(tr, t, -tr.getWidth(t) / 2, 0, col, true);
		m.popMatrix();
	}

	public static int durabilityPercent(ItemStack st) {
		if (!st.isDamageable() || st.getMaxDamage() <= 0) return 100;
		return Math.round(100f * (st.getMaxDamage() - st.getDamage()) / st.getMaxDamage());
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

	public static void head(DrawContext ctx, String uuid, int x, int y, int size) { Heads.draw(ctx, uuid, x, y, size, 0xFFFFFFFF); }

	/** A dark glass panel with cut corners and a coloured edge on the left. */
	static void glass(DrawContext ctx, int x, int y, int w, int h, int alpha, int edge) {
		int bg = Math.max(0, Math.min(255, alpha)) << 24 | Theme.mix(Theme.BOTTOM, 0xFF000000, 0.35f) & 0xFFFFFF, bg2 = Math.max(0, Math.min(255, alpha)) << 24 | Theme.TOP & 0xFFFFFF;
		ctx.fillGradient(x + 1, y, x + w - 1, y + h, bg2, bg);
		ctx.fill(x, y + 1, x + 1, y + h - 1, bg2);
		ctx.fill(x + w - 1, y + 1, x + w, y + h - 1, bg2);
		if (alpha > 60) ctx.fill(x + 2, y, x + w - 1, y + 1, (alpha / 9) << 24 | 0xFFFFFF);
		if (edge != 0) ctx.fill(x, y + 1, x + 2, y + h - 1, edge);
	}

	/** Health that glides, with a light trail behind it when it drops: uuid -> {shown, trail}. */
	private static final java.util.Map<String, float[]> HP = new java.util.HashMap<>();
	private static long hpAt;
	private static float hpDt;

	private static float[] smoothHp(String uuid, float v) {
		float[] f = HP.computeIfAbsent(uuid, k -> new float[]{v, v});
		if (!Theme.moves()) { f[0] = f[1] = v; return f; }
		f[0] += (v - f[0]) * Math.min(1, hpDt * 12);
		if (f[1] < f[0]) f[1] = f[0]; else f[1] = Math.max(f[0], f[1] - hpDt * 0.45f);
		return f;
	}

	/** Health as a bar: green to red, absorption in gold on top, a pale trail where health was just lost. */
	static void hpBar(DrawContext ctx, MateState ms, int x, int y, int w, int h, boolean abs) {
		float max = Math.max(1, ms.maxHp);
		float[] f = smoothHp(ms.uuid, Math.min(1, ms.hp / max));
		ctx.fill(x, y, x + w, y + h, 0xD0000000);
		int iw = w - 2, a = Math.round(iw * f[0]), t = Math.round(iw * f[1]);
		int col = f[0] > 0.6f ? 0xFF4FCB63 : f[0] > 0.3f ? 0xFFF2C335 : 0xFFF0483E;
		if (t > a) ctx.fill(x + 1 + a, y + 1, x + 1 + t, y + h - 1, 0xC0FFE3D8);
		if (a > 0) ctx.fillGradient(x + 1, y + 1, x + 1 + a, y + h - 1, Theme.mix(col, 0xFFFFFFFF, 0.25f), Theme.mix(col, 0xFF000000, 0.2f));
		if (abs && ms.absorption > 0) { int g = Math.round(iw * Math.min(1, ms.absorption / max)); ctx.fill(x + 1, y + 1, x + 1 + g, y + 2 + h / 4, 0xFFFFD75A); }
	}

	// ------------------------------------------------------------------ team frames

	public static int[] framesSize(Config cfg, int count) {
		int fw = 140, fh = 26;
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
				case DISTANCE -> Double.compare(far(sa, me, mc), far(sb, me, mc));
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
			int fx = cfg.framesVertical ? 0 : i * 142, fy = cfg.framesVertical ? i * 28 : 0;
			frame(ctx, tr, mem, ts.mates.get(mem.uuid), fx, fy, bg, cfg, me, mc);
			i++;
		}
		m.popMatrix();
	}

	private static double far(MateState s, Vec3d me, MinecraftClient mc) {
		return s.pos == null || mc.world == null || !sameWorldAs(s.name, s.dim, s.server, mc.world.getRegistryKey().getValue().toString(), StateSender.currentServer(mc)) ? 1e9 : s.pos.distanceTo(me);
	}

	private static final java.util.Map<String, Long> FRAME_IN = new java.util.HashMap<>();

	private static void frame(DrawContext ctx, TextRenderer tr, TeamStore.Member mem, MateState ms, int x, int y, int bg, Config cfg, Vec3d me, MinecraftClient mc) {
		final int W = 140, H = 26;
		boolean dead = ms != null && ms.dead;
		boolean off = !mem.online || ms == null || ms.offline;
		long now = System.currentTimeMillis();
		// a new card slides in
		x -= Math.round((1 - Theme.in(FRAME_IN.computeIfAbsent(mem.uuid, k -> now), 300)) * 40);
		boolean talk = dev.luca.deflink.team.Voice.speaking.containsKey(mem.uuid);
		int edge = off ? 0xFF55575E : dead ? 0xFFB03030 : talk ? 0xFF55E07A : 0xFF000000 | lighten(TeamStore.get().teamColor);
		glass(ctx, x, y, W, H, Math.max(0, bg >>> 24), edge);
		if (!off && !dead) {
			// red flash when they take damage, a slow red pulse while they're low
			long since = now - ms.hurtAt;
			if (since < 400) ctx.fill(x + 2, y, x + W, y + H, (int) (0x70 * (1 - since / 400f)) << 24 | 0xFF2020);
			if (!ms.hidden.contains("health") && ms.hp > 0 && ms.hp <= 6) {
				float pulse = Theme.moves() ? 0.5f + 0.5f * (float) Math.sin(now / 180.0) : 1;
				ctx.fillGradient(x + 2, y, x + W, y + H, (int) (0x20 + 0x38 * pulse) << 24 | 0xFF2020, 0);
			}
		}
		int tx = x + 6;
		if (cfg.frameHead) {
			if (talk) { float p = Theme.moves() ? (float) (Math.sin(now / 90.0) * 0.5 + 0.5) : 1; int o = 1 + Math.round(p); ctx.fill(x + 5 - o, y + 4 - o, x + 23 + o, y + 22 + o, 0xFF55E07A); }
			Heads.draw(ctx, mem.uuid, x + 5, y + 4, 18, off ? 0xFF606068 : dead ? 0xFFC08080 : 0xFFFFFFFF);
			tx = x + 28;
		}
		int rx = x + W - 5;
		String right = "";
		if (!off && cfg.frameTotems && ms.totems >= 0) {
			String t = String.valueOf(ms.totems);
			ctx.drawText(tr, t, rx - tr.getWidth(t), y + 4, ms.totems == 0 ? 0xFFFF5555 : 0xFFFFFFFF, true);
			Matrix3x2fStack m = ctx.getMatrices();
			m.pushMatrix();
			m.translate(rx - tr.getWidth(t) - 12, y + 2);
			m.scale(0.68f, 0.68f);
			ctx.drawItem(new ItemStack(Items.TOTEM_OF_UNDYING), 0, 0);
			m.popMatrix();
			right = t;
		}
		if (cfg.frameName) {
			String n = TeamStore.get().tagPrefix() + TeamStore.shown(mem.uuid, mem.name);
			int room = rx - tx - (right.isEmpty() ? 0 : tr.getWidth(right) + 15), nw = tr.getWidth(n);
			ctx.drawText(tr, tr.trimToWidth(n, room), tx, y + 4, off ? 0xFF888A92 : 0xFFFFFFFF, true);
			if (!off && !ms.status.isEmpty() && room - nw > 22) ctx.drawText(tr, tr.trimToWidth(ms.status, room - nw - 5), tx + nw + 5, y + 4, dev.luca.deflink.team.Status.color(ms.status), true);
		}
		if (off) {
			// in Deflink but not sending game info (main menu, loading, or between servers) is not "offline"
			ctx.drawText(tr, mem.online ? "in the menu" : "offline", tx, y + 14, mem.online ? 0xFF7CB07C : 0xFF6E7079, true);
			return;
		}
		String d = "";
		// metres only make sense in the same world; otherwise say where they are
		boolean here = mc.world != null && sameWorldAs(ms.name, ms.dim, ms.server, mc.world.getRegistryKey().getValue().toString(), StateSender.currentServer(mc));
		if (cfg.frameDistance && ms.pos != null && !dead) d = here ? Math.round(ms.pos.distanceTo(me)) + "m" : elsewhere(ms, mc);
		int dw = d.isEmpty() ? 0 : tr.getWidth(d) + (cfg.frameArrow && here ? 10 : 0) + 4;
		if (dead) ctx.drawText(tr, "died", tx, y + 14, 0xFFFF6B6B, true);
		else if (cfg.frameHearts && !ms.hidden.contains("health")) {
			if (cfg.frameStyle == Config.FrameStyle.BAR) {
				String hp = hpText(ms);
				int bw = Math.max(20, rx - tx - dw - tr.getWidth(hp) - 4);
				hpBar(ctx, ms, tx, y + 14, bw, 7, cfg.frameAbsorption);
				ctx.drawText(tr, hp, tx + bw + 3, y + 14, 0xFFE4E6EC, true);
			} else {
				Matrix3x2fStack m = ctx.getMatrices();
				m.pushMatrix();
				m.translate(tx, y + 14);
				m.scale(0.75f, 0.75f);
				hearts(ctx, 0, 0, ms.hp, ms.maxHp, cfg.frameAbsorption ? ms.absorption : 0, 8);
				m.popMatrix();
			}
		}
		if (!d.isEmpty()) {
			ctx.drawText(tr, d, rx - tr.getWidth(d), y + 14, 0xFFB4B6BE, true);
			// a real arrow, turning towards them
			if (cfg.frameArrow && here) {
				float yaw = mc.player.getYaw(mc.getRenderTickCounter().getTickProgress(true)) + 180f;
				pointer(ctx, rx - tr.getWidth(d) - 7, y + 17.5f, (float) Math.toRadians(Project.bearing(me, ms.pos) - yaw), Theme.ACC);
			}
		}
		if (cfg.frameArmor && !ms.hidden.contains("armor")) {
			// lowest armour piece as a thin line along the bottom
			int low = ms.lowestArmorPercent();
			if (low < 100) {
				int c = low > 50 ? 0xFF55D06A : low > 25 ? 0xFFF2C335 : 0xFFF0483E;
				ctx.fill(x + 3, y + H - 2, x + W - 3, y + H - 1, 0x50000000);
				ctx.fill(x + 3, y + H - 2, x + 3 + (W - 6) * low / 100, y + H - 1, c);
				if (cfg.frameDurability) {
					String t = low + "%";
					Matrix3x2fStack m = ctx.getMatrices();
					m.pushMatrix();
					m.translate(x + W - 3, y + H - 6.5f);
					m.scale(0.5f, 0.5f);
					ctx.drawText(tr, t, -tr.getWidth(t), 0, c, true);
					m.popMatrix();
				}
			}
		}
		if (cfg.showPings && cfg.frameHead && ms.ping >= 0) Pings.small(ctx, ms.ping, x + 23, y + 19);
		if (cfg.frameHidden && !ms.hidden.isEmpty()) ctx.fill(x + W - 3, y + 1, x + W - 1, y + 4, 0xFFFFAA00);
	}

	/** Short words for a teammate who isn't in my world. */
	private static String elsewhere(MateState ms, MinecraftClient mc) {
		if (ms.server != null && !ms.server.isEmpty() && !sameServer(ms.server, StateSender.currentServer(mc))) return "away";
		String d = ms.dim == null ? "" : ms.dim.substring(ms.dim.indexOf(':') + 1);
		return switch (d) {
			case "overworld" -> "Overworld"; case "the_nether" -> "Nether"; case "the_end" -> "End";
			default -> d.isEmpty() ? "away" : d.length() > 10 ? d.substring(0, 10).replace('_', ' ') : d.replace('_', ' ');
		};
	}

	/** A small solid arrow, turned by an angle (0 = up). */
	static void pointer(DrawContext ctx, float x, float y, float ang, int col) {
		Matrix3x2fStack m = ctx.getMatrices();
		m.pushMatrix();
		m.translate(x, y);
		m.rotate(ang);
		for (int i = 0; i < 5; i++) { int half = i / 2 + (i > 3 ? 1 : 0); ctx.fill(-half, i - 4, half + 1, i - 3, col); }
		ctx.fill(0, 1, 1, 4, col);
		m.popMatrix();
	}


	// ------------------------------------------------------------------ toasts

	private static int toastBottom;

	private static void toasts(DrawContext ctx, TextRenderer tr, int w, int h, Config cfg, TeamStore ts) {
		toastBottom = 0;
		if (ts.toasts.isEmpty()) return;
		Config.HudPos pos = cfg.toastPos;
		int tw = 184;
		int x = Math.round(pos.ax * w + pos.dx - pos.ax * tw);
		int y = Math.round(pos.ay * h + pos.dy);
		long now = System.currentTimeMillis();
		for (TeamStore.Toast t : new ArrayList<>(ts.toasts)) {
			if (t.request != null && t.request.dismissed) continue;
			if (t.answered || t.isPopup()) continue; // questions get their own popup window
			long life = 6_000, left = life - (now - t.time);
			float in = Theme.in(t.time, 260), out = Theme.moves() ? Math.max(0, Math.min(1, left / 260f)) : 1, k = Math.min(in, out);
			boolean fromRight = pos.ax > 0.5f;
			// slides in with a little overshoot, and out the same way
			float over = Theme.fancy() && in < 1 ? (float) Math.sin(in * Math.PI) * 5 : 0;
			int slide = Math.round((1 - k) * (tw + 12) - over) * (fromRight ? 1 : -1), a = (int) (k * 255);
			int bx = x + slide, th = t.sub == null ? 20 : 28;
			if (a < 6) continue;
			ctx.fill(bx + 1, y + 2, bx + tw + 1, y + th + 2, a / 5 << 24);
			glass(ctx, bx, y, tw, th, a * 0xE0 / 255, 0);
			ctx.fillGradient(bx, y + 1, bx + 3, y + th - 1, a << 24 | Theme.mix(t.color, 0xFFFFFFFF, 0.3f) & 0xFFFFFF, a << 24 | t.color & 0xFFFFFF);
			// thin line showing how long it stays
			ctx.fill(bx + 3, y + th - 1, bx + 3 + (int) ((tw - 4) * Math.max(0, Math.min(1, left / (float) life))), y + th, a * 0x90 / 255 << 24 | t.color & 0xFFFFFF);
			int tx = bx + 9;
			if (t.item != null) {
				Identifier id = Identifier.tryParse(t.item);
				if (id != null && Registries.ITEM.containsId(id)) {
					Item it = Registries.ITEM.get(id);
					ctx.fill(tx - 2, y + (th - 18) / 2, tx + 16, y + (th + 18) / 2, 0x40000000);
					ctx.drawItem(new ItemStack(it), tx - 1, y + (th - 16) / 2);
					tx += 21;
				}
			}
			ctx.drawText(tr, tr.trimToWidth(t.text, bx + tw - tx - 5), tx, y + (t.sub == null ? 6 : 5), a << 24 | 0xFFFFFF, true);
			if (t.sub != null) ctx.drawText(tr, tr.trimToWidth(t.sub, bx + tw - tx - 5), tx, y + 16, a << 24 | 0xA8AAB3, false);
			y += Math.round((th + 3) * (Theme.moves() ? Math.min(1, out * 1.5f) : 1));
			toastBottom = y + 3;
		}
	}
}
