package dev.luca.deflink.compass;

import dev.luca.deflink.config.Config;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.AttackIndicator;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.Arm;
import net.minecraft.util.Util;
import org.joml.Matrix3x2fStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Brass pocket compass + totem / TNT-minecart counters, drawn next to the hotbar.
 * N/E/S/W stay fixed (north up); the needle's red tip points where you look.
 */
public class CompassHud {
	private static final int R = 17;              // dial radius
	private static final int GROUP_H = 38;        // height of the whole widget

	// Brass palette (RGB, alpha added at draw time)
	private static final int SHADOW      = 0x000000;
	private static final int RIM_DARK    = 0x3A2808;
	private static final int BRASS       = 0xC99A35;
	private static final int BRASS_LIGHT = 0xF0CF6E;
	private static final int BRASS_DARK  = 0x8A6420;
	private static final int CROWN_DARK  = 0x7A5414;
	private static final int CROWN_TOP   = 0xE7C15A;
	private static final int FACE        = 0xF3E9D2;
	private static final int TICK_DARK   = 0x6A5A40;
	private static final int TICK_LIGHT  = 0xB8A888;
	private static final int LETTER      = 0x3A2A18;
	private static final int LETTER_N    = 0xC21E26;
	private static final int NEEDLE_RED  = 0xD8262E;
	private static final int NEEDLE_RED_D= 0x8E1218;
	private static final int NEEDLE_BLUE = 0x2F4F8E;
	private static final int NEEDLE_BLUE_D=0x1C3360;
	private static final int TEXT_DIR    = 0xE7C15A;
	private static final int TEXT_DEG    = 0xFFFFFF;
	private static final int TEXT_AXIS   = 0xA8A8A8;

	private static final String[] DIRS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};

	private float shown = Float.NaN;
	private float velocity = 0f;
	private long lastFrame = 0L;
	private float alpha = 1f;

	private record Counter(ItemStack icon, int count) {}

	public void render(DrawContext ctx, RenderTickCounter tickCounter) {
		MinecraftClient mc = MinecraftClient.getInstance();
		ClientPlayerEntity player = mc.player;
		if (player == null || player.isSpectator()) return;
		Config cfg = Config.get();
		if (cfg.panicHidden) return;
		if (cfg.hideWithF3 && mc.getDebugHud().shouldShowDebugHud()) return;

		List<Counter> counters = collectCounters(player, cfg);
		boolean showCompass = cfg.compassEnabled;
		if (!showCompass && counters.isEmpty()) return;

		TextRenderer tr = mc.textRenderer;
		alpha = Math.max(0.05f, Math.min(1f, cfg.compassOpacity));

		float heading = wrap360(player.getYaw(tickCounter.getTickProgress(true)) + 180f); // 0 = N, 90 = E
		float needle = animate(heading, cfg.swing);

		// --- measure the widget (local coords: x right from 0, y up from 0 = bottom)
		int countersW = 0;
		if (!counters.isEmpty()) {
			int maxText = 0;
			for (Counter c : counters) maxText = Math.max(maxText, tr.getWidth(String.valueOf(c.count())));
			countersW = 16 + 3 + maxText + 6;
		}
		String dir = DIRS[Math.round(heading / 45f) & 7];
		String deg = Math.round(heading) % 360 + "°";
		String axis = axisHint(heading);
		int infoW = 0;
		if (showCompass) {
			if (cfg.showDirection) infoW = Math.max(infoW, tr.getWidth(dir));
			if (cfg.showDegrees) infoW = Math.max(infoW, tr.getWidth(deg));
			if (cfg.showAxisHint) infoW = Math.max(infoW, tr.getWidth(axis));
			if (infoW > 0) infoW += 5;
		}
		int width = countersW + (showCompass ? 2 * R + 2 + infoW : 0);
		float scale = Math.max(0.5f, Math.min(2f, cfg.compassScale));

		// --- anchor
		int sw = ctx.getScaledWindowWidth();
		int sh = ctx.getScaledWindowHeight();
		float ax, ay; // top-left of widget in screen coords
		switch (cfg.position) {
			case TOP_LEFT -> { ax = 4; ay = 4; }
			case TOP_RIGHT -> { ax = sw - 4 - width * scale; ay = 4; }
			case BOTTOM_RIGHT -> { ax = sw - 4 - width * scale; ay = sh - 2 - GROUP_H * scale; }
			default -> {
				int left = sw / 2 + 91 + 6;
				boolean offhandRight = player.getMainArm() == Arm.LEFT;
				if (offhandRight && !player.getOffHandStack().isEmpty()) left += 29;
				else if (!offhandRight && mc.options.getAttackIndicator().getValue() == AttackIndicator.HOTBAR) left += 22;
				ax = left;
				ay = sh - GROUP_H * scale;
			}
		}

		Matrix3x2fStack m = ctx.getMatrices();
		m.pushMatrix();
		m.translate(ax, ay);
		m.scale(scale, scale);
		int bottom = GROUP_H; // local y of the bottom edge

		// --- counters: icon + number, stacked
		int x = 0;
		if (!counters.isEmpty()) {
			int n = counters.size();
			for (int i = 0; i < n; i++) {
				Counter c = counters.get(i);
				int rowTop = bottom - 18 * (n - i);
				ctx.drawItem(c.icon(), x, rowTop);
				ctx.drawText(tr, String.valueOf(c.count()), x + 19, rowTop + 5, a(0xFFFFFF), true);
			}
			x += countersW;
		}

		// --- compass
		if (showCompass) {
			int cx = x + R;
			int cy = bottom - R - 1;
			drawDial(ctx, tr, cx, cy, needle);
			drawMarkers(ctx, player, cx, cy);
			int tx = cx + R + 5;
			List<String[]> lines = new ArrayList<>();
			if (cfg.showDirection) lines.add(new String[]{dir, "dir"});
			if (cfg.showDegrees) lines.add(new String[]{deg, "deg"});
			if (cfg.showAxisHint && !axis.isEmpty()) lines.add(new String[]{axis, "axis"});
			int ty = cy - lines.size() * 10 / 2 + 1;
			for (String[] l : lines) {
				int col = switch (l[1]) { case "dir" -> TEXT_DIR; case "deg" -> TEXT_DEG; default -> TEXT_AXIS; };
				ctx.drawText(tr, l[0], tx, ty, a(col), true);
				ty += 10;
			}
		}
		m.popMatrix();
	}

	private static List<Counter> collectCounters(PlayerEntity player, Config cfg) {
		List<Counter> list = new ArrayList<>();
		if (!cfg.countersEnabled) return list;
		if (cfg.countTotems) add(list, player, Items.TOTEM_OF_UNDYING);
		if (cfg.countCarts) add(list, player, Items.TNT_MINECART);
		return list;
	}

	private static void add(List<Counter> list, PlayerEntity player, Item item) {
		int n = countItem(player, item);
		if (n > 0) list.add(new Counter(new ItemStack(item), n)); // only shown when you have it
	}

	/** Counts the whole inventory, including the off-hand slot. */
	public static int countItem(PlayerEntity player, Item item) {
		PlayerInventory inv = player.getInventory();
		int total = 0;
		for (int i = 0; i < inv.size(); i++) {
			ItemStack s = inv.getStack(i);
			if (s.isOf(item)) total += s.getCount();
		}
		if (inv.size() <= PlayerInventory.OFF_HAND_SLOT) {
			ItemStack off = player.getOffHandStack();
			if (off.isOf(item)) total += off.getCount();
		}
		return total;
	}

	// --------------------------------------------------------------- dial

	/** Teammates (green/aqua), pings (red/aqua/gold) and death spots (grey) on the rim. */
	private void drawMarkers(DrawContext ctx, ClientPlayerEntity player, int cx, int cy) {
		Config cfg = Config.get();
		dev.luca.deflink.team.TeamStore ts = dev.luca.deflink.team.TeamStore.get();
		net.minecraft.util.math.Vec3d me = player.getEntityPos();
		MinecraftClient mc = MinecraftClient.getInstance();
		String myDim = mc.world == null ? "" : mc.world.getRegistryKey().getValue().toString();
		String mySrv = dev.luca.deflink.team.StateSender.currentServer(mc);
		if (cfg.compassTeammates) {
			for (dev.luca.deflink.team.MateState ms : ts.mates()) {
				if (ms.offline || ms.pos == null || ms.uuid.equals(ts.myUuid())) continue;
				if (!ms.dim.isEmpty() && !ms.dim.equals(myDim)) continue;
				headMarker(ctx, cx, cy, dev.luca.deflink.hud.Project.bearing(me, ms.smoothPos()), ms, me);
			}
		}
		if (cfg.compassPings) {
			for (dev.luca.deflink.team.TeamStore.Ping p : ts.pings) {
				if (!p.dim.isEmpty() && !p.dim.equals(myDim)) continue;
				int col = dev.luca.deflink.hud.TeamHud.pingColor(p.kind);
				marker(ctx, cx, cy, dev.luca.deflink.hud.Project.bearing(me, p.pos), col, false);
			}
		}
		if (cfg.showWaypoints) {
			for (dev.luca.deflink.team.TeamStore.Waypoint wp : ts.waypoints) {
				if (!wp.dim.isEmpty() && !wp.dim.equals(myDim)) continue;
				if (!wp.server.isEmpty() && !dev.luca.deflink.hud.TeamHud.sameServer(wp.server, mySrv)) continue;
				marker(ctx, cx, cy, dev.luca.deflink.hud.Project.bearing(me, wp.pos), 0xFF000000 | wp.color, false);
			}
		}
		if (cfg.compassDeaths) {
			for (dev.luca.deflink.team.TeamStore.Death d : ts.deaths) {
				if (!d.dim.isEmpty() && !d.dim.equals(myDim)) continue;
				marker(ctx, cx, cy, dev.luca.deflink.hud.Project.bearing(me, d.pos), 0xFFDDDDDD, true);
			}
		}
	}

	/** A teammate on the rim: their face (bigger when they're close), green edge while they talk. */
	private void headMarker(DrawContext ctx, int cx, int cy, float bearing, dev.luca.deflink.team.MateState ms, net.minecraft.util.math.Vec3d me) {
		double a = Math.toRadians(bearing), dist = ms.pos.distanceTo(me);
		float size = dist < 50 ? 8 : dist < 250 ? 7 : 6, r = R + 4;
		float x = (float) (cx + Math.sin(a) * r), y = (float) (cy - Math.cos(a) * r);
		Matrix3x2fStack m = ctx.getMatrices();
		m.pushMatrix();
		m.translate(x - size / 2, y - size / 2);
		int edge = dev.luca.deflink.team.Voice.speaking.containsKey(ms.uuid) ? 0x55E07A : ms.dead ? 0xB03030 : 0x101014;
		int s = Math.round(size);
		ctx.fill(-1, -1, s + 1, s + 1, a(edge));
		dev.luca.deflink.hud.Heads.draw(ctx, ms.uuid, 0, 0, size, (int) (255 * alpha) << 24 | (ms.dead ? 0x909090 : 0xFFFFFF));
		m.popMatrix();
	}

	private void marker(DrawContext ctx, int cx, int cy, float bearing, int color, boolean cross) {
		double a = Math.toRadians(bearing);
		// a little diamond that glides along the rim
		Matrix3x2fStack m = ctx.getMatrices();
		m.pushMatrix();
		m.translate((float) (cx + Math.sin(a) * (R + 3)), (float) (cy - Math.cos(a) * (R + 3)));
		m.rotate((float) Math.PI / 4);
		ctx.fill(-3, -3, 3, 3, a(0x101014));
		ctx.fill(-2, -2, 2, 2, (color & 0xFFFFFF) | ((int) (255 * alpha) << 24));
		if (cross) { ctx.fill(-2, 0, 2, 1, a(0x101014)); ctx.fill(0, -2, 1, 2, a(0x101014)); }
		m.popMatrix();
	}

	private void drawDial(DrawContext ctx, TextRenderer tr, int cx, int cy, float needle) {
		// the case never changes: drawn once into a texture (it was ~150 little rectangles every frame)
		ctx.drawTexture(net.minecraft.client.gl.RenderPipelines.GUI_TEXTURED, caseTexture(), cx - T / 2, cy - T / 2, 0f, 0f, T, T, T, T, (int) (255 * alpha) << 24 | 0xFFFFFF);

		Matrix3x2fStack m = ctx.getMatrices();
		// fixed letters
		String[] letters = {"N", "E", "S", "W"};
		for (int i = 0; i < 4; i++) {
			double ang = Math.toRadians(i * 90);
			float lx = cx + (float) Math.sin(ang) * (R - 7.5f);
			float ly = cy - (float) Math.cos(ang) * (R - 7.5f);
			m.pushMatrix();
			m.translate(lx - (tr.getWidth(letters[i]) - 1) / 2f, ly - 3.5f);
			ctx.drawText(tr, letters[i], 0, 0, a(i == 0 ? LETTER_N : LETTER), false);
			m.popMatrix();
		}
		// needle: red half = where you look, blue half = behind you
		m.pushMatrix();
		m.translate(cx, cy);
		m.rotate((float) Math.toRadians(needle));
		ctx.fill(-2, -4, 0, 0, a(NEEDLE_RED));
		ctx.fill(0, -4, 2, 0, a(NEEDLE_RED_D));
		ctx.fill(-1, -10, 0, -4, a(NEEDLE_RED));
		ctx.fill(0, -10, 1, -4, a(NEEDLE_RED_D));
		ctx.fill(-2, 0, 0, 3, a(NEEDLE_BLUE));
		ctx.fill(0, 0, 2, 3, a(NEEDLE_BLUE_D));
		ctx.fill(-1, 3, 0, 8, a(NEEDLE_BLUE));
		ctx.fill(0, 3, 1, 8, a(NEEDLE_BLUE_D));
		m.popMatrix();
		// centre pin
		ctx.fill(cx - 2, cy - 1, cx + 2, cy + 1, a(0x5A3E10));
		ctx.fill(cx - 1, cy - 2, cx + 1, cy + 2, a(0x5A3E10));
		ctx.fill(cx - 1, cy - 1, cx + 1, cy + 1, a(BRASS_LIGHT));
	}

	private static final int T = 48;
	private static net.minecraft.util.Identifier caseTex;

	private static net.minecraft.util.Identifier caseTexture() {
		if (caseTex != null) return caseTex;
		var img = new net.minecraft.client.texture.NativeImage(T, T, true);
		int c = T / 2;
		put(img, c + 1, c + 1, R, 0x60000000);
		box(img, c - 2, c - R - 3, c + 2, c - R, 0xFF000000 | CROWN_DARK);
		box(img, c - 1, c - R - 4, c + 1, c - R - 3, 0xFF000000 | CROWN_TOP);
		put(img, c, c, R, 0xFF000000 | RIM_DARK);
		put(img, c, c, R - 1, 0xFF000000 | BRASS);
		put(img, c, c, R - 2, 0xFF000000 | BRASS_LIGHT);
		put(img, c, c, R - 3, 0xFF000000 | BRASS_DARK);
		put(img, c, c, R - 4, 0xFF000000 | FACE);
		// a soft shine on the glass, upper left
		for (int y = -R + 5; y < 0; y++) for (int x = -R + 5; x < R; x++) {
			double d = Math.hypot(x + 5, y + 6);
			if (d < 7 && x * x + y * y < (R - 5) * (R - 5)) img.setColorArgb(c + x, c + y, dev.luca.deflink.ui.Theme.mix(0xFF000000 | FACE, 0xFFFFFFFF, (float) (0.7 * (1 - d / 7))));
		}
		for (int i = 0; i < 16; i++) {
			if (i % 4 == 0) continue;
			double ang = Math.toRadians(i * 22.5);
			img.setColorArgb((int) Math.round(c + Math.sin(ang) * (R - 5.5) - 0.5), (int) Math.round(c - Math.cos(ang) * (R - 5.5) - 0.5), 0xFF000000 | (i % 2 == 0 ? TICK_DARK : TICK_LIGHT));
		}
		caseTex = net.minecraft.util.Identifier.of(dev.luca.deflink.DeflinkClient.MOD_ID, "compass/case");
		MinecraftClient.getInstance().getTextureManager().registerTexture(caseTex, new net.minecraft.client.texture.NativeImageBackedTexture(() -> "deflink compass", img));
		return caseTex;
	}

	private static void box(net.minecraft.client.texture.NativeImage img, int x0, int y0, int x1, int y1, int c) { for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) img.setColorArgb(x, y, c); }

	private static void put(net.minecraft.client.texture.NativeImage img, int cx, int cy, int r, int c) {
		for (int y = -r; y < r; y++) { double dy = y + 0.5; int half = (int) Math.round(Math.sqrt(r * r - dy * dy)); box(img, cx - half, cy + y, cx + half, cy + y + 1, c); }
	}

	private int a(int rgb) {
		return ((int) (255 * alpha) << 24) | (rgb & 0xFFFFFF);
	}

	/** Filled circle centred on the pixel corner (cx, cy). */
	public static void disc(DrawContext ctx, int cx, int cy, int r, int argb) {
		for (int y = -r; y < r; y++) {
			double dy = y + 0.5;
			int half = (int) Math.round(Math.sqrt(r * r - dy * dy));
			if (half > 0) ctx.fill(cx - half, cy + y, cx + half, cy + y + 1, argb);
		}
	}

	private static String axisHint(float heading) {
		double rad = Math.toRadians(heading);
		double dx = Math.sin(rad), dz = -Math.cos(rad);
		StringBuilder sb = new StringBuilder();
		if (Math.abs(dx) > 0.38) sb.append(dx > 0 ? "+X" : "-X");
		if (Math.abs(dz) > 0.38) {
			if (!sb.isEmpty()) sb.append(' ');
			sb.append(dz > 0 ? "+Z" : "-Z");
		}
		return sb.toString();
	}

	private float animate(float target, Config.Swing swing) {
		long now = Util.getMeasuringTimeMs();
		if (swing == Config.Swing.OFF || Float.isNaN(shown) || now - lastFrame > 500) {
			shown = target;
			velocity = 0f;
			lastFrame = now;
			return target;
		}
		float dt = Math.min((now - lastFrame) / 1000f, 0.05f);
		lastFrame = now;
		float stiffness, damping;
		switch (swing) {
			case LOW -> { stiffness = 220f; damping = 28f; }
			case HIGH -> { stiffness = 110f; damping = 11f; }
			default -> { stiffness = 140f; damping = 19f; }
		}
		float diff = wrap180(target - shown);
		velocity += (diff * stiffness - velocity * damping) * dt;
		shown = wrap360(shown + velocity * dt);
		return shown;
	}

	private static float wrap360(float v) {
		v %= 360f;
		return v < 0 ? v + 360f : v;
	}

	private static float wrap180(float v) {
		v = wrap360(v);
		return v > 180f ? v - 360f : v;
	}
}
