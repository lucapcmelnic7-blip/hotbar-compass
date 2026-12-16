package dev.luca.deflink.team;

import com.google.gson.JsonObject;
import dev.luca.deflink.cosmetics.Cosmetics;
import dev.luca.deflink.cosmetics.SoftFx;
import dev.luca.deflink.net.Wire;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Items;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

/**
 * Emotes for two: ask a teammate standing next to you, they say yes, and you both do it at once, facing each other.
 */
public final class DuoEmotes {
	private DuoEmotes() {}

	public record Duo(String id, String name, net.minecraft.item.Item icon, int hitMs) {}

	public static final Duo[] ALL = {
			new Duo("duo_highfive", "High five", Items.SLIME_BALL, 700),
			new Duo("duo_hug", "Hug", Items.PINK_TULIP, 900),
			new Duo("duo_handshake", "Handshake", Items.LEAD, 600),
			new Duo("duo_fistbump", "Fist bump", Items.IRON_INGOT, 650),
			new Duo("duo_dance", "Dance together", Items.MUSIC_DISC_CAT, -1),
			new Duo("duo_bow", "Bow to each other", Items.GOLDEN_HELMET, -1),
	};

	public static Duo find(String id) {
		for (Duo d : ALL) if (d.id.equals(id)) return d;
		return null;
	}

	/** How close you have to be: hands-touching ones need you right next to each other. */
	public static double reach(Duo d) { return d.hitMs > 0 ? 3.0 : 6.0; }

	/** The teammate you're looking at (or the closest one) within 5 blocks. */
	public static PlayerEntity partner() { return partner(5); }

	public static PlayerEntity partner(double max) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null || mc.world == null) return null;
		TeamStore ts = TeamStore.get();
		PlayerEntity best = null;
		double bestScore = 1e9;
		Vec3d look = mc.player.getRotationVec(1);
		for (PlayerEntity p : mc.world.getPlayers()) {
			if (p == mc.player || ts.mateByUuid(p.getUuidAsString().replace("-", "")) == null && ts.mateByUuid(p.getUuidAsString()) == null) continue;
			double d = p.distanceTo(mc.player);
			if (d > max) continue;
			Vec3d to = p.getEyePos().subtract(mc.player.getEyePos()).normalize();
			double score = d - to.dotProduct(look) * 3;
			if (score < bestScore) { bestScore = score; best = p; }
		}
		return best;
	}

	/** Ask the teammate next to you. */
	public static void ask(Duo d) {
		TeamStore ts = TeamStore.get();
		PlayerEntity p = partner(reach(d));
		if (p == null) { ts.notice("Stand next to a teammate (within " + (int) reach(d) + " blocks) for " + d.name.toLowerCase()); return; }
		JsonObject m = new JsonObject();
		m.addProperty("id", d.id);
		m.addProperty("to", p.getUuidAsString().replace("-", ""));
		ts.sendEvent("duo", m);
		ts.notice("Asked " + p.getName().getString() + ": " + d.name);
	}

	/** Pending start: both players begin when the "go" arrives. */
	private static final List<Object[]> SPARKS = new ArrayList<>();

	static void received(JsonObject m, String from, String name, boolean mine) {
		TeamStore ts = TeamStore.get();
		String kind = Wire.str(m, "kind", "");
		Duo d = find(Wire.str(m, "id", ""));
		if (d == null) return;
		String me = ts.myUuid();
		if (kind.equals("duo")) {
			if (mine || !me.equals(Wire.str(m, "to", ""))) return;
			// only when they're really standing next to me (not from across the map)
			PlayerEntity asker = near(from, reach(d) + 1);
			if (asker == null) return;
			ts.ask(name + " wants to " + d.name.toLowerCase(), "You both do it at the same time.", "minecraft:player_head", "Let's go", "No", () -> {
				JsonObject g = new JsonObject();
				g.addProperty("id", d.id);
				g.addProperty("a", from);
				g.addProperty("b", me);
				ts.sendEvent("duo_go", g);
			}, null);
		} else if (kind.equals("duo_go")) {
			String a = Wire.str(m, "a", ""), b = Wire.str(m, "b", "");
			if (!me.equals(a) && !me.equals(b)) return;
			String other = me.equals(a) ? b : a;
			MinecraftClient mc = MinecraftClient.getInstance();
			if (mc.player == null || mc.world == null) return;
			PlayerEntity op = near(other, reach(d) + 1.5);
			if (op == null) { ts.notice("Too far apart for " + d.name.toLowerCase() + ". Stand next to each other."); return; }
			// face each other, then go
			Vec3d to = op.getEntityPos().subtract(mc.player.getEntityPos());
			float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
			mc.player.setYaw(yaw);
			mc.player.setBodyYaw(yaw);
			mc.player.setHeadYaw(yaw);
			Cosmetics.playEmote(d.id);
			if (d.hitMs > 0 && me.equals(a)) {
				Vec3d mid = mc.player.getEyePos().add(op.getEyePos()).multiply(0.5).add(0, -0.2, 0);
				SPARKS.add(new Object[]{System.currentTimeMillis() + d.hitMs, mid, d.id});
			}
		}
	}

	/** That teammate, if they're in my world and within this many blocks. */
	private static PlayerEntity near(String uuid, double max) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null || mc.world == null) return null;
		for (PlayerEntity p : mc.world.getPlayers())
			if (p != mc.player && p.getUuidAsString().replace("-", "").equals(uuid) && p.distanceTo(mc.player) <= max) return p;
		return null;
	}

	/** The moment hands meet: a little burst (shown on both screens since both see it). */
	public static void tick(MinecraftClient mc) {
		long now = System.currentTimeMillis();
		SPARKS.removeIf(s -> {
			if (now < (Long) s[0]) return false;
			Vec3d at = (Vec3d) s[1];
			boolean hug = "duo_hug".equals(s[2]);
			for (int i = 0; i < 14; i++) {
				double a = Math.random() * Math.PI * 2, sp = 0.04 + Math.random() * 0.06;
				SoftFx.add(hug ? SoftFx.HEART : SoftFx.STAR, at.x, at.y, at.z).vel(Math.cos(a) * sp, 0.03 + Math.random() * 0.05, Math.sin(a) * sp)
						.size(0.12f, 0.02f).life(0.8f).col(hug ? 0xFF6A9A : 0xFFF0A0).grav(0.002f);
			}
			if (mc.world != null) mc.world.playSoundClient(at.x, at.y, at.z, hug ? net.minecraft.sound.SoundEvents.ENTITY_CAT_PURR : net.minecraft.sound.SoundEvents.ENTITY_PLAYER_ATTACK_WEAK,
					net.minecraft.sound.SoundCategory.PLAYERS, 0.8f, 1.4f, false);
			return true;
		});
	}
}
