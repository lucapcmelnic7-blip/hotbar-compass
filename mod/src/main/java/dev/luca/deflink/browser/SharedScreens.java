package dev.luca.deflink.browser;

import com.google.gson.JsonObject;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.hud.TeamHud;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.net.Wire;
import dev.luca.deflink.stream.Lines;
import dev.luca.deflink.stream.VideoIn;
import dev.luca.deflink.stream.VideoOut;
import dev.luca.deflink.team.StateSender;
import dev.luca.deflink.team.TeamStore;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Browser screens teammates pinned in the world and chose to share. You see exactly their picture: the same page at
 * the same scroll position and video moment, streamed live from their browser. Works without the browser add-on.
 * The picture only travels while someone is near the screen.
 */
public final class SharedScreens {
	private SharedScreens() {}

	private static final double NEAR = 72;

	private static final class Shared {
		String from, name, url, dim, srv;
		Vec3d pos;
		float yaw, size;
		long time, seenAt, aliveAt;
		VideoIn in;

		void hangUp() {
			if (in == null) return;
			tell(from, "stop", null, false);
			in.close();
			in = null;
		}
	}

	private static final Map<String, Shared> SHARED = new ConcurrentHashMap<>();
	private static final VideoOut OUT = new VideoOut(Lines.BROWSER, "browser share");
	private static long lastSend;
	private static String lastKey = "";
	private static boolean dirty, wasSharing;

	static {
		Lines.onFrame(Lines.BROWSER, (from, d) -> {
			Shared s = SHARED.get(from);
			VideoIn i = s == null ? null : s.in;
			if (i != null) i.frame(d);
		});
	}

	public static void changed() { dirty = true; }

	/** How many teammates are looking at my screen right now. */
	public static int viewers() { return OUT.who().size(); }

	public static void clear() {
		OUT.clear();
		for (Shared s : SHARED.values()) if (s.in != null) { s.in.close(); s.in = null; }
		SHARED.clear();
		wasSharing = false;
	}

	private static boolean sharing() {
		Config c = Config.get();
		return c.b3share && c.browser3d == 2 && Web.installed();
	}

	private static void tell(String to, String op, VideoIn in, boolean key) {
		JsonObject m = Wire.msg("bshare");
		m.addProperty("to", to);
		m.addProperty("op", op);
		if (op.equals("alive")) {
			m.addProperty("fps", 60);
			m.addProperty("res", 720);
			m.addProperty("q", 0.85);
			if (in != null) m.addProperty("n", in.lastNo);
			if (key) m.addProperty("key", true);
		}
		TeamClient.get().send(m);
	}

	public static void receive(JsonObject m) {
		String from = Wire.str(m, "from", "");
		switch (Wire.str(m, "op", "")) {
			case "alive" -> {
				if (!sharing() || !TeamStore.get().members.containsKey(from)) { tell(from, "off", null, false); return; }
				if (!OUT.has(from)) OUT.add(from);
				OUT.alive(from, m);
			}
			case "stop" -> OUT.remove(from);
			case "off" -> { Shared s = SHARED.remove(from); if (s != null) s.hangUp(); }
			default -> {}
		}
	}

	// ------------------------------------------------------------------ owner side

	/** After everything is drawn: my browser's picture goes out. */
	public static void frameEnd() {
		if (!OUT.active()) return;
		if (!sharing()) { OUT.clear(); return; }
		Web.frame();
		OUT.frame(Web.view(), Web.W, Web.H, false, 0);
	}

	public static void tick(MinecraftClient mc) {
		Config c = Config.get();
		long now = System.currentTimeMillis();
		for (Shared s : SHARED.values()) {
			if (now - s.time > 30_000) { s.hangUp(); SHARED.remove(s.from); continue; } // owner stopped telling us
			if (s.in != null && now - s.seenAt > 4000) s.hangUp(); // walked away
			else if (s.in != null && now - s.aliveAt > 1000) { s.aliveAt = now; tell(s.from, "alive", s.in, false); }
		}
		if (mc.world == null) return;
		if (!sharing()) {
			if (wasSharing) { JsonObject off = new JsonObject(); off.addProperty("off", true); TeamStore.get().sendEvent("wscreen", off); }
			wasSharing = false;
			return;
		}
		String url = Web.url();
		String key = url + "|" + c.b3x + "|" + c.b3y + "|" + c.b3z + "|" + c.b3yaw + "|" + c.b3size;
		if (!dirty && key.equals(lastKey) && now - lastSend < 10_000) return;
		if (now - lastSend < 500) return;
		dirty = false;
		lastKey = key;
		lastSend = now;
		wasSharing = true;
		JsonObject d = new JsonObject();
		// only the plain address: what comes after a ? can hold searches or logins
		String shown = url.replaceFirst("[?#].*$", "");
		d.addProperty("url", shown.length() > 200 ? shown.substring(0, 200) : shown);
		d.addProperty("x", c.b3x); d.addProperty("y", c.b3y); d.addProperty("z", c.b3z);
		d.addProperty("yaw", c.b3yaw);
		d.addProperty("size", c.b3size);
		d.addProperty("dim", c.b3dim);
		d.addProperty("srv", StateSender.currentServer(mc));
		TeamStore.get().sendEvent("wscreen", d);
	}

	// ------------------------------------------------------------------ viewer side

	public static void received(String from, String name, JsonObject m) {
		Shared s = SHARED.get(from);
		if (m.has("off")) { if (s != null) { s.hangUp(); SHARED.remove(from); } return; }
		if (s == null) SHARED.put(from, s = new Shared());
		s.from = from;
		s.name = name;
		s.url = Wire.str(m, "url", "");
		s.dim = Wire.str(m, "dim", "");
		s.srv = Wire.str(m, "srv", "");
		s.pos = new Vec3d(Wire.dbl(m, "x", 0), Wire.dbl(m, "y", 0), Wire.dbl(m, "z", 0));
		s.yaw = (float) Wire.dbl(m, "yaw", 0);
		s.size = (float) Math.max(1, Math.min(12, Wire.dbl(m, "size", 3.2)));
		s.time = System.currentTimeMillis();
	}

	public static void render(WorldRenderContext ctx) {
		Config c = Config.get();
		MinecraftClient mc = MinecraftClient.getInstance();
		if (SHARED.isEmpty() || !c.showTeamScreens || c.panicHidden || mc.player == null || mc.world == null) return;
		MatrixStack m = ctx.matrices();
		VertexConsumerProvider vcp = ctx.consumers();
		if (m == null || vcp == null) return;
		Vec3d cam = mc.gameRenderer.getCamera().getCameraPos();
		String myDim = mc.world.getRegistryKey().getValue().toString(), mySrv = StateSender.currentServer(mc);
		long now = System.currentTimeMillis();
		int live = 0;
		for (Shared s : SHARED.values()) if (s.in != null) live++;
		for (Shared s : SHARED.values()) {
			if (!TeamHud.sameWorldAs(s.name, s.dim, s.srv, myDim, mySrv)) continue;
			double d = s.pos.squaredDistanceTo(cam);
			if (d > 96 * 96) continue;
			if (d < NEAR * NEAR) {
				s.seenAt = now;
				if (s.in == null && live < 3) {
					live++;
					String from = s.from;
					s.in = new VideoIn(from, () -> { Shared x = SHARED.get(from); if (x != null && x.in != null) tell(from, "alive", x.in, true); });
					s.aliveAt = now;
					tell(from, "alive", s.in, true);
				}
			}
			if (s.in != null) s.in.upload();
			draw(m, vcp, cam, s, mc.textRenderer);
		}
	}

	private static void draw(MatrixStack m, VertexConsumerProvider vcp, Vec3d cam, Shared s, TextRenderer tr) {
		boolean live = s.in != null && s.in.hasFrame();
		float w = s.size, h = w * Web.H / Web.W;
		m.push();
		m.translate(s.pos.x - cam.x, s.pos.y - cam.y, s.pos.z - cam.z);
		m.multiply(new Quaternionf().rotationY((float) Math.toRadians(-s.yaw + 180)));
		int light = LightmapTextureManager.MAX_LIGHT_COORDINATE;
		float x0 = -w / 2, x1 = w / 2, y0 = -h / 2, y1 = h / 2;
		Identifier tex = live ? s.in.id : Identifier.ofVanilla("textures/block/black_concrete.png");
		VertexConsumer vc = vcp.getBuffer(RenderLayers.text(tex));
		MatrixStack.Entry e = m.peek();
		int col = live ? 0xFFFFFFFF : 0xFF202228;
		vc.vertex(e, x0, y1, 0).color(col).texture(0, 0).light(light);
		vc.vertex(e, x0, y0, 0).color(col).texture(0, 1).light(light);
		vc.vertex(e, x1, y0, 0).color(col).texture(1, 1).light(light);
		vc.vertex(e, x1, y1, 0).color(col).texture(1, 0).light(light);
		int back = 0xFF303030;
		vc.vertex(e, x1, y1, 0).color(back).texture(1, 0).light(light);
		vc.vertex(e, x1, y0, 0).color(back).texture(1, 1).light(light);
		vc.vertex(e, x0, y0, 0).color(back).texture(0, 1).light(light);
		vc.vertex(e, x0, y1, 0).color(back).texture(0, 0).light(light);
		// who it belongs to (and, until the picture is there, which page)
		float k = w / 240f;
		m.push();
		m.translate(x0, y1 + 0.12f, 0.01f);
		m.scale(k, -k, k);
		tr.draw(s.name + "'s screen", 0, 0, 0xFFFFFFFF, false, m.peek().getPositionMatrix(), vcp, TextRenderer.TextLayerType.NORMAL, 0x90000000, light);
		if (!live) {
			String u = s.url.replaceFirst("^https?://(www\\.)?", "");
			tr.draw(tr.trimToWidth(u, 220), 4, 16, 0xFFB8BAC0, false, m.peek().getPositionMatrix(), vcp, TextRenderer.TextLayerType.NORMAL, 0, light);
			tr.draw("The picture is on its way...", 4, 28, 0xFF8A8C92, false, m.peek().getPositionMatrix(), vcp, TextRenderer.TextLayerType.NORMAL, 0, light);
		}
		m.pop();
		m.pop();
	}
}
