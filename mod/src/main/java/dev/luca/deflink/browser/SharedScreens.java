package dev.luca.deflink.browser;

import com.google.gson.JsonObject;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.hud.TeamHud;
import dev.luca.deflink.net.Wire;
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
 * Pinned browser screens that teammates chose to share: you see the same page, in the same spot.
 * The owner ticks "Team sees my pinned screen"; everyone else can turn "Show teammates' screens" off.
 * Each viewer's own browser loads the page (only when they aren't using their browser themselves);
 * without the browser add-on you see a board with the page's address.
 */
public final class SharedScreens {
	private SharedScreens() {}

	private static final class Shared {
		String name, url, dim, srv;
		Vec3d pos;
		float yaw, size;
		long time;
	}

	private static final Map<String, Shared> SHARED = new ConcurrentHashMap<>();
	private static long lastSend;
	private static String lastKey = "";
	private static boolean dirty, wasSharing;
	/** The page my browser is showing for a teammate's screen (so I don't reload it every frame). */
	private static String showing;

	public static void changed() { dirty = true; }

	// ------------------------------------------------------------------ owner side

	public static void tick(MinecraftClient mc) {
		Config c = Config.get();
		SHARED.values().removeIf(s -> System.currentTimeMillis() - s.time > 30_000); // owner stopped telling us
		if (mc.world == null) return;
		boolean sharing = c.b3share && c.browser3d == 2 && Web.installed();
		long now = System.currentTimeMillis();
		if (!sharing) {
			if (wasSharing) { JsonObject off = new JsonObject(); off.addProperty("off", true); TeamStore.get().sendEvent("wscreen", off); }
			wasSharing = false;
			return;
		}
		String url = Web.url();
		String key = url + "|" + c.b3x + "|" + c.b3y + "|" + c.b3z + "|" + c.b3yaw + "|" + c.b3size;
		if (!dirty && key.equals(lastKey) && now - lastSend < 10_000) return;
		if (now - lastSend < 1000) return;
		dirty = false;
		lastKey = key;
		lastSend = now;
		wasSharing = true;
		JsonObject d = new JsonObject();
		d.addProperty("url", url.length() > 600 ? url.substring(0, 600) : url);
		d.addProperty("x", c.b3x); d.addProperty("y", c.b3y); d.addProperty("z", c.b3z);
		d.addProperty("yaw", c.b3yaw);
		d.addProperty("size", c.b3size);
		d.addProperty("dim", c.b3dim);
		d.addProperty("srv", StateSender.currentServer(mc));
		TeamStore.get().sendEvent("wscreen", d);
	}

	// ------------------------------------------------------------------ viewer side

	public static void received(String from, String name, JsonObject m) {
		if (m.has("off")) { SHARED.remove(from); return; }
		String url = Wire.str(m, "url", "");
		if (!url.startsWith("http://") && !url.startsWith("https://")) return; // only real web pages
		Shared s = new Shared();
		s.name = name;
		s.url = url;
		s.dim = Wire.str(m, "dim", "");
		s.srv = Wire.str(m, "srv", "");
		s.pos = new Vec3d(Wire.dbl(m, "x", 0), Wire.dbl(m, "y", 0), Wire.dbl(m, "z", 0));
		s.yaw = (float) Wire.dbl(m, "yaw", 0);
		s.size = (float) Math.max(1, Math.min(12, Wire.dbl(m, "size", 3.2)));
		s.time = System.currentTimeMillis();
		SHARED.put(from, s);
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
		// the closest one in my world gets my browser (I only have one)
		Shared best = null;
		double bestD = 96 * 96;
		for (Map.Entry<String, Shared> e : SHARED.entrySet()) {
			Shared s = e.getValue();
			if (!TeamHud.sameWorldAs(s.name, s.dim, s.srv, myDim, mySrv)) continue;
			double d = s.pos.squaredDistanceTo(cam);
			if (d < bestD) { bestD = d; best = s; }
		}
		boolean myBrowserFree = Web.installed() && !BrowserHud.inUse();
		if (best != null && myBrowserFree) {
			if (!best.url.equals(showing)) {
				showing = best.url;
				String keep = Config.get().browserUrl;
				Web.open(best.url);
				Config.get().browserUrl = keep; // a teammate's page never replaces my own
			}
			Web.frame();
		}
		for (Shared s : SHARED.values()) {
			if (!TeamHud.sameWorldAs(s.name, s.dim, s.srv, myDim, mySrv)) continue;
			if (s.pos.squaredDistanceTo(cam) > 96 * 96) continue;
			boolean live = s == best && myBrowserFree && Web.hasFrame();
			draw(m, vcp, cam, s, live, mc.textRenderer);
		}
	}

	private static void draw(MatrixStack m, VertexConsumerProvider vcp, Vec3d cam, Shared s, boolean live, TextRenderer tr) {
		float w = s.size, h = w * Web.H / Web.W;
		m.push();
		m.translate(s.pos.x - cam.x, s.pos.y - cam.y, s.pos.z - cam.z);
		m.multiply(new Quaternionf().rotationY((float) Math.toRadians(-s.yaw + 180)));
		int light = LightmapTextureManager.MAX_LIGHT_COORDINATE;
		float x0 = -w / 2, x1 = w / 2, y0 = -h / 2, y1 = h / 2;
		Identifier tex = live ? Web.TEX : Identifier.ofVanilla("textures/block/black_concrete.png");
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
		// who it belongs to (and, without a live picture, which page)
		float k = w / 240f;
		m.push();
		m.translate(x0, y1 + 0.12f, -0.01f);
		m.scale(k, -k, k);
		String label = s.name + "'s screen";
		tr.draw(label, 0, 0, 0xFFFFFFFF, false, m.peek().getPositionMatrix(), vcp, TextRenderer.TextLayerType.NORMAL, 0x90000000, light);
		if (!live) {
			String u = s.url.replaceFirst("^https?://(www\\.)?", "");
			tr.draw(tr.trimToWidth(u, 220), 4, 16, 0xFFB8BAC0, false, m.peek().getPositionMatrix(), vcp, TextRenderer.TextLayerType.NORMAL, 0, light);
			tr.draw(Web.installed() ? "Close your own browser to watch it here" : "Install the browser add-on to watch it",
					4, 28, 0xFF8A8C92, false, m.peek().getPositionMatrix(), vcp, TextRenderer.TextLayerType.NORMAL, 0, light);
		}
		m.pop();
		m.pop();
	}
}
