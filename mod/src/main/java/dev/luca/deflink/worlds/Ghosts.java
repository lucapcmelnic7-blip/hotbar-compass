package dev.luca.deflink.worlds;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import dev.luca.deflink.net.StandIn;
import dev.luca.deflink.net.Wire;
import dev.luca.deflink.team.MateState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.network.OtherClientPlayerEntity;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * People and animals of another world. They are never part of mine: they only get drawn, and glide between the
 * places that arrive a few times a second.
 */
public final class Ghosts {
	static final int MAX = 40;
	private static final EquipmentSlot[] SLOTS = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

	// ------------------------------------------------------------------ skins of people who aren't on my server

	private static final Map<UUID, SkinTextures> SKINS = new ConcurrentHashMap<>();
	private static final Set<UUID> ASKED = ConcurrentHashMap.newKeySet();

	public static SkinTextures skin(UUID id) {
		SkinTextures t = SKINS.get(id);
		if (t != null) return t;
		MinecraftClient mc = MinecraftClient.getInstance();
		var e = mc.getNetworkHandler() == null ? null : mc.getNetworkHandler().getPlayerListEntry(id);
		if (e != null) return e.getSkinTextures();
		if (id.version() == 4 && ASKED.add(id)) StandIn.background(() -> {
			try {
				var r = mc.getApiServices().sessionService().fetchProfile(id, false);
				if (r != null) mc.getSkinProvider().fetchSkinTextures(r.profile()).thenAccept(x -> x.ifPresent(y -> SKINS.put(id, y)));
			} catch (Exception ignored) {}
		});
		return DefaultSkinHelper.getSkinTextures(id);
	}

	public static UUID uuid(String s) {
		try { return UUID.fromString(s.replaceFirst("(.{8})(.{4})(.{4})(.{4})(.{12})", "$1-$2-$3-$4-$5")); } catch (Exception e) { return new UUID(0, s.hashCode()); }
	}

	private static final class Person extends OtherClientPlayerEntity {
		private final UUID id;
		Person(ClientWorld w, UUID id, String name) { super(w, new GameProfile(id, name)); this.id = id; }
		@Override public SkinTextures getSkin() { return Ghosts.skin(id); }
		void swing() { swingHand(Hand.MAIN_HAND, false); }
		void hand() { tickHandSwing(); }
	}

	private static final class Ghost {
		Entity e;
		double x, y, z;
		float yaw, head, pitch;
		int flags;
		long seen;
	}

	private final Map<Integer, Ghost> all = new HashMap<>();
	private ClientWorld of;
	private static int ids = Integer.MIN_VALUE / 2;

	/** The place moved on, the same people are in it. */
	void moveTo(Ghosts o) { o.all.clear(); o.all.putAll(all); o.of = of; }

	public int size() { return all.size(); }

	/** For names drawn over the picture: {name, x, y, z}. */
	public List<Object[]> names() {
		List<Object[]> l = new ArrayList<>();
		for (Ghost g : all.values()) if (g.e instanceof Person p) l.add(new Object[]{p.getGameProfile().name(), g.e.getX(), g.e.getY() + g.e.getHeight() + 0.4, g.e.getZ()});
		return l;
	}

	// ------------------------------------------------------------------ writing down who's where

	/** Everybody inside a box: {l: [[id, type, x, y, z, yaw, head, pitch, flags]...], p: {id: {u, n, g}}}. gear: also what they wear. */
	static JsonObject write(MinecraftClient mc, Slice s, boolean gear) {
		JsonObject o = new JsonObject();
		JsonArray l = new JsonArray();
		JsonObject people = new JsonObject();
		var box = new net.minecraft.util.math.Box(s.x, s.y, s.z, s.x + s.w, s.y + s.h, s.z + s.d);
		List<Entity> es = new ArrayList<>();
		for (Entity e : mc.world.getEntities()) if (box.contains(e.getX(), e.getY(), e.getZ()) && !e.isInvisible() && !e.isSpectator() && worth(e)) es.add(e);
		es.sort((a, b) -> Boolean.compare(b instanceof AbstractClientPlayerEntity, a instanceof AbstractClientPlayerEntity));
		for (Entity e : es) {
			if (l.size() >= MAX) break;
			JsonArray a = new JsonArray();
			a.add(e.getId());
			a.add(e instanceof AbstractClientPlayerEntity ? "" : Registries.ENTITY_TYPE.getId(e.getType()).toString().replaceFirst("^minecraft:", ""));
			a.add(Math.round((e.getX() - s.x) * 32)); a.add(Math.round((e.getY() - s.y) * 32)); a.add(Math.round((e.getZ() - s.z) * 32));
			a.add(Math.round(e.getBodyYaw()) % 360); a.add(Math.round(e.getHeadYaw()) % 360); a.add(Math.round(e.getPitch()));
			int f = 0;
			if (e.isSneaking()) f |= 1;
			if (e.getPose() == EntityPose.SWIMMING) f |= 2;
			if (e.getPose() == EntityPose.GLIDING) f |= 4;
			if (e instanceof LivingEntity v) { if (v.handSwinging) f |= 8; if (v.isBaby()) f |= 16; if (v.isSleeping()) f |= 64; }
			if (e.isOnFire()) f |= 32;
			a.add(f);
			l.add(a);
			if (gear && e instanceof AbstractClientPlayerEntity p) {
				JsonObject q = new JsonObject();
				q.addProperty("u", p.getUuidAsString().replace("-", ""));
				q.addProperty("n", p.getGameProfile().name());
				JsonArray g = new JsonArray();
				for (EquipmentSlot k : SLOTS) { ItemStack st = p.getEquippedStack(k); g.add(st.isEmpty() ? "" : Registries.ITEM.getId(st.getItem()) + (st.hasGlint() ? "*" : "")); }
				q.add("g", g);
				people.add(String.valueOf(e.getId()), q);
			}
		}
		o.add("l", l);
		if (gear) o.add("p", people);
		return o;
	}

	private static boolean worth(Entity e) {
		return e instanceof LivingEntity && e.isAlive() || e.getType() == EntityType.MINECART || e.getType() == EntityType.END_CRYSTAL || Registries.ENTITY_TYPE.getId(e.getType()).getPath().endsWith("_boat");
	}

	// ------------------------------------------------------------------ and bringing it to life

	void read(JsonObject o, Slice s) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null || !o.has("l") || !o.get("l").isJsonArray()) return;
		if (of != mc.world) { all.clear(); of = mc.world; }
		JsonObject people = o.has("p") && o.get("p").isJsonObject() ? o.getAsJsonObject("p") : null;
		Set<Integer> here = new HashSet<>();
		long now = System.currentTimeMillis();
		for (JsonElement el : o.getAsJsonArray("l")) {
			if (here.size() >= MAX) break;
			try {
				JsonArray a = el.getAsJsonArray();
				int id = a.get(0).getAsInt();
				String type = a.get(1).getAsString();
				Ghost g = all.get(id);
				JsonObject who = people != null && people.has("" + id) ? people.getAsJsonObject("" + id) : null;
				boolean fresh = g == null;
				if (fresh) {
					Entity e;
					if (type.isEmpty()) {
						if (who == null) continue; // their name comes with the next one
						e = new Person(mc.world, uuid(Wire.str(who, "u", "")), Wire.str(who, "n", "?").replaceAll("[^A-Za-z0-9_ .*-]", ""));
					} else {
						Identifier t = Identifier.tryParse(type);
						if (t == null || !Registries.ENTITY_TYPE.containsId(t)) continue;
						EntityType<?> et = Registries.ENTITY_TYPE.get(t);
						if (et == EntityType.PLAYER) continue;
						e = et.create(mc.world, SpawnReason.LOAD);
						if (e == null) continue;
					}
					e.setId(ids++);
					g = new Ghost();
					g.e = e;
					all.put(id, g);
				}
				here.add(id);
				g.seen = now;
				g.x = s.x + a.get(2).getAsInt() / 32.0; g.y = s.y + a.get(3).getAsInt() / 32.0; g.z = s.z + a.get(4).getAsInt() / 32.0;
				g.yaw = a.get(5).getAsInt(); g.head = a.get(6).getAsInt(); g.pitch = a.get(7).getAsInt();
				int f = a.get(8).getAsInt();
				if ((f & 8) != 0 && (g.flags & 8) == 0 && g.e instanceof Person p) p.swing();
				g.flags = f;
				if (fresh || Math.abs(g.x - g.e.getX()) + Math.abs(g.z - g.e.getZ()) + Math.abs(g.y - g.e.getY()) > 12) place(g);
				g.e.setSneaking((f & 1) != 0);
				g.e.setPose((f & 4) != 0 ? EntityPose.GLIDING : (f & 2) != 0 ? EntityPose.SWIMMING : (f & 64) != 0 ? EntityPose.SLEEPING : (f & 1) != 0 ? EntityPose.CROUCHING : EntityPose.STANDING);
				if (g.e instanceof MobEntity m) m.setBaby((f & 16) != 0);
				if (who != null && g.e instanceof Person p && who.has("g")) {
					JsonArray q = who.getAsJsonArray("g");
					for (int i = 0; i < Math.min(6, q.size()); i++) p.equipStack(SLOTS[i], item(q.get(i).getAsString()));
				}
			} catch (Exception x) { broken(x); } // one broken entry
		}
		all.keySet().retainAll(here);
	}

	private static boolean told;
	private static void broken(Exception e) { if (!told) { told = true; dev.luca.deflink.DeflinkClient.LOGGER.warn("Window: somebody there can't be shown", e); } }

	private static ItemStack item(String t) {
		if (t.isEmpty()) return ItemStack.EMPTY;
		JsonObject o = new JsonObject();
		o.addProperty("i", t.replace("*", ""));
		if (t.endsWith("*")) o.addProperty("g", 1);
		return MateState.stack(o);
	}

	private static void place(Ghost g) {
		g.e.setPosition(g.x, g.y, g.z);
		g.e.lastX = g.e.lastRenderX = g.x; g.e.lastY = g.e.lastRenderY = g.y; g.e.lastZ = g.e.lastRenderZ = g.z;
		g.e.setYaw(g.yaw); g.e.lastYaw = g.yaw;
		g.e.setBodyYaw(g.yaw); g.e.setHeadYaw(g.head);
		if (g.e instanceof LivingEntity v) { v.lastBodyYaw = g.yaw; v.lastHeadYaw = g.head; }
	}

	private static float turn(float from, float to, float k) { return from + ((to - from) % 360 + 540) % 360 * k - 180 * k; }

	/** Every tick: walk on towards the last known place. */
	void tick() {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (of != mc.world) { all.clear(); of = mc.world; return; }
		long now = System.currentTimeMillis();
		for (Iterator<Ghost> it = all.values().iterator(); it.hasNext(); ) {
			Ghost g = it.next();
			Entity e = g.e;
			if (now - g.seen > 15_000) { it.remove(); continue; }
			e.age++;
			e.lastX = e.lastRenderX = e.getX(); e.lastY = e.lastRenderY = e.getY(); e.lastZ = e.lastRenderZ = e.getZ();
			e.lastYaw = e.getYaw(); e.lastPitch = e.getPitch();
			double k = 0.34;
			double nx = e.getX() + (g.x - e.getX()) * k, ny = e.getY() + (g.y - e.getY()) * k, nz = e.getZ() + (g.z - e.getZ()) * k;
			double moved = Math.hypot(nx - e.getX(), nz - e.getZ());
			e.setPosition(nx, ny, nz);
			e.setPitch(e.getPitch() + (g.pitch - e.getPitch()) * 0.4f);
			if (e instanceof LivingEntity v) {
				v.lastBodyYaw = v.bodyYaw; v.lastHeadYaw = v.headYaw;
				v.bodyYaw = turn(v.bodyYaw, g.yaw, 0.4f);
				v.headYaw = turn(v.headYaw, g.head, 0.5f);
				e.setYaw(v.headYaw);
				v.limbAnimator.updateLimbs(Math.min(1, (float) moved * 4), 0.4f, v.isBaby() ? 3 : 1);
				if (e instanceof Person p) p.hand();
			} else e.setYaw(turn(e.getYaw(), g.yaw, 0.4f));
		}
	}

	void draw(CameraRenderState cam, MatrixStack ms, OrderedRenderCommandQueue queue, double ex, double ey, double ez, float far, float tick) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (of != mc.world) return;
		var disp = mc.getEntityRenderDispatcher();
		for (Ghost g : all.values()) {
			try {
				double dx = g.e.getX() - ex, dy = g.e.getY() - ey, dz = g.e.getZ() - ez;
				if (dx * dx + dy * dy + dz * dz > far * far) continue;
				var st = disp.getAndUpdateRenderState(g.e, tick);
				st.light = 0xF000F0;
				st.onFire = (g.flags & 32) != 0;
				st.shadowPieces.clear();
				st.leashDatas = null;
				st.displayName = null;
				disp.render(st, cam, st.x - ex, st.y - ey, st.z - ez, ms, queue);
			} catch (Exception e) { g.seen = 0; broken(e); } // something about it can't be drawn here: let it go
		}
	}
}
