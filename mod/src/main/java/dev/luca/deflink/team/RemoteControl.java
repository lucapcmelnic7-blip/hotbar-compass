package dev.luca.deflink.team;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.net.Wire;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.option.KeyBinding;
import org.lwjgl.glfw.GLFW;

/**
 * Full remote control of a teammate's Minecraft (only Minecraft: movement, looking, clicking,
 * hotbar, inventory). Only while they share their screen with you, only after they press R,
 * and they can stop it any time with Esc.
 *
 * Messages ("ctl", op): req / ok / no / stop, and "in" (controller -> controlled, 20 times a second):
 *   k   held actions (bits: forward, back, left, right, jump, sneak, sprint, attack, use)
 *   dx, dy  mouse look since the last message
 *   e   one-off events: "attack", "use", "drop", "swap", "inv", "esc", "slot:N", "scroll:N",
 *       and screen clicks {b, x, y, d} with x/y from 0 to 1
 */
public final class RemoteControl {
	private RemoteControl() {}

	public static final int FORWARD = 1, BACK = 2, LEFT = 4, RIGHT = 8, JUMP = 16, SNEAK = 32, SPRINT = 64, ATTACK = 128, USE = 256;

	// ---- being controlled
	public static volatile String controlledBy = null;
	private static long lastInput;
	private static int held;
	private static double lookX, lookY;
	private static final java.util.List<JsonElement> events = new java.util.ArrayList<>();
	private static boolean escWasDown;

	// ---- controlling someone
	public static volatile String controlling = null;
	public static volatile String controlState = "";
	private static long lastSend;
	public static int outHeld;
	public static double outDx, outDy;
	public static final JsonArray outEvents = new JsonArray();

	public static boolean isControlled() { return controlledBy != null; }

	public static void requestControl(String uuid) {
		controlState = "Asking " + TeamStore.get().nameOf(uuid) + " for control...";
		send(uuid, "req");
	}

	public static void stopControlling() {
		String c = controlling;
		if (c != null) send(c, "stop");
		controlling = null;
		controlState = "";
	}

	/** Stop being controlled (and tell the controller). */
	public static void stopAll(String why) {
		String c = controlledBy;
		if (c != null) {
			send(c, "stop");
			releaseKeys();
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

	static void receive(JsonObject m) {
		String from = Wire.str(m, "from", "");
		String op = Wire.str(m, "op", "");
		TeamStore ts = TeamStore.get();
		switch (op) {
			case "req" -> {
				// only someone already watching my screen can ask
				if (!ScreenShare.watchers.containsKey(from)) { send(from, "no"); return; }
				ts.ask(ts.nameOf(from) + " wants to control you", "R = allow  ·  X = no  ·  Esc stops it", "minecraft:lead",
						() -> {
							controlledBy = from;
							lastInput = System.currentTimeMillis();
							send(from, "ok");
							ts.notice(ts.nameOf(from) + " is controlling your game. Press Esc to stop.");
						},
						() -> send(from, "no"));
			}
			case "ok" -> { controlling = from; controlState = ""; }
			case "no" -> { if (controlling == null) controlState = ts.nameOf(from) + " said no"; }
			case "stop" -> {
				if (from.equals(controlledBy)) { releaseKeys(); controlledBy = null; ts.notice(ts.nameOf(from) + " stopped controlling you"); }
				if (from.equals(controlling)) { controlling = null; controlState = "Control ended"; }
			}
			case "in" -> {
				if (!from.equals(controlledBy)) return;
				lastInput = System.currentTimeMillis();
				held = Wire.num(m, "k", 0);
				lookX += clamp(Wire.dbl(m, "dx", 0), 2000);
				lookY += clamp(Wire.dbl(m, "dy", 0), 2000);
				if (m.has("e") && m.get("e").isJsonArray()) {
					JsonArray a = m.getAsJsonArray("e");
					for (int i = 0; i < a.size() && i < 32; i++) events.add(a.get(i));
				}
			}
			default -> {}
		}
	}

	private static double clamp(double v, double max) { return Math.max(-max, Math.min(max, v)); }

	/** Every client tick. */
	public static void tick(MinecraftClient mc) {
		// controller side: send what we're pressing
		String c = controlling;
		long now = System.currentTimeMillis();
		if (c != null && now - lastSend >= 50) {
			lastSend = now;
			JsonObject m = Wire.msg("ctl");
			m.addProperty("to", c);
			m.addProperty("op", "in");
			m.addProperty("k", outHeld);
			m.addProperty("dx", Math.round(outDx * 100) / 100.0);
			m.addProperty("dy", Math.round(outDy * 100) / 100.0);
			outDx = outDy = 0;
			if (!outEvents.isEmpty()) {
				m.add("e", outEvents.deepCopy());
				while (!outEvents.isEmpty()) outEvents.remove(0);
			}
			TeamClient.get().send(m);
		}

		// controlled side
		if (controlledBy == null) return;
		long win = mc.getWindow().getHandle();
		boolean esc = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_ESCAPE) == GLFW.GLFW_PRESS;
		if (esc && !escWasDown) { stopAll("You took back control"); escWasDown = true; return; }
		escWasDown = esc;
		if (now - lastInput > 5000) { stopAll("Remote control timed out"); return; }
		if (mc.player == null) return;
		GameOptions o = mc.options;
		if (mc.currentScreen == null) {
			o.forwardKey.setPressed((held & FORWARD) != 0);
			o.backKey.setPressed((held & BACK) != 0);
			o.leftKey.setPressed((held & LEFT) != 0);
			o.rightKey.setPressed((held & RIGHT) != 0);
			o.jumpKey.setPressed((held & JUMP) != 0);
			o.sneakKey.setPressed((held & SNEAK) != 0);
			o.sprintKey.setPressed((held & SPRINT) != 0);
			o.attackKey.setPressed((held & ATTACK) != 0);
			o.useKey.setPressed((held & USE) != 0);
			if (lookX != 0 || lookY != 0) mc.player.changeLookDirection(lookX, lookY);
		} else {
			releaseKeys();
		}
		lookX = lookY = 0;
		for (JsonElement e : new java.util.ArrayList<>(events)) {
			try { event(mc, e); } catch (Throwable t) { DeflinkClient.LOGGER.debug("Remote event failed", t); }
		}
		events.clear();
	}

	private static void tap(KeyBinding kb) {
		KeyBinding.onKeyPressed(KeyBindingHelper.getBoundKeyOf(kb));
	}

	private static void event(MinecraftClient mc, JsonElement e) {
		GameOptions o = mc.options;
		if (e.isJsonPrimitive()) {
			String s = e.getAsString();
			if (s.startsWith("slot:")) {
				int n = Integer.parseInt(s.substring(5));
				if (n >= 0 && n < 9) mc.player.getInventory().setSelectedSlot(n);
				return;
			}
			if (s.startsWith("scroll:")) {
				int d = Integer.parseInt(s.substring(7));
				int slot = Math.floorMod(mc.player.getInventory().getSelectedSlot() - Integer.signum(d), 9);
				mc.player.getInventory().setSelectedSlot(slot);
				return;
			}
			switch (s) {
				case "attack" -> { if (mc.currentScreen == null) tap(o.attackKey); }
				case "use" -> { if (mc.currentScreen == null) tap(o.useKey); }
				case "drop" -> { if (mc.currentScreen == null) tap(o.dropKey); }
				case "swap" -> { if (mc.currentScreen == null) tap(o.swapHandsKey); }
				case "inv" -> {
					if (mc.currentScreen != null) mc.player.closeHandledScreen();
					else tap(o.inventoryKey);
				}
				case "esc" -> { if (mc.currentScreen != null) mc.player.closeHandledScreen(); }
				default -> {}
			}
			return;
		}
		if (e.isJsonObject() && mc.currentScreen != null) {
			// a click inside a menu (inventory, chest...) at the same spot the controller clicked
			JsonObject c = e.getAsJsonObject();
			double x = Wire.dbl(c, "x", 0) * mc.getWindow().getScaledWidth();
			double y = Wire.dbl(c, "y", 0) * mc.getWindow().getScaledHeight();
			int b = Wire.num(c, "b", 0);
			var click = new net.minecraft.client.gui.Click(x, y, new net.minecraft.client.input.MouseInput(b, 0));
			mc.currentScreen.mouseMoved(x, y);
			if (Wire.bool(c, "d")) mc.currentScreen.mouseClicked(click, false);
			else mc.currentScreen.mouseReleased(click);
		}
	}

	private static void releaseKeys() {
		GameOptions o = MinecraftClient.getInstance().options;
		for (KeyBinding k : new KeyBinding[]{o.forwardKey, o.backKey, o.leftKey, o.rightKey, o.jumpKey, o.sneakKey, o.sprintKey, o.attackKey, o.useKey})
			k.setPressed(false);
	}
}
