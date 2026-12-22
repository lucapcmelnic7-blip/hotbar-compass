package dev.luca.deflink.team;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.net.Wire;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.BlockPos;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/**
 * Shares Litematica schematic placements with the team: what you place shows up for teammates on the same
 * server (same spot, rotation and mirror), moves when you move it and disappears when you remove it.
 * Everyone needs Litematica; Deflink talks to it at runtime, so it isn't needed to run Deflink.
 *
 * Messages ("schem", op):
 *   list  owner -> everyone   my placements {items:[{id, name, hash, x, y, z, rot, mir, srv, dim}]}
 *   need  viewer -> owner     send me the file {hash}
 *   file  owner -> viewer     {hash, data}
 *   layer anyone -> everyone  I changed the render layer {r: Litematica's own layer settings, srv, dim}: yours follows
 */
public final class LitematicaShare {
	private LitematicaShare() {}

	private static final String PREFIX = "[Team] ";
	private static Boolean present;
	private static boolean broken;

	/** Placements we made for teammates: owner uuid + "/" + id -> [placement, signature]. */
	private static final Map<String, Object[]> received = new HashMap<>();
	/** Latest list from each teammate. */
	private static final Map<String, JsonArray> lists = new HashMap<>();
	/** My files by hash, so I can send them when asked. */
	private static final Map<String, Path> myFiles = new HashMap<>();
	private static final Map<String, String[]> hashCache = new HashMap<>(); // path -> [modified, hash]
	private static final Map<String, Long> asked = new HashMap<>();
	private static String lastSent = "";
	private static long lastSentAt, lastScan;
	private static boolean cleaned;

	public static boolean available() {
		if (present == null) present = FabricLoader.getInstance().isModLoaded("litematica");
		return present && !broken;
	}

	static Path dir() { return Config.dataDir().resolve("schematics"); }

	// ------------------------------------------------------------------ reflection helpers

	private static Object manager() throws Exception {
		return Class.forName("fi.dy.masa.litematica.data.DataManager").getMethod("getSchematicPlacementManager").invoke(null);
	}

	private static Method find(Class<?> c, String name, int params) {
		for (Method m : c.getMethods()) if (m.getName().equals(name) && m.getParameterCount() == params) return m;
		throw new IllegalStateException("Litematica changed: no " + name);
	}

	private static Object call(Object o, String name, Object... args) throws Exception {
		return find(o.getClass(), name, args.length).invoke(o, args);
	}

	/** A "do nothing" object for Litematica's message callbacks. */
	private static Object quiet(Class<?> iface) {
		if (!iface.isInterface()) return null;
		return Proxy.newProxyInstance(iface.getClassLoader(), new Class<?>[]{iface}, (p, m, a) -> {
			if (m.getReturnType() == boolean.class) return false;
			return null;
		});
	}

	@SuppressWarnings("unchecked")
	private static List<Object> placements() throws Exception {
		return new ArrayList<>((List<Object>) call(manager(), "getAllSchematicsPlacements"));
	}

	private static String hashOf(Path file) throws Exception {
		String key = file.toString();
		String mod = String.valueOf(Files.getLastModifiedTime(file).toMillis());
		String[] c = hashCache.get(key);
		if (c != null && c[0].equals(mod)) return c[1];
		byte[] d = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file));
		String h = HexFormat.of().formatHex(d, 0, 12);
		hashCache.put(key, new String[]{mod, h});
		return h;
	}

	// ------------------------------------------------------------------ every tick

	public static void tick(MinecraftClient mc) {
		if (!available() || mc.world == null || mc.player == null) return;
		long now = System.currentTimeMillis();
		if (now - lastLayer >= 200) {
			lastLayer = now;
			try { layers(mc); } catch (Throwable t) {
				lastLayer = Long.MAX_VALUE / 2; // this Litematica has no layers we understand: the rest still works
				DeflinkClient.LOGGER.warn("Litematica layers can't be shared", t);
			}
		}
		if (now - lastScan < 1500) return;
		lastScan = now;
		try {
			if (!cleaned) {
				// placements left over from last time (saved by Litematica): remove, they come back fresh
				for (Object p : placements()) {
					if (String.valueOf(call(p, "getName")).startsWith(PREFIX)) call(manager(), "removeSchematicPlacement", p);
				}
				cleaned = true;
			}
			if (TeamClient.get().isOnline() && Config.get().shareLitematica) shareMine(mc, now);
			applyAll(mc);
		} catch (Throwable t) {
			broken = true;
			DeflinkClient.LOGGER.warn("Litematica sharing turned off (unsupported Litematica version?)", t);
		}
	}

	// ------------------------------------------------------------------ render layers

	private static long lastLayer;
	/** The layer settings the team and I last agreed on. */
	private static String layer;

	private static Object range() throws Exception {
		return Class.forName("fi.dy.masa.litematica.data.DataManager").getMethod("getRenderLayerRange").invoke(null);
	}

	private static JsonObject layerJson(Object range) throws Exception {
		JsonObject o = ((JsonObject) call(range, "toJson")).deepCopy();
		o.remove("hotkey_range_min"); // which end my hotkeys move is my own business
		o.remove("hotkey_range_max");
		return o;
	}

	/** I changed my layer: the others' follows. */
	private static void layers(MinecraftClient mc) throws Exception {
		if (!Config.get().followLayers) { layer = null; return; }
		String now = layerJson(range()).toString();
		if (layer == null) { layer = now; return; }
		if (now.equals(layer)) return;
		layer = now;
		if (!TeamClient.get().isOnline()) return;
		JsonObject m = Wire.msg("schem");
		m.addProperty("op", "layer");
		m.add("r", layerJson(range()));
		m.addProperty("srv", StateSender.currentServer(mc));
		m.addProperty("dim", mc.world.getRegistryKey().getValue().toString());
		TeamClient.get().send(m);
	}

	private static void follow(String from, JsonObject m) throws Exception {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!Config.get().followLayers || !available() || mc.world == null || !m.has("r") || !m.get("r").isJsonObject()) return;
		if (!dev.luca.deflink.hud.TeamHud.sameServer(Wire.str(m, "srv", ""), StateSender.currentServer(mc)) || !Wire.str(m, "dim", "").equals(mc.world.getRegistryKey().getValue().toString())) return;
		Object range = range();
		JsonObject mine = (JsonObject) call(range, "toJson");
		JsonObject r = m.getAsJsonObject("r").deepCopy();
		for (String k : new String[]{"hotkey_range_min", "hotkey_range_max"}) if (mine.has(k)) r.add(k, mine.get(k));
		String before = layerJson(range).toString();
		call(range, "fromJson", r);
		layer = layerJson(range).toString();
		if (layer.equals(before)) return;
		// setting the mode again makes Litematica redraw everything
		find(range.getClass(), "setLayerMode", 2).invoke(range, call(range, "getLayerMode"), false);
		TeamStore.get().notice(TeamStore.get().nameOf(from) + " changed the schematic layer: " + call(range, "getCurrentLayerString"));
	}

	private static void shareMine(MinecraftClient mc, long now) throws Exception {
		JsonArray items = new JsonArray();
		String srv = StateSender.currentServer(mc);
		String dim = mc.world.getRegistryKey().getValue().toString();
		for (Object p : placements()) {
			String name = String.valueOf(call(p, "getName"));
			if (name.startsWith(PREFIX)) continue; // a teammate's, not mine
			Object f = call(p, "getSchematicFile");
			Path file = f instanceof Path pp ? pp : f instanceof java.io.File ff ? ff.toPath() : null;
			if (file == null || !Files.isRegularFile(file) || Files.size(file) > 8_000_000) continue;
			String hash = hashOf(file);
			myFiles.put(hash, file);
			BlockPos o = (BlockPos) call(p, "getOrigin");
			JsonObject it = new JsonObject();
			it.addProperty("id", Integer.toHexString((name + "|" + file).hashCode()));
			it.addProperty("name", name);
			it.addProperty("hash", hash);
			it.addProperty("x", o.getX());
			it.addProperty("y", o.getY());
			it.addProperty("z", o.getZ());
			it.addProperty("rot", ((Enum<?>) call(p, "getRotation")).ordinal());
			it.addProperty("mir", ((Enum<?>) call(p, "getMirror")).ordinal());
			it.addProperty("srv", srv);
			it.addProperty("dim", dim);
			items.add(it);
		}
		String sig = items.toString();
		if (sig.equals(lastSent) && now - lastSentAt < 30_000) return;
		lastSent = sig;
		lastSentAt = now;
		JsonObject m = Wire.msg("schem");
		m.addProperty("op", "list");
		m.add("items", items);
		TeamClient.get().send(m);
	}

	/** Make teammates' placements match their latest lists (only those on my server and dimension). */
	private static void applyAll(MinecraftClient mc) throws Exception {
		String srv = StateSender.currentServer(mc);
		String dim = mc.world.getRegistryKey().getValue().toString();
		java.util.Set<String> wanted = new java.util.HashSet<>();
		for (Map.Entry<String, JsonArray> e : lists.entrySet()) {
			String owner = e.getKey();
			for (JsonElement el : e.getValue()) {
				JsonObject it = el.getAsJsonObject();
				if (!dev.luca.deflink.hud.TeamHud.sameServer(Wire.str(it, "srv", ""), srv) || !Wire.str(it, "dim", "").equals(dim)) continue;
				String hash = Wire.str(it, "hash", "");
				if (!hash.matches("[0-9a-f]{24}")) continue;
				String key = owner + "/" + Wire.str(it, "id", "");
				wanted.add(key);
				Path file = dir().resolve(hash + ".litematic");
				if (!Files.exists(file)) { need(owner, hash); continue; }
				String sig = it.toString();
				Object[] have = received.get(key);
				if (have != null && have[1].equals(sig)) continue;
				if (have != null && ((JsonObject) have[2]).get("hash").equals(it.get("hash")) && Wire.str((JsonObject) have[2], "name", "").equals(Wire.str(it, "name", ""))) {
					// only moved or turned: do the same with ours (keeps what you hid or changed in it)
					try {
						place(have[0], it);
						received.put(key, new Object[]{have[0], sig, it});
						continue;
					} catch (Exception ex) { DeflinkClient.LOGGER.debug("Placement can't be moved, making it again", ex); }
				}
				if (have != null) call(manager(), "removeSchematicPlacement", have[0]);
				Object placement = create(file, hash, it, TeamStore.get().nameOf(owner));
				if (placement != null) received.put(key, new Object[]{placement, sig, it});
				else received.remove(key);
			}
		}
		for (String key : new ArrayList<>(received.keySet())) {
			if (wanted.contains(key)) continue;
			call(manager(), "removeSchematicPlacement", received.remove(key)[0]);
		}
	}

	private static Object create(Path file, String hash, JsonObject it, String ownerName) throws Exception {
		Class<?> schemClass = Class.forName("fi.dy.masa.litematica.schematic.LitematicaSchematic");
		Object schem = find(schemClass, "createFromFile", 2).invoke(null, dir(), hash + ".litematic");
		if (schem == null) return null;
		Class<?> placeClass = Class.forName("fi.dy.masa.litematica.schematic.placement.SchematicPlacement");
		Method createFor = null;
		for (Method m : placeClass.getMethods()) if (m.getName().equals("createFor") && m.getParameterCount() == 5) createFor = m;
		if (createFor == null) throw new IllegalStateException("no createFor");
		BlockPos origin = new BlockPos(Wire.num(it, "x", 0), Wire.num(it, "y", 0), Wire.num(it, "z", 0));
		String name = PREFIX + Wire.str(it, "name", "Schematic") + " (" + ownerName + ")";
		Object p = createFor.invoke(null, schem, origin, name, true, true);
		int rot = Wire.num(it, "rot", 0), mir = Wire.num(it, "mir", 0);
		if (rot != 0) {
			Method m = find(placeClass, "setRotation", 2);
			Object[] vals = m.getParameterTypes()[0].getEnumConstants();
			if (rot > 0 && rot < vals.length) m.invoke(p, vals[rot], quiet(m.getParameterTypes()[1]));
		}
		if (mir != 0) {
			Method m = find(placeClass, "setMirror", 2);
			Object[] vals = m.getParameterTypes()[0].getEnumConstants();
			if (mir > 0 && mir < vals.length) m.invoke(p, vals[mir], quiet(m.getParameterTypes()[1]));
		}
		try { call(p, "setShouldBeSaved", false); } catch (Exception ignored) {} // a teammate's: not written into my world's list
		call(manager(), "addSchematicPlacement", p, false);
		return p;
	}

	private static void place(Object p, JsonObject it) throws Exception {
		Class<?> c = p.getClass();
		Method o = find(c, "setOrigin", 2), r = find(c, "setRotation", 2), mi = find(c, "setMirror", 2);
		o.invoke(p, new BlockPos(Wire.num(it, "x", 0), Wire.num(it, "y", 0), Wire.num(it, "z", 0)), quiet(o.getParameterTypes()[1]));
		Object[] rs = r.getParameterTypes()[0].getEnumConstants(), ms = mi.getParameterTypes()[0].getEnumConstants();
		r.invoke(p, rs[Math.floorMod(Wire.num(it, "rot", 0), rs.length)], quiet(r.getParameterTypes()[1]));
		mi.invoke(p, ms[Math.floorMod(Wire.num(it, "mir", 0), ms.length)], quiet(mi.getParameterTypes()[1]));
	}

	private static void need(String owner, String hash) {
		long now = System.currentTimeMillis();
		Long t = asked.get(hash);
		if (t != null && now - t < 20_000) return;
		asked.put(hash, now);
		JsonObject m = Wire.msg("schem");
		m.addProperty("to", owner);
		m.addProperty("op", "need");
		m.addProperty("hash", hash);
		TeamClient.get().send(m);
	}

	// ------------------------------------------------------------------ messages

	static void receive(JsonObject m) {
		String from = Wire.str(m, "from", "");
		String op = Wire.str(m, "op", "");
		try {
			switch (op) {
				case "list" -> {
					if (!m.has("items") || !m.get("items").isJsonArray()) return;
					JsonArray a = m.getAsJsonArray("items");
					if (a.size() > 64) return;
					lists.put(from, a);
				}
				case "layer" -> follow(from, m);
				case "need" -> {
					Path f = myFiles.get(Wire.str(m, "hash", ""));
					dev.luca.deflink.net.StandIn.background(() -> {
						try {
							if (f == null || !Files.isRegularFile(f)) return;
							JsonObject r = Wire.msg("schem");
							r.addProperty("to", from);
							r.addProperty("op", "file");
							r.addProperty("hash", Wire.str(m, "hash", ""));
							r.addProperty("data", Base64.getEncoder().encodeToString(Files.readAllBytes(f)));
							TeamClient.get().sendBulk(r);
						} catch (Exception e) { DeflinkClient.LOGGER.debug("Could not send a schematic", e); }
					});
				}
				case "file" -> {
					String hash = Wire.str(m, "hash", "");
					if (!hash.matches("[0-9a-f]{24}")) return;
					byte[] data = Base64.getDecoder().decode(Wire.str(m, "data", ""));
					if (data.length == 0 || data.length > 8_000_000) return;
					byte[] d = MessageDigest.getInstance("SHA-256").digest(data);
					if (!HexFormat.of().formatHex(d, 0, 12).equals(hash)) return; // not the file we asked for
					Files.createDirectories(dir());
					dev.luca.deflink.util.SafeFiles.write(dir().resolve(hash + ".litematic"), data);
					lastScan = 0; // place it right away
				}
				default -> {}
			}
		} catch (Exception e) {
			DeflinkClient.LOGGER.debug("Schematic share message failed", e);
		}
	}

	/** A teammate went offline: their placements go away. */
	public static void forget(String uuid) {
		lists.remove(uuid);
		lastScan = 0;
	}

	/** Leaving the world/team: remove every teammate placement. */
	public static void clear() {
		lists.clear();
		if (!available()) return;
		try {
			for (Object[] p : received.values()) call(manager(), "removeSchematicPlacement", p[0]);
		} catch (Throwable ignored) {
		}
		received.clear();
		lastSent = "";
		layer = null;
		asked.clear();
		cleaned = false; // next world: tidy up leftovers again
	}
}
