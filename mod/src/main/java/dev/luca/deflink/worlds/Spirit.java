package dev.luca.deflink.worlds;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.net.StandIn;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.net.Wire;
import dev.luca.deflink.team.Events;
import dev.luca.deflink.team.TeamStore;
import dev.luca.deflink.team.Voice;
import dev.luca.deflink.team.Warnings;
import dev.luca.deflink.ui.Theme;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Come along as a spirit: a small ghost on a teammate's shoulder, on whatever server they are. Their game sends the
 * place around them (a {@link Slice}, a new one when they've walked on) and who is there; mine shows it as a real place I
 * can look around in. They always get asked first and can send the spirit away.
 *
 * Messages ("win", op): sreq / syes / sno / sbye    asking, answering, ending
 *                       sbox   {n, data}            the place
 *                       sdif   {n, ...cells}        what changed in it
 *                       spos   {e.., x, y, z}       everyone in it, and where the friend is
 *                       sme    {of, yaw, pitch, boo} from the spirit, to everybody: how the ghost looks
 *                       spt    {x, y, z}            the spirit points at something
 */
public final class Spirit {
	private Spirit() {}

	/** For the tests: messages come back to me as if a friend had sent them. */
	private static java.util.function.Consumer<JsonObject> echo;

	private static void out(JsonObject m) { out(m, false); }
	private static void out(JsonObject m, boolean bulk) {
		if (echo != null) { MinecraftClient.getInstance().execute(() -> { if (echo != null) echo.accept(m); }); return; }
		if (bulk) TeamClient.get().sendBulk(m); else TeamClient.get().send(m);
	}

	public static void loop(String who) {
		if (who == null) { echo = null; reset(); return; }
		on = who;
		heard = System.currentTimeMillis();
		GUESTS.put(who, heard + 600_000);
		echo = m -> receive(m, who, Wire.str(m, "op", ""));
	}
	public static int people() { return view == null ? 0 : view.ghosts.size(); }

	private static final int W = 49, H = 40, STEP = 10;

	private static JsonObject msg(String op, String to) {
		JsonObject m = Wire.msg("win");
		m.addProperty("op", op);
		if (to != null) m.addProperty("to", to);
		return m;
	}

	// ------------------------------------------------------------------ my friends' spirits: I carry them

	private static final Map<String, Long> GUESTS = new HashMap<>();
	private static final Set<String> ASKED = new HashSet<>();
	private static final Map<String, Long> LAST_ASK = new HashMap<>();
	private static Windows.Scan scan;
	private static int no;
	private static long boxAt, posAt, gearAt, skyAt;
	private static final Set<Integer> fresh = new HashSet<>();
	/** The box is with them. */
	private static boolean sent;

	public static Set<String> guests() { return GUESTS.keySet(); }

	public static void sendAway(String u) {
		if (GUESTS.remove(u) != null) out(msg("sbye", u));
	}

	private static void carry(MinecraftClient mc, long now) {
		GUESTS.entrySet().removeIf(e -> { if (now - e.getValue() < 10_000) return false; TeamStore.get().notice(TeamStore.get().nameOf(e.getKey()) + " floated away"); return true; });
		if (GUESTS.isEmpty()) { scan = null; return; }
		if (mc.world == null || mc.player == null) return;
		Vec3d p = mc.player.getEntityPos();
		int x = (int) Math.floor(p.x) - W / 2, y = (int) Math.floor(p.y) - H / 2 + 4, z = (int) Math.floor(p.z) - W / 2;
		boolean far = scan == null || Math.abs(scan.s.x - x) > STEP || Math.abs(scan.s.z - z) > STEP || Math.abs(scan.s.y - y) > STEP;
		if (far && now - boxAt > 1800) {
			boxAt = now;
			scan = new Windows.Scan(new Slice(x, y, z, W, H, W));
			sent = false;
			fresh.clear();
			Windows.sky(mc, scan.s);
			Windows.colours(mc, scan.s, mc.player.getBlockPos());
		}
		if (scan == null) return;
		scan.go(mc, scan.passes == 0 ? 20_000 : 5000, (i, id) -> { scan.s.cells[i] = (short) id; if (sent) fresh.add(i); });
		if (!sent) {
			if (scan.passes == 0) return;
			sent = true;
			no++;
			int n = no;
			Slice c = scan.s.copy();
			List<String> to = List.copyOf(GUESTS.keySet());
			StandIn.background(() -> {
				String d = Base64.getEncoder().encodeToString(c.pack());
				for (String u : to) { JsonObject m = msg("sbox", u); m.addProperty("n", n); m.addProperty("data", d); out(m, true); }
			});
			return;
		}
		if (now - posAt < 150) return;
		posAt = now;
		if (now - skyAt > 1000) { skyAt = now; Windows.sky(mc, scan.s); }
		boolean gear = now - gearAt > 1500;
		if (gear) gearAt = now;
		JsonObject e = Ghosts.write(mc, scan.s, gear);
		e.addProperty("t", "win"); e.addProperty("op", "spos"); e.addProperty("n", no);
		e.addProperty("x", r(p.x)); e.addProperty("y", r(p.y)); e.addProperty("z", r(p.z));
		e.addProperty("yaw", Math.round(mc.player.getYaw()) % 360); e.addProperty("hp", Math.round(mc.player.getHealth()));
		e.addProperty("sky", scan.s.sky); e.addProperty("fog", scan.s.fog); e.addProperty("day", Math.round(scan.s.day * 100) / 100f);
		JsonObject d = null;
		if (!fresh.isEmpty()) { d = msg("sdif", null); d.addProperty("n", no); Windows.cells(d, scan.s, fresh); fresh.clear(); }
		for (String u : GUESTS.keySet()) {
			if (d != null) { JsonObject c = d.deepCopy(); c.addProperty("to", u); out(c); }
			JsonObject c = e.deepCopy();
			c.addProperty("to", u);
			out(c);
		}
	}

	private static double r(double v) { return Math.round(v * 100) / 100.0; }

	// ------------------------------------------------------------------ me as a spirit

	/** Whose shoulder I'm on, or null. */
	private static String on;
	private static String state = "";
	private static SliceView view, next;
	private static int viewNo, nextNo;
	private static long heard, told, nextAt;
	private static Vec3d at, atWas;
	/** Where I look. */
	public static float yaw, pitch;
	private static int hp = 20;
	private static long boo;
	private static Windows.Canvas canvas;

	public static String on() { return on; }
	public static String state() { return state; }
	public static boolean there() { return on != null && view != null && at != null; }
	public static int health() { return hp; }

	public static void ask(String u) {
		TeamStore ts = TeamStore.get();
		if (!ts.hostKnows30()) return;
		TeamStore.Member m = ts.members.get(u);
		if (m == null || !m.online) { ts.notice("They aren't online"); return; }
		leave();
		on = u;
		state = "Asking " + ts.nameOf(u) + "...";
		heard = System.currentTimeMillis();
		out(msg("sreq", u));
	}

	public static void leave() {
		if (on != null) out(msg("sbye", on));
		end("");
	}

	private static void end(String why) {
		on = null;
		state = why;
		at = atWas = null;
		if (view != null) view.close();
		if (next != null) next.close();
		view = next = null;
	}

	static void reset() { GUESTS.clear(); ASKED.clear(); LOOKS.clear(); end(""); }

	public static void boo() { if (System.currentTimeMillis() - boo > 1500) { boo = System.currentTimeMillis(); told = 0; Warnings.playId("minecraft:entity.vex.ambient"); } }

	/** Point at what's in the middle of my view. */
	public static void point() {
		if (!there()) return;
		Vec3d e = eye(1), d = Vec3d.fromPolar(pitch, yaw);
		for (double k = 0.5; k < 48; k += 0.1) {
			Vec3d p = e.add(d.multiply(k));
			int i = view.s.index((int) Math.floor(p.x), (int) Math.floor(p.y), (int) Math.floor(p.z));
			if (i < 0) break;
			if (view.s.cells[i] == 0 || view.s.states.get(view.s.cells[i]).getCollisionShape(net.minecraft.world.EmptyBlockView.INSTANCE, net.minecraft.util.math.BlockPos.ORIGIN).isEmpty()) continue;
			JsonObject m = msg("spt", on);
			m.addProperty("x", r(p.x)); m.addProperty("y", r(p.y)); m.addProperty("z", r(p.z));
			out(m);
			Warnings.playId("minecraft:block.note_block.pling");
			return;
		}
		TeamStore.get().notice("Too far away");
	}

	/** My eyes: beside and a bit behind their head, so I see them too; closer if there's a wall. */
	private static Vec3d eye(float tick) {
		Vec3d p = atWas == null ? at : atWas.lerp(at, tick);
		double a = Math.toRadians(yaw), sx = -Math.cos(a), sz = -Math.sin(a), bx = Math.sin(a), bz = -Math.cos(a);
		Vec3d head = p.add(0, 1.85, 0);
		for (double k = 1; k > 0.05; k -= 0.1) {
			Vec3d e = head.add((sx * 0.75 + bx * 1.3) * k, 0.25 * k, (sz * 0.75 + bz * 1.3) * k);
			int i = view.s.index((int) Math.floor(e.x), (int) Math.floor(e.y), (int) Math.floor(e.z));
			if (i < 0 || view.s.cells[i] == 0 || !view.s.states.get(view.s.cells[i]).isOpaqueFullCube()) return e;
		}
		return head;
	}

	/** Their world as I see it, w x h real pixels, or null. */
	public static Identifier picture(int w, int h, float tick) {
		if (!there()) return null;
		if (canvas == null) canvas = new Windows.Canvas("window/spirit");
		canvas.size(Math.max(64, w), Math.max(64, h));
		canvas.clear(view.s.fog);
		Vec3d e = eye(tick);
		Matrix4f proj = new Matrix4f().perspective((float) Math.toRadians(70), w / (float) Math.max(1, h), 0.05f, 100);
		Matrix4f v = new Matrix4f().rotateX((float) Math.toRadians(pitch)).rotateY((float) Math.toRadians(yaw + 180));
		view.draw(canvas.getGlTextureView(), canvas.depthView, proj, v, e.x, e.y, e.z, yaw, pitch, 26, tick);
		return canvas.id;
	}

	private static void float_(MinecraftClient mc, long now) {
		if (on == null) return;
		if (now - heard > (view == null ? 45_000 : 9000)) { TeamStore.get().notice(view == null ? "No answer" : "The connection to " + TeamStore.get().nameOf(on) + " is gone"); leave(); return; }
		if (next != null) { next.prepare(); if (next.ready() || view == null || now - nextAt > 1500) { if (view != null) { view.ghosts.moveTo(next.ghosts); view.close(); } view = next; viewNo = nextNo; next = null; } }
		if (view != null) view.ghosts.tick();
		if (at != null && target != null) { atWas = at; at = at.squaredDistanceTo(target) > 200 ? target : at.lerp(target, 0.34); }
		if (view != null && now - told > 180) {
			told = now;
			JsonObject m = msg("sme", null);
			m.addProperty("of", on);
			m.addProperty("yaw", Math.round(yaw) % 360); m.addProperty("pitch", Math.round(pitch));
			if (now - boo < 900) m.addProperty("boo", true);
			out(m);
		}
	}
	private static Vec3d target;

	public static void tick(MinecraftClient mc) {
		long now = System.currentTimeMillis();
		carry(mc, now);
		float_(mc, now);
		LOOKS.values().removeIf(l -> now - l.seen > 1500);
		for (Look l : LOOKS.values()) l.tick(mc);
	}

	static void receive(JsonObject m, String from, String op) {
		TeamStore ts = TeamStore.get();
		long now = System.currentTimeMillis();
		if (from.isEmpty() || from.equals(ts.myUuid())) return;
		switch (op) {
			case "sreq" -> {
				if (GUESTS.containsKey(from)) { out(msg("syes", from)); boxAt = 0; scan = null; return; }
				Long l = LAST_ASK.put(from, now);
				if (MinecraftClient.getInstance().world == null || GUESTS.size() >= 3 || l != null && now - l < 8000 || !ASKED.add(from)) { out(msg("sno", from)); return; }
				ts.ask(ts.nameOf(from) + " wants to come along", "A small ghost on your shoulder. They see the place around you.", "minecraft:soul_lantern", "Come along", "Not now", () -> {
					ASKED.remove(from);
					GUESTS.put(from, System.currentTimeMillis());
					scan = null;
					boxAt = 0;
					out(msg("syes", from));
					Warnings.playId("minecraft:entity.allay.ambient_with_item");
				}, () -> { ASKED.remove(from); out(msg("sno", from)); });
			}
			case "syes" -> { if (from.equals(on)) { state = "Floating over..."; heard = now; } }
			case "sno" -> { if (from.equals(on)) { String t = ts.nameOf(from) + " can't take you along right now"; end(t); ts.notice(t); } }
			case "sbye" -> {
				if (GUESTS.remove(from) != null) ts.notice(ts.nameOf(from) + " floated away");
				if (from.equals(on)) { String t = ts.nameOf(from) + " sent you home"; end(t); ts.notice(t); }
			}
			case "sbox" -> {
				if (!from.equals(on)) return;
				heard = now;
				int n = Wire.num(m, "n", 0);
				String d = Wire.str(m, "data", "");
				StandIn.background(() -> {
					Slice s;
					try { s = Slice.unpack(Base64.getDecoder().decode(d)); } catch (Exception e) { return; }
					if (s != null) MinecraftClient.getInstance().execute(() -> { if (!from.equals(on)) return; if (next != null) next.close(); next = new SliceView(s); nextNo = n; nextAt = System.currentTimeMillis(); });
				});
			}
			case "sdif" -> {
				if (!from.equals(on)) return;
				int n = Wire.num(m, "n", 0);
				if (next != null && nextNo == n) Windows.apply(m, next); else if (view != null && viewNo == n) Windows.apply(m, view);
			}
			case "spos" -> {
				if (!from.equals(on)) return;
				heard = now;
				target = new Vec3d(Wire.dbl(m, "x", 0), Wire.dbl(m, "y", 0), Wire.dbl(m, "z", 0));
				if (at == null) { at = atWas = target; yaw = Wire.num(m, "yaw", 0); pitch = 8; }
				hp = Wire.num(m, "hp", 20);
				int n = Wire.num(m, "n", 0);
				SliceView v = next != null && nextNo == n ? next : view != null && viewNo == n ? view : null;
				if (v == null) return;
				v.sky(Wire.num(m, "sky", v.s.sky) & 0xFFFFFF, Wire.num(m, "fog", v.s.fog) & 0xFFFFFF, (float) Wire.dbl(m, "day", v.s.day));
				// (the box they counted from is the new one: the places are the same, only the corner differs)
				(view != null ? view : v).ghosts.read(m, v.s);
			}
			case "spt" -> { if (GUESTS.containsKey(from)) Events.pingAt(new Vec3d(Wire.dbl(m, "x", 0), Wire.dbl(m, "y", 0), Wire.dbl(m, "z", 0)), ts.realName(from)); }
			case "sme" -> {
				String of = Wire.str(m, "of", "");
				if (of.equals(ts.myUuid())) { if (!GUESTS.containsKey(from)) return; GUESTS.put(from, now); }
				Look l = LOOKS.computeIfAbsent(from, k -> new Look());
				l.of = of;
				l.seen = now;
				l.wantYaw = Wire.num(m, "yaw", 0);
				l.wantPitch = Math.max(-90, Math.min(90, Wire.num(m, "pitch", 0)));
				if (Wire.bool(m, "boo") && now - l.boo > 1500) {
					l.boo = now;
					if (of.equals(ts.myUuid())) { Warnings.playId("minecraft:entity.vex.ambient"); ts.toast(ts.nameOf(from) + ": Boo!", null, "minecraft:soul_lantern", 0xFF9FE8FF, null); }
				}
			}
			default -> {}
		}
	}

	// ------------------------------------------------------------------ the little ghosts

	private static final class Look {
		String of = "";
		long seen, boo;
		float wantYaw, wantPitch, yaw, pitch, lastYaw, lastPitch;
		/** Floats after its friend, a little late. */
		Vec3d at, was;

		void tick(MinecraftClient mc) {
			lastYaw = yaw; lastPitch = pitch;
			yaw += ((wantYaw - yaw) % 360 + 540) % 360 * 0.35f - 63;
			pitch += (wantPitch - pitch) * 0.35f;
			AbstractClientPlayerEntity p = friend(mc);
			if (p == null) { at = null; return; }
			boolean me = p == mc.player && mc.options.getPerspective().isFirstPerson();
			double a = Math.toRadians(me ? p.getYaw() : p.getBodyYaw());
			double rx = -Math.cos(a), rz = -Math.sin(a), fx = -Math.sin(a), fz = Math.cos(a);
			// seen by myself it hovers where I can see it, for others it sits on the shoulder
			Vec3d w = me ? p.getEyePos().add(rx * 1.15 + fx * 1.7, 0.15, rz * 1.15 + fz * 1.7) : p.getEntityPos().add(rx * 0.55, p.getStandingEyeHeight() + 0.2, rz * 0.55);
			was = at == null ? w : at;
			at = at == null || at.squaredDistanceTo(w) > 64 ? w : at.lerp(w, me ? 0.3 : 0.5);
		}

		AbstractClientPlayerEntity friend(MinecraftClient mc) {
			if (mc.world == null) return null;
			for (AbstractClientPlayerEntity p : mc.world.getPlayers()) if (p.getUuidAsString().replace("-", "").equals(of)) return p;
			return null;
		}
	}

	private static final Map<String, Look> LOOKS = new HashMap<>();

	/** For the picture test. */
	public static void preview(String who, String of, float yaw) {
		Look l = LOOKS.computeIfAbsent(who, k -> new Look());
		l.of = of; l.seen = System.currentTimeMillis() + 60_000; l.wantYaw = yaw;
	}

	public static void renderWorld(WorldRenderContext ctx) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (LOOKS.isEmpty() || mc.world == null || ctx.matrices() == null || ctx.consumers() == null || Config.get().panicHidden) return;
		Vec3d cam = mc.gameRenderer.getCamera().getCameraPos();
		float tick = mc.getRenderTickCounter().getTickProgress(false);
		long now = System.currentTimeMillis();
		int k = 0;
		for (var en : LOOKS.entrySet()) {
			Look l = en.getValue();
			if (l.at == null) continue;
			Vec3d p = l.was.lerp(l.at, tick);
			float b = (now - l.boo) / 900f, big = b >= 0 && b < 1 ? 1 + 0.9f * (float) Math.sin(b * Math.PI) : 1;
			boolean talk = Voice.speaking.containsKey(en.getKey());
			MatrixStack m = ctx.matrices();
			m.push();
			m.translate(p.x - cam.x, p.y - cam.y + Math.sin(now / 480.0 + k * 2) * 0.035 + k * 0.42, p.z - cam.z);
			float y = l.lastYaw + (l.yaw - l.lastYaw) * tick;
			m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180 - y));
			float s = 0.3f * big;
			m.scale(s, s, s);
			ghost(ctx, m, Ghosts.skin(Ghosts.uuid(en.getKey())).body().texturePath(), l.lastPitch + (l.pitch - l.lastPitch) * tick, now + k * 700, talk);
			m.pop();
			k++;
		}
	}

	/** A see-through head with their own face, and a wisp of a tail. Front is -z. */
	private static void ghost(WorldRenderContext ctx, MatrixStack m, Identifier skin, float pitch, long now, boolean talk) {
		VertexConsumer v = ctx.consumers().getBuffer(RenderLayers.entityTranslucent(skin));
		m.push();
		m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-pitch));
		int c = talk ? 0xF0D8FFFF : 0xD0E2F4FF;
		box(v, m.peek(), 0.5f, 0, 0, c);
		box(v, m.peek(), 0.56f, 32, 0, c);
		m.pop();
		// the tail: three soft pieces, each smaller and later than the one above
		VertexConsumer t = ctx.consumers().getBuffer(RenderLayers.debugQuads());
		float py = -0.5f;
		int glow = talk ? 0xA8F6FF : 0xCFE6FF;
		for (int i = 0; i < 4; i++) {
			float r0 = 0.42f - i * 0.1f, r1 = 0.32f - i * 0.1f, h = 0.32f;
			float a = (float) Math.sin(now / 320.0 - i * 0.8) * 0.05f * (i + 1), b = (float) Math.sin(now / 320.0 - (i + 1) * 0.8) * 0.05f * (i + 2);
			int c0 = (120 - i * 28) << 24 | glow, c1 = (92 - i * 28 < 0 ? 0 : 92 - i * 28) << 24 | glow;
			var e = m.peek();
			float[][] q = {{-1, -1, 1, -1}, {1, -1, 1, 1}, {1, 1, -1, 1}, {-1, 1, -1, -1}};
			for (float[] s : q) {
				t.vertex(e, s[0] * r0 + a, py, s[1] * r0 + 0.04f * i).color(c0);
				t.vertex(e, s[2] * r0 + a, py, s[3] * r0 + 0.04f * i).color(c0);
				t.vertex(e, s[2] * Math.max(0, r1) + b, py - h, s[3] * Math.max(0, r1) + 0.04f * (i + 1)).color(c1);
				t.vertex(e, s[0] * Math.max(0, r1) + b, py - h, s[1] * Math.max(0, r1) + 0.04f * (i + 1)).color(c1);
			}
			py -= h;
		}
	}

	/** A head out of a skin: u, v = its corner in the texture. */
	private static void box(VertexConsumer v, MatrixStack.Entry e, float r, int u, int w, int c) {
		face(v, e, u + 8, w + 8, new float[]{r, r, -r, r, -r, -r, -r, -r, -r, -r, r, -r}, c, 0, 0, -1);
		face(v, e, u + 24, w + 8, new float[]{-r, r, r, -r, -r, r, r, -r, r, r, r, r}, c, 0, 0, 1);
		face(v, e, u, w + 8, new float[]{r, r, r, r, -r, r, r, -r, -r, r, r, -r}, c, 1, 0, 0);
		face(v, e, u + 16, w + 8, new float[]{-r, r, -r, -r, -r, -r, -r, -r, r, -r, r, r}, c, -1, 0, 0);
		face(v, e, u + 8, w, new float[]{r, r, r, r, r, -r, -r, r, -r, -r, r, r}, c, 0, 1, 0);
		face(v, e, u + 16, w, new float[]{r, -r, -r, r, -r, r, -r, -r, r, -r, -r, -r}, c, 0, -1, 0);
	}

	private static void face(VertexConsumer v, MatrixStack.Entry e, int u, int w, float[] p, int c, float nx, float ny, float nz) {
		float[] a = {u / 64f, u / 64f, (u + 8) / 64f, (u + 8) / 64f}, b = {w / 64f, (w + 8) / 64f, (w + 8) / 64f, w / 64f};
		for (int i = 0; i < 4; i++) v.vertex(e, p[i * 3], p[i * 3 + 1], p[i * 3 + 2]).color(c).texture(a[i], b[i]).overlay(OverlayTexture.DEFAULT_UV).light(0xF000F0).normal(e, nx, ny, nz);
	}
}
