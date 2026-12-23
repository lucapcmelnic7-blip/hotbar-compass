package dev.luca.deflink.cosmetics;

import com.google.gson.JsonObject;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.net.CosmeticNet;
import dev.luca.deflink.net.Wire;
import dev.luca.deflink.team.TeamStore;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.AssetInfo;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cosmetics: what I wear (saved in the config, published to everyone), what other Deflink players wear
 * (fetched for the players around me), emotes, and cape pictures.
 */
public final class Cosmetics {
	private Cosmetics() {}

	private static final Map<String, Profile> remote = new ConcurrentHashMap<>();
	/** Emote playing per player (uuid without dashes): id + when it started. */
	private static final Map<String, long[]> emoteStart = new ConcurrentHashMap<>();
	private static final Map<String, String> emoteId = new ConcurrentHashMap<>();
	/** Who somebody is dancing along with (uuid without dashes); missing = nobody, they lead. */
	private static final Map<String, String> LEAD = new ConcurrentHashMap<>();
	private static final Map<String, Integer> WALKING = new java.util.HashMap<>();
	private static boolean started, dirty = true;
	private static long lastWatch, lastPublish;
	private static Profile mineCache;

	public static void start() {
		if (started) return;
		started = true;
		CosmeticNet.start(new CosmeticNet.Listener() {
			@Override public void profile(String uuid, JsonObject p) {
				Profile pr = Profile.fromJson(p);
				MinecraftClient.getInstance().execute(() -> {
					Profile old = remote.get(uuid);
					if (old == null || pr.time >= old.time) remote.put(uuid, pr);
				});
			}
			@Override public void image(String hash, byte[] png) {
				MinecraftClient.getInstance().execute(() -> CapeTextures.received(hash, png));
			}
			@Override public void emote(String uuid, JsonObject e) {
				if (e.has("k")) {
					String fx = Wire.str(e, "k", "");
					net.minecraft.util.math.Vec3d at = new net.minecraft.util.math.Vec3d(Wire.dbl(e, "x", 0), Wire.dbl(e, "y", 0), Wire.dbl(e, "z", 0));
					boolean mob = e.has("m") && e.get("m").getAsBoolean();
					if (Catalog.find(Catalog.Slot.KILL, fx) != null && Config.get().showCosmetics && !Config.get().lite && (!mob || Config.get().killFxMobs))
						MinecraftClient.getInstance().execute(() -> KillEffects.play(fx, at, KillEffects.findBody(at)));
					return;
				}
				String react = Wire.str(e, "r", "");
				if (!react.isEmpty()) {
					MinecraftClient.getInstance().execute(() -> { if (sees(uuid)) Reactions.show(uuid, react); });
					return; // it only repeats the emote for older versions
				}
				String id = Wire.str(e, "e", "");
				MinecraftClient.getInstance().execute(() -> {
					if (!sees(uuid)) return;
					if (id.isEmpty() || Catalog.emote(id) == null) { emoteId.remove(uuid); emoteStart.remove(uuid); LEAD.remove(uuid); return; }
					long now = System.currentTimeMillis(), at = now - Math.max(0, Math.min(600_000, Wire.lng(e, "s", 0)));
					// dancing along: exactly in step with the leader as I see them, whatever the delay on the line
					String with = Wire.str(e, "w", "");
					if (with.matches("[0-9a-f]{32}") && !with.equals(uuid)) {
						LEAD.put(uuid, with);
						if (id.equals(emoteId.get(with)) && emoteStart.get(with) != null) at = emoteStart.get(with)[0];
						burst(uuid);
					} else LEAD.remove(uuid);
					emoteId.put(uuid, id);
					emoteStart.put(uuid, new long[]{at});
					follow(uuid);
				});
			}
		});
		CapeTextures.loadMine();
	}

	// ------------------------------------------------------------------ mine

	public static Profile mine() {
		if (mineCache == null) {
			Config c = Config.get();
			Profile p = new Profile();
			for (Map.Entry<String, String> e : c.cosmetics.entrySet()) {
				try {
					Catalog.Slot s = Catalog.Slot.valueOf(e.getKey());
					if (Catalog.find(s, e.getValue()) != null) p.worn.put(s, e.getValue());
				} catch (Exception ignored) {}
			}
			for (Map.Entry<String, int[]> e : c.cosmeticColors.entrySet()) {
				try {
					Catalog.Slot s = Catalog.Slot.valueOf(e.getKey());
					if (e.getValue() != null && e.getValue().length == 2) p.colors.put(s, e.getValue().clone());
				} catch (Exception ignored) {}
			}
			if ("custom".equals(p.get(Catalog.Slot.CAPE)) && !c.capeHash.isEmpty()) {
				p.capeHash = c.capeHash;
				p.capeFrames = c.capeFrames;
				p.capeMs = c.capeMs;
			}
			p.petName = Profile.cleanName(c.petName);
			p.time = c.cosmeticsTime;
			mineCache = p;
		}
		return mineCache;
	}

	/** Wear something (or "" to take that slot off). */
	public static void wear(Catalog.Slot slot, String id) {
		Config c = Config.get();
		if (id == null || id.isEmpty() || id.equals(c.cosmetics.get(slot.name()))) c.cosmetics.remove(slot.name());
		else c.cosmetics.put(slot.name(), id);
		changed();
	}

	/** Set my main (which = 0) or accent (1) colour for a slot; rgb -1 = back to the cosmetic's own. */
	public static void setColor(Catalog.Slot slot, int which, int rgb) {
		Config c = Config.get();
		int[] cur = c.cosmeticColors.getOrDefault(slot.name(), new int[]{-1, -1}).clone();
		cur[which] = rgb < 0 ? -1 : rgb & 0xFFFFFF;
		if (cur[0] < 0 && cur[1] < 0) c.cosmeticColors.remove(slot.name()); else c.cosmeticColors.put(slot.name(), cur);
		changed();
	}

	public static void changed() {
		Config c = Config.get();
		c.cosmeticsTime = System.currentTimeMillis();
		Config.save();
		mineCache = null;
		dirty = true;
	}

	/** Save what I'm wearing as a set. */
	public static void saveSet(String name) {
		Config c = Config.get();
		c.outfits.put(name, new java.util.LinkedHashMap<>(c.cosmetics));
		while (c.outfits.size() > 20) c.outfits.remove(c.outfits.keySet().iterator().next());
		Config.save();
	}

	public static void wearSet(String name) {
		Config c = Config.get();
		Map<String, String> s = c.outfits.get(name);
		if (s == null) return;
		c.cosmetics.clear();
		c.cosmetics.putAll(s);
		// the custom cape only if I still have a picture
		if ("custom".equals(c.cosmetics.get(Catalog.Slot.CAPE.name())) && c.capeHash.isEmpty()) c.cosmetics.remove(Catalog.Slot.CAPE.name());
		changed();
	}

	// ------------------------------------------------------------------ others

	public static String id(UUID u) { return CosmeticNet.id(u.toString()); }

	/** What this player wears, or null (nothing, hidden, or turned off). */
	private static long lastCombat;
	private static boolean cameraChanged;

	/** You hit something or got hit (used to hide cosmetics during fights, if turned on). */
	/** Hit someone or got hit in the last seconds. */
	public static boolean fighting() { return System.currentTimeMillis() - lastCombat < 7000; }

	public static void combat() { lastCombat = System.currentTimeMillis(); }

	public static boolean inFight() {
		return Config.get().hideCosmeticsInFights && System.currentTimeMillis() - lastCombat < 8000;
	}

	/** Whether this player's cosmetics and emotes show for me (settings and hidden players). */
	private static boolean sees(String id) {
		Config c = Config.get();
		return c.showCosmetics && !c.lite && !c.hideCosmeticsOf.contains(id) && (!c.cosmeticsTeamOnly || TeamStore.get().mateByUuid(id) != null);
	}

	// ---- the figure in the menu: shows what the mouse is over, before you click it

	/** The number the menu figure carries instead of an entity id. */
	public static final int DOLL = -7331;
	private static Profile dollLook;
	private static String dollEmote = "";
	private static long dollSince;
	/** True only while the menu figure is being prepared. */
	public static boolean dolling;

	/** What the menu figure tries on (null = just what I wear) and which emote it does ("" = none). */
	public static void doll(Catalog.Slot slot, String id, String emote) {
		if (slot == null) dollLook = null;
		else {
			Profile m = mine(), p = new Profile();
			p.worn.putAll(m.worn);
			p.colors.putAll(m.colors);
			p.capeHash = m.capeHash; p.capeFrames = m.capeFrames; p.capeMs = m.capeMs;
			if (id.isEmpty()) p.worn.remove(slot); else p.worn.put(slot, id);
			dollLook = p;
		}
		if (!emote.equals(dollEmote)) { dollEmote = emote; dollSince = System.currentTimeMillis(); }
	}

	public static Profile dollProfile() { return dollLook != null ? dollLook : mine(); }

	public static Profile of(UUID uuid) {
		if (dolling) return dollProfile();
		if (inFight()) return null;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player != null && uuid.equals(mc.player.getUuid())) return mine();
		Config c = Config.get();
		if (!c.showCosmetics || c.lite) return null;
		String id = id(uuid);
		if (c.hideCosmeticsOf.contains(id)) return null;
		if (c.cosmeticsTeamOnly && TeamStore.get().mateByUuid(uuid.toString()) == null) return null;
		return remote.get(id);
	}

	public static Profile ofEntity(int entityId) {
		if (entityId == DOLL) return dollProfile();
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null) return null;
		Entity e = mc.world.getEntityById(entityId);
		return e instanceof PlayerEntity p ? of(p.getUuid()) : null;
	}

	// ------------------------------------------------------------------ emotes

	/** Whom this player is dancing along with: the leader's id, or their own when they lead (or dance alone). */
	static String leadOf(UUID uuid) { String i = id(uuid); return LEAD.getOrDefault(i, i); }

	/** How many are doing this leader's emote right now, the leader included. */
	static int together(String lead) {
		int n = 0;
		for (String u : emoteId.keySet()) if (LEAD.getOrDefault(u, u).equals(lead)) n++;
		return Math.max(1, n);
	}

	/** Do what this player is doing, in step with them. */
	public static void join(PlayerEntity p) {
		Object[] e = emoteOf(p.getUuid());
		MinecraftClient mc = MinecraftClient.getInstance();
		if (e == null || mc.player == null) return;
		Catalog.Emote em = Catalog.emote((String) e[0]);
		long t = (Long) e[1];
		boolean late = em != null && em.ms() > 0 && t > em.ms() * 0.6; // nearly over: do it once from the start instead
		begin((String) e[0], late ? 0 : t, leadOf(p.getUuid()), true);
		burst(id(mc.player.getUuid()));
	}

	/** My leader started something else: I go along. */
	private static void follow(String leader) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null || mc.world == null) return;
		if (!leader.equals(LEAD.get(id(mc.player.getUuid()))) || emoteOf(mc.player.getUuid()) == null) return;
		for (PlayerEntity p : mc.world.getPlayers())
			if (id(p.getUuid()).equals(leader)) {
				Object[] e = emoteOf(p.getUuid());
				if (e != null && !((String) e[0]).startsWith("duo_") && p.squaredDistanceTo(mc.player) < 12 * 12) join(p);
				return;
			}
	}

	/** A few notes when somebody joins in. */
	private static void burst(String uuid) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null) return;
		for (PlayerEntity p : mc.world.getPlayers()) {
			if (!id(p.getUuid()).equals(uuid)) continue;
			for (int i = 0; i < 6; i++) {
				double a = i * Math.PI / 3;
				SoftFx.add(SoftFx.NOTE, p.getX() + Math.cos(a) * 0.6, p.getY() + 1.6, p.getZ() + Math.sin(a) * 0.6).vel(Math.cos(a) * 0.03, 0.05, Math.sin(a) * 0.03)
						.size(0.12f, 0.12f).life(1.1f).col(net.minecraft.util.math.MathHelper.hsvToRgb(i / 6f, 0.6f, 1f));
			}
			return;
		}
	}

	/** A pose for a group photo: like an emote, but the camera stays where it is. */
	public static void pose(String id) { begin(id, 0, "", false); }

	private static void begin(String id, long since, String lead, boolean camera) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null) return;
		String me = id(mc.player.getUuid());
		if (lead.equals(me)) lead = "";
		emoteId.put(me, id);
		emoteStart.put(me, new long[]{System.currentTimeMillis() - since});
		if (lead.isEmpty()) LEAD.remove(me); else LEAD.put(me, lead);
		// see yourself do it (like Essential); back to normal when it ends
		if (camera && Config.get().emoteCamera && mc.options.getPerspective() == net.minecraft.client.option.Perspective.FIRST_PERSON) {
			mc.options.setPerspective(net.minecraft.client.option.Perspective.THIRD_PERSON_FRONT);
			cameraChanged = true;
		}
		JsonObject e = new JsonObject();
		e.addProperty("e", id);
		if (since > 0) e.addProperty("s", since);
		if (!lead.isEmpty()) e.addProperty("w", lead);
		CosmeticNet.emote(mc.player.getUuid().toString(), e);
	}

	/** Pictures and tests only: somebody else does this emote. */
	public static void testOther(UUID uuid, String id) { emoteId.put(id(uuid), id); emoteStart.put(id(uuid), new long[]{System.currentTimeMillis()}); }

	public static void playEmote(String id) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null) return;
		String me = id(mc.player.getUuid());
		if (id == null || id.isEmpty() || id.equals(emoteId.get(me))) {
			emoteId.remove(me);
			emoteStart.remove(me);
			LEAD.remove(me);
		} else { begin(id, 0, "", true); return; }
		JsonObject e = new JsonObject();
		e.addProperty("e", "");
		CosmeticNet.emote(mc.player.getUuid().toString(), e);
	}

	/** How long one round of an emote takes (ms). */
	public static int emoteLength(String id) { var a = Emotes.ANIMS.get(id); return a == null ? 1500 : a.ms(); }

	/** Pictures only: show this moment of an emote. */
	public static void testEmote(String id, int ms) {
		String me = id(MinecraftClient.getInstance().player.getUuid());
		emoteId.put(me, id);
		emoteStart.put(me, new long[]{System.currentTimeMillis() - ms});
	}

	/** The emote this player is doing and for how long (ms), or null. */
	public static Object[] emoteOf(UUID uuid) {
		String id = id(uuid);
		String e = emoteId.get(id);
		if (e == null) return null;
		long[] st = emoteStart.get(id);
		if (st == null) return null;
		long t = System.currentTimeMillis() - st[0];
		Catalog.Emote em = Catalog.emote(e);
		if (em == null || (em.ms() > 0 && t > em.ms())) {
			emoteId.remove(id);
			emoteStart.remove(id);
			return null;
		}
		return new Object[]{e, t};
	}

	public static Object[] emoteOfEntity(int entityId) {
		if (entityId == DOLL) {
			if (dollEmote.isEmpty()) return null;
			long t = System.currentTimeMillis() - dollSince;
			Catalog.Emote em = Catalog.emote(dollEmote);
			// one-shots start over after a short breath while the mouse stays there
			if (em != null && em.ms() > 0) { t %= em.ms() + 700; if (t > em.ms()) return null; }
			return new Object[]{dollEmote, t};
		}
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null) return null;
		Entity e = mc.world.getEntityById(entityId);
		return e instanceof PlayerEntity p ? emoteOf(p.getUuid()) : null;
	}

	// ------------------------------------------------------------------ capes

	/** The cape texture to show for this player right now (animated capes change over time), or null. */
	public static AssetInfo.TextureAsset capeFor(UUID uuid) {
		Profile p = of(uuid);
		if (p == null) return null;
		String c = p.get(Catalog.Slot.CAPE);
		if (c.isEmpty()) return null;
		if (c.equals("custom")) {
			if (p.capeHash.isEmpty()) return null;
			return CapeTextures.frame(p.capeHash, p.capeMs);
		}
		return CapeTextures.builtIn(c);
	}

	// ------------------------------------------------------------------ every tick

	public static void tick(MinecraftClient mc) {
		if (mc.world == null || mc.player == null) return;
		start();
		long now = System.currentTimeMillis();
		if (mc.player.hurtTime > 0) combat();
		// walking, jumping or sneaking stops your emote (after a short moment so the key that started it doesn't)
		Object[] mineNow = emoteOf(mc.player.getUuid());
		if (mineNow != null && (Long) mineNow[1] > 400 && mc.currentScreen == null) {
			var o = mc.options;
			if (o.forwardKey.isPressed() || o.backKey.isPressed() || o.leftKey.isPressed() || o.rightKey.isPressed()
					|| o.jumpKey.isPressed() || o.sneakKey.isPressed() || o.attackKey.isPressed()) playEmote("");
		}
		if (cameraChanged && emoteOf(mc.player.getUuid()) == null) {
			cameraChanged = false;
			if (mc.options.getPerspective() == net.minecraft.client.option.Perspective.THIRD_PERSON_FRONT)
				mc.options.setPerspective(net.minecraft.client.option.Perspective.FIRST_PERSON);
		}
		// somebody else's dance: stop showing it when they clearly walk off (their "stop" can get lost on the way)
		for (PlayerEntity p : mc.world.getPlayers()) {
			if (p == mc.player) continue;
			String pid = id(p.getUuid());
			if (!emoteId.containsKey(pid)) continue;
			double mx = p.getX() - p.lastX, mz = p.getZ() - p.lastZ;
			if (mx * mx + mz * mz < 0.01) WALKING.remove(pid);
			else if (WALKING.merge(pid, 1, Integer::sum) > 12) { emoteId.remove(pid); emoteStart.remove(pid); WALKING.remove(pid); }
		}
		// a dance stops when you walk away
		String me = id(mc.player.getUuid());
		if (emoteId.containsKey(me) && mc.player.getVelocity().horizontalLengthSquared() > 0.004 && now - emoteStart.get(me)[0] > 400) playEmote("");
		if (dirty && now - lastPublish > 1500) {
			dirty = false;
			lastPublish = now;
			CosmeticNet.setMine(mc.player.getUuid().toString(), mine().toJson());
		}
		if (now - lastWatch > 1000) {
			lastWatch = now;
			Set<String> around = new HashSet<>();
			for (PlayerEntity p : mc.world.getPlayers()) {
				if (p == mc.player || p.squaredDistanceTo(mc.player) > 128 * 128) continue;
				// NPCs and fake players have version-2 UUIDs; only real accounts can have Deflink
				if (p.getUuid().version() != 4) continue;
				around.add(p.getUuid().toString());
			}
			CosmeticNet.watch(around);
			// fetch cape pictures we don't have yet
			for (String u : around) {
				Profile pr = remote.get(CosmeticNet.id(u));
				if (pr != null && "custom".equals(pr.get(Catalog.Slot.CAPE)) && !pr.capeHash.isEmpty()) CapeTextures.need(pr.capeHash, pr.capeFrames);
			}
		}
		CosmeticParticles.tick(mc);
		dev.luca.deflink.util.Safe.run("pets", () -> Pets.tick(mc));
	}

	/** Called when leaving a world: forget the players we were seeing. */
	public static void clearOthers() {
		CosmeticNet.watch(Set.of()); // else the brokers would not send their looks again in the next world
		remote.clear();
		emoteId.clear();
		emoteStart.clear();
		LEAD.clear();
		Reactions.clear();
		DeflinkClient.LOGGER.debug("Cosmetics: cleared");
	}
}
