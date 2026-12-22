package dev.luca.deflink.team;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.mixin.KeyboardInvoker;
import dev.luca.deflink.mixin.MouseInvoker;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.net.Wire;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.input.MouseInput;
import org.lwjgl.glfw.GLFW;

import java.util.HashSet;
import java.util.Set;

/**
 * Full remote control of a teammate's Minecraft: every key and mouse button you press is pressed on their
 * game (inventory, hotbar, dropping, chat keys, F5... everything), your mouse turns their head, and when
 * a menu is open on their side your pointer moves and clicks in it.
 * Only while they share their screen with you, only after they press R, and their own Esc stops it.
 *
 * Messages ("ctl", op): req / ok / no / stop, and "in" (controller -> controlled, ~30 times a second):
 *   dx, dy  head turning since the last message (when no menu is open)
 *   e       events: {t:"k", k, s, m, a} key, {t:"b", b, a} mouse button, {t:"p", x, y} pointer (0..1),
 *           {t:"w", v} scroll
 */
public final class RemoteControl {
	private RemoteControl() {}

	// ---- being controlled
	public static volatile String controlledBy = null;
	private static long lastInput;
	private static double lookX, lookY;
	private static final java.util.List<JsonElement> events = new java.util.ArrayList<>();
	private static boolean escWasDown;
	/** Keys/buttons the controller is holding down on my game (released when control ends). */
	private static final Set<String> held = new HashSet<>();

	// ---- controlling someone
	public static volatile String controlling = null;
	public static volatile String controlState = "";
	private static long lastSend;
	public static double outDx, outDy;
	public static final JsonArray outEvents = new JsonArray();

	public static boolean isControlled() { return controlledBy != null; }

	private static boolean pauseWasOn = false;

	private static String asked;

	public static void requestControl(String uuid) {
		int wait = ScreenShare.askWait(uuid, "c");
		if (wait > 0) { controlState = "You can ask again in " + wait + "s"; return; }
		ScreenShare.LAST_ASK.put("c" + uuid, System.currentTimeMillis());
		asked = uuid;
		controlState = "Asking " + TeamStore.get().nameOf(uuid) + " for control...";
		send(uuid, "req");
	}

	public static void stopControlling() {
		String c = controlling;
		if (c != null) send(c, "stop");
		controlling = null;
		controlState = "";
	}

	public static void stopAll(String why) {
		String c = controlledBy;
		if (c != null) {
			send(c, "stop");
			releaseAll();
			controlledBy = null;
			if (why != null) TeamStore.get().notice(why);
		}
		controlling = null;
	}

	private static void send(String to, String op) {
		JsonObject m = Wire.msg("ctl");
		m.addProperty("to", to);
		m.addProperty("op", op);
		TeamClient.get().send(m);
	}

	// ---- controller side: WatchScreen calls these
	public static void key(KeyInput k, boolean down) {
		JsonObject e = new JsonObject();
		e.addProperty("t", "k");
		e.addProperty("k", k.key());
		e.addProperty("s", k.scancode());
		e.addProperty("m", k.modifiers());
		e.addProperty("a", down ? 1 : 0);
		outEvents.add(e);
	}

	public static void button(int b, boolean down) {
		JsonObject e = new JsonObject();
		e.addProperty("t", "b");
		e.addProperty("b", b);
		e.addProperty("a", down ? 1 : 0);
		outEvents.add(e);
	}

	public static void pointer(double rx, double ry) {
		JsonObject e = new JsonObject();
		e.addProperty("t", "p");
		e.addProperty("x", Math.round(rx * 10000) / 10000.0);
		e.addProperty("y", Math.round(ry * 10000) / 10000.0);
		outEvents.add(e);
	}

	public static void scroll(double v) {
		JsonObject e = new JsonObject();
		e.addProperty("t", "w");
		e.addProperty("v", v);
		outEvents.add(e);
	}

	/** Mouse and keys that came by the straight line. */
	public static void fromLine(JsonObject m) { if ("in".equals(Wire.str(m, "op", ""))) receive(m); }

	static void receive(JsonObject m) {
		String from = Wire.str(m, "from", "");
		String op = Wire.str(m, "op", "");
		TeamStore ts = TeamStore.get();
		switch (op) {
			case "req" -> {
				if (!ScreenShare.isWatchedBy(from)) { send(from, "no"); return; }
				if (dev.luca.deflink.config.Config.get().controlNoAsk) {
					if (controlledBy != null && !controlledBy.equals(from)) { send(controlledBy, "stop"); releaseAll(); }
					// this PC said yes in advance (Settings > Privacy), e.g. a host left running while its owner is away
					controlledBy = from;
					lastInput = System.currentTimeMillis();
					send(from, "ok");
					ts.notice(ts.nameOf(from) + " is controlling your game. Press Esc to stop.");
					return;
				}
				Long prev = ScreenShare.ASKED_ME.put("c" + from, System.currentTimeMillis());
				if (prev != null && System.currentTimeMillis() - prev < ScreenShare.ASK_COOLDOWN) { send(from, "no"); return; }
				ts.ask(ts.nameOf(from) + " wants to control you", "They can move, click and type in your game. Press Esc any time to take it back.", "minecraft:lead", "Give control", "No",
						() -> {
							if (controlledBy != null && !controlledBy.equals(from)) { send(controlledBy, "stop"); releaseAll(); }
							controlledBy = from;
							lastInput = System.currentTimeMillis();
							send(from, "ok");
							ts.notice(ts.nameOf(from) + " is controlling your game. Press Esc to stop.");
						},
						() -> send(from, "no"));
			}
			case "ok" -> { if (from.equals(asked)) { asked = null; controlling = from; controlState = ""; } }
			case "no" -> { if (controlling == null) controlState = ts.nameOf(from) + " said no"; }
			case "stop" -> {
				if (from.equals(controlledBy)) { releaseAll(); controlledBy = null; ts.notice(ts.nameOf(from) + " stopped controlling you"); }
				if (from.equals(controlling)) { controlling = null; controlState = "Control ended"; }
			}
			case "in" -> {
				if (!from.equals(controlledBy)) return;
				lastInput = System.currentTimeMillis();
				lookX += clamp(Wire.dbl(m, "dx", 0), 3000);
				lookY += clamp(Wire.dbl(m, "dy", 0), 3000);
				if (m.has("e") && m.get("e").isJsonArray()) {
					JsonArray a = m.getAsJsonArray("e");
					for (int i = 0; i < a.size() && i < 64; i++) events.add(a.get(i));
				}
			}
			default -> {}
		}
	}

	private static double clamp(double v, double max) { return Math.max(-max, Math.min(max, v)); }

	/** Every frame (smooth head turning and quick key presses). */
	public static void tick(MinecraftClient mc) {
		String c = controlling;
		long now = System.currentTimeMillis();
		if (c != null && now - lastSend >= 33 && (outDx != 0 || outDy != 0 || !outEvents.isEmpty() || now - lastSend > 1000)) {
			lastSend = now;
			JsonObject m = Wire.msg("ctl");
			m.addProperty("to", c);
			m.addProperty("op", "in");
			m.addProperty("dx", Math.round(outDx * 100) / 100.0);
			m.addProperty("dy", Math.round(outDy * 100) / 100.0);
			outDx = outDy = 0;
			if (!outEvents.isEmpty()) {
				m.add("e", outEvents.deepCopy());
				while (!outEvents.isEmpty()) outEvents.remove(0);
			}
			if (!dev.luca.deflink.stream.Lines.sendJson(c, m)) TeamClient.get().send(m);
		}

		// while controlled, a window in the background must not pause the game (it would freeze the controller)
		if (controlledBy != null && mc.options.pauseOnLostFocus) { mc.options.pauseOnLostFocus = false; pauseWasOn = true; }
		if (controlledBy == null && pauseWasOn) { mc.options.pauseOnLostFocus = true; pauseWasOn = false; }
		if (controlledBy == null) return;
		long win = mc.getWindow().getHandle();
		// my own Esc key always takes control back
		boolean esc = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_ESCAPE) == GLFW.GLFW_PRESS;
		if (esc && !escWasDown) { stopAll("You took back control"); escWasDown = true; return; }
		escWasDown = esc;
		if (now - lastInput > 6000) { stopAll("Remote control timed out"); return; }
		if (mc.player == null) return;
		if (mc.currentScreen == null && (lookX != 0 || lookY != 0)) mc.player.changeLookDirection(lookX, lookY);
		lookX = lookY = 0;
		if (events.isEmpty()) return;
		java.util.List<JsonElement> todo = new java.util.ArrayList<>(events);
		events.clear();
		for (JsonElement e : todo) {
			try { apply(mc, win, e.getAsJsonObject()); } catch (Throwable t) { DeflinkClient.LOGGER.debug("Remote input failed", t); }
		}
	}

	private static void apply(MinecraftClient mc, long win, JsonObject e) {
		switch (Wire.str(e, "t", "")) {
			case "k" -> {
				int k = Wire.num(e, "k", -1);
				if (k == GLFW.GLFW_KEY_ESCAPE && mc.currentScreen == null) return; // they can close menus, not open the pause menu
				boolean down = Wire.num(e, "a", 0) == 1;
				KeyInput in = new KeyInput(k, Wire.num(e, "s", 0), Wire.num(e, "m", 0));
				((KeyboardInvoker) mc.keyboard).deflink$onKey(win, down ? GLFW.GLFW_PRESS : GLFW.GLFW_RELEASE, in);
				String id = "k" + k + ":" + Wire.num(e, "s", 0);
				if (down) held.add(id); else held.remove(id);
			}
			case "b" -> {
				int b = Wire.num(e, "b", 0);
				if (b < 0 || b > 7) return;
				boolean down = Wire.num(e, "a", 0) == 1;
				((MouseInvoker) mc.mouse).deflink$onMouseButton(win, new MouseInput(b, 0), down ? GLFW.GLFW_PRESS : GLFW.GLFW_RELEASE);
				if (down) held.add("b" + b); else held.remove("b" + b);
			}
			case "p" -> {
				if (mc.currentScreen == null) return;
				double x = Math.max(0, Math.min(1, Wire.dbl(e, "x", 0))) * mc.getWindow().getWidth();
				double y = Math.max(0, Math.min(1, Wire.dbl(e, "y", 0))) * mc.getWindow().getHeight();
				((MouseInvoker) mc.mouse).deflink$onCursorPos(win, x, y);
			}
			case "w" -> ((MouseInvoker) mc.mouse).deflink$onMouseScroll(win, 0, Math.max(-5, Math.min(5, Wire.dbl(e, "v", 0))));
			default -> {}
		}
	}

	/** Let go of everything the controller was holding. */
	private static void releaseAll() {
		MinecraftClient mc = MinecraftClient.getInstance();
		long win = mc.getWindow().getHandle();
		for (String h : new HashSet<>(held)) {
			try {
				if (h.startsWith("k")) {
					String[] p = h.substring(1).split(":");
					((KeyboardInvoker) mc.keyboard).deflink$onKey(win, GLFW.GLFW_RELEASE, new KeyInput(Integer.parseInt(p[0]), Integer.parseInt(p[1]), 0));
				} else {
					((MouseInvoker) mc.mouse).deflink$onMouseButton(win, new MouseInput(Integer.parseInt(h.substring(1)), 0), GLFW.GLFW_RELEASE);
				}
			} catch (Throwable ignored) {}
		}
		held.clear();
	}
}
