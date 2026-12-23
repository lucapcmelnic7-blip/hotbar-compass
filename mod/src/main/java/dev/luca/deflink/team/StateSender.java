package dev.luca.deflink.team;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.luca.deflink.compass.CompassHud;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.net.Wire;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.text.TextContent;
import net.minecraft.text.TranslatableTextContent;

import java.util.List;
import java.util.Map;

/** Sends our own live info to the team, a few times a second, minus what we hide. */
public final class StateSender {
	private StateSender() {}

	private static int tick;
	private static String lastSent = "";
	private static long lastSentAt, lastInvAt;
	private static String lastInv = "";
	private static long lastFullInv;
	private static boolean wasDead;
	private static JsonObject lastDropSummary = new JsonObject();

	private static long lastOwnDeath;

	/** I died: tell the team once (the tick check and the death message can both see it). */
	static void ownDeath(ClientPlayerEntity p) {
		long now = System.currentTimeMillis();
		if (now - lastOwnDeath < 4000) return;
		lastOwnDeath = now;
		Events.onOwnDeath(p, lastDropSummary);
	}

	public static void tick() {
		MinecraftClient mc = MinecraftClient.getInstance();
		ClientPlayerEntity p = mc.player;
		if (p == null || !TeamClient.get().isOnline()) return;
		boolean dead = p.isDead() || p.getHealth() <= 0;
		if (!dead) lastDropSummary = dropSummary(p);
		if (dead && !wasDead) ownDeath(p);
		wasDead = dead;
		if (++tick % 5 != 0) return;
		long now = System.currentTimeMillis();
		boolean withInv = now - lastInvAt > 1000;
		Config cfg = Config.get();
		if (cfg.hideFrom.isEmpty()) {
			JsonObject s = build(p, mc, cfg, null, withInv);
			String key = s.toString();
			if (!key.equals(lastSent) || now - lastSentAt > 2000) {
				lastSent = key;
				lastSentAt = now;
				if (withInv) lastInvAt = now;
				TeamClient.get().send(s);
			}
		} else if (now - lastSentAt > 240) { // per-teammate privacy: one message each
			lastSentAt = now;
			if (withInv) lastInvAt = now;
			for (String uuid : TeamStore.get().members.keySet()) {
				if (uuid.equals(TeamStore.get().myUuid())) continue;
				JsonObject s = build(p, mc, cfg, cfg.hideFrom.get(uuid), withInv);
				s.addProperty("to", uuid);
				TeamClient.get().send(s);
			}
		}
	}

	private static JsonObject build(ClientPlayerEntity p, MinecraftClient mc, Config cfg, List<String> extraHidden, boolean withInv) {
		JsonObject s = Wire.msg("state");
		JsonArray hidden = new JsonArray();
		boolean health = cfg.shareHealth && !has(extraHidden, "health");
		boolean armor = cfg.shareArmor && !has(extraHidden, "armor");
		boolean fx = cfg.shareEffects && !has(extraHidden, "effects");
		boolean counters = cfg.shareCounters && !has(extraHidden, "counters");
		boolean inv = cfg.shareInventory && !has(extraHidden, "inventory");
		boolean coords = cfg.shareCoords && !has(extraHidden, "coords");
		boolean distance = cfg.shareDistance && !has(extraHidden, "distance");
		boolean server = cfg.shareServer && !has(extraHidden, "server");
		boolean dim = cfg.shareDimension && !has(extraHidden, "dimension");

		if (health) {
			s.addProperty("hp", round(p.getHealth()));
			s.addProperty("max", round(p.getMaxHealth()));
			if (p.getAbsorptionAmount() > 0) s.addProperty("abs", round(p.getAbsorptionAmount()));
			s.addProperty("food", p.getHungerManager().getFoodLevel());
		} else hidden.add("health");
		if (p.isDead() || p.getHealth() <= 0) s.addProperty("dead", true);
		if (armor) {
			JsonArray a = new JsonArray();
			a.add(MateState.json(p.getEquippedStack(EquipmentSlot.HEAD)));
			a.add(MateState.json(p.getEquippedStack(EquipmentSlot.CHEST)));
			a.add(MateState.json(p.getEquippedStack(EquipmentSlot.LEGS)));
			a.add(MateState.json(p.getEquippedStack(EquipmentSlot.FEET)));
			s.add("armor", a);
			s.add("off", MateState.json(p.getOffHandStack()));
			s.add("hand", MateState.json(p.getMainHandStack()));
			// which hotbar slot is held, and the hotbar itself (small; the full inventory only goes out once a second)
			PlayerInventory hb = p.getInventory();
			JsonArray bar = new JsonArray();
			for (int i = 0; i < 9; i++) {
				if (hb.getStack(i) == p.getMainHandStack()) s.addProperty("sel", i);
				bar.add(MateState.json(hb.getStack(i)));
			}
			if (inv) s.add("bar", bar);
		} else hidden.add("armor");
		if (fx) {
			JsonArray arr = new JsonArray();
			for (StatusEffectInstance e : p.getStatusEffects()) {
				JsonObject o = new JsonObject();
				o.addProperty("i", String.valueOf(Registries.STATUS_EFFECT.getId(e.getEffectType().value())));
				if (e.getAmplifier() > 0) o.addProperty("a", e.getAmplifier());
				o.addProperty("d", e.isInfinite() ? -1 : e.getDuration());
				arr.add(o);
			}
			s.add("fx", arr);
		} else hidden.add("effects");
		if (counters) {
			JsonObject c = new JsonObject();
			c.addProperty("totem", CompassHud.countItem(p, Items.TOTEM_OF_UNDYING));
			c.addProperty("cart", CompassHud.countItem(p, Items.TNT_MINECART));
			c.addProperty("pearl", CompassHud.countItem(p, Items.ENDER_PEARL));
			c.addProperty("gapple", CompassHud.countItem(p, Items.GOLDEN_APPLE) + CompassHud.countItem(p, Items.ENCHANTED_GOLDEN_APPLE));
			c.addProperty("crystal", CompassHud.countItem(p, Items.END_CRYSTAL));
			s.add("cnt", c);
		} else hidden.add("counters");
		if (inv) {
			if (withInv) {
				JsonArray arr = new JsonArray();
				PlayerInventory pi = p.getInventory();
				for (int i = 0; i < 36; i++) arr.add(MateState.json(pi.getStack(i)));
				// the whole inventory only goes out when it changed (and now and then, for people who just joined)
				String key = arr.toString();
				long now = System.currentTimeMillis();
				if (!key.equals(lastInv) || now - lastFullInv > 8000 || !Config.get().hideFrom.isEmpty()) { lastInv = key; lastFullInv = now; s.add("inv", arr); }
			}
		} else hidden.add("inventory");
		if (distance || coords) {
			JsonArray pos = new JsonArray();
			pos.add(round1(p.getX()));
			pos.add(round1(p.getY()));
			pos.add(round1(p.getZ()));
			s.add("pos", pos);
			s.addProperty("yaw", (int) p.getYaw());
			if (!coords) hidden.add("coords");
		} else {
			hidden.add("coords");
			hidden.add("distance");
		}
		if (dim && mc.world != null) s.addProperty("dim", mc.world.getRegistryKey().getValue().toString());
		else hidden.add("dimension");
		if (server) s.addProperty("srv", currentServer(mc));
		else hidden.add("server");
		s.add("hidden", hidden);
		s.addProperty("popAt", Events.lastSelfPop);
		int ms = dev.luca.deflink.hud.Pings.mine();
		if (ms > 0) s.addProperty("ms", ms / 5 * 5); // steps of 5, so it isn't new every time
		if (!Status.shown().isEmpty()) s.addProperty("st", Status.shown());
		// tells teammates they can open my screen any time (Settings > Privacy)
		if (dev.luca.deflink.config.Config.get().shareScreenNoAsk || dev.luca.deflink.config.Config.get().controlNoAsk) s.addProperty("watch", true);
		return s;
	}

	public static String currentServer(MinecraftClient mc) {
		ServerInfo info = mc.getCurrentServerEntry();
		if (info != null) return info.address;
		if (mc.isInSingleplayer()) return "Singleplayer";
		return "";
	}

	private static boolean has(List<String> l, String k) {
		return l != null && l.contains(k);
	}

	private static double round(float f) { return Math.round(f * 10) / 10.0; }
	private static double round1(double d) { return Math.round(d * 10) / 10.0; }

	private static JsonObject dropSummary(ClientPlayerEntity p) {
		JsonObject o = new JsonObject();
		o.addProperty("minecraft:totem_of_undying", CompassHud.countItem(p, Items.TOTEM_OF_UNDYING));
		o.addProperty("minecraft:end_crystal", CompassHud.countItem(p, Items.END_CRYSTAL));
		o.addProperty("minecraft:ender_pearl", CompassHud.countItem(p, Items.ENDER_PEARL));
		o.addProperty("minecraft:golden_apple", CompassHud.countItem(p, Items.GOLDEN_APPLE));
		o.addProperty("minecraft:tnt_minecart", CompassHud.countItem(p, Items.TNT_MINECART));
		o.addProperty("minecraft:experience_bottle", CompassHud.countItem(p, Items.EXPERIENCE_BOTTLE));
		for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
			ItemStack st = p.getEquippedStack(slot);
			if (!st.isEmpty()) o.addProperty(Registries.ITEM.getId(st.getItem()).toString(), 1);
		}
		o.entrySet().removeIf(e -> e.getValue().getAsInt() <= 0);
		return o;
	}

	/** Chat death messages: count our kills ("X was slain by <us>"). */
	private static final java.util.regex.Pattern DEATH_WORDS = java.util.regex.Pattern.compile(
			"(?i)\\b(died|fell|drowned|burned|blew up|eliminated|slain|killed|perished|was shot|was destroyed)\\b");

	public static void onGameMessage(Text message) {
		TextContent c = message.getContent();
		String me = TeamStore.get().myName();
		if (!(c instanceof TranslatableTextContent tc0) || !tc0.getKey().startsWith("death.")) {
			// PvP servers write their own death lines ("Defynex was slain by X", "X killed Defynex"): end my streak on those
			String txt = message.getString();
			if (!me.isEmpty() && txt.length() < 200 && txt.contains(me) && !txt.contains(":") && !txt.contains("»")) {
				String low = txt.toLowerCase(java.util.Locale.ROOT), m = me.toLowerCase(java.util.Locale.ROOT);
				boolean byMe = low.contains("by " + m) || low.matches(".*\\b" + java.util.regex.Pattern.quote(m) + "\\b\\s+(killed|slew|eliminated|destroyed|shot)\\b.*");
				boolean meDied = low.matches(".*\\b(killed|slain|slew|eliminated|destroyed|shot)\\s+(by\\s+)?\\w*\\s*" + java.util.regex.Pattern.quote(m) + "\\b.*")
						|| (low.startsWith(m) && DEATH_WORDS.matcher(low.substring(m.length())).find());
				if (meDied && !byMe) Streaks.died();
			}
			return;
		}
		TranslatableTextContent tc = tc0;
		Object[] args = tc.getArgs();
		if (args.length < 1) return;
		if (args[0] instanceof Text v0 && v0.getString().equals(me)) {
			// any vanilla death line about me (catches instant respawn, where the game never shows me dead)
			Streaks.died();
			String by = args.length > 1 && args[1] instanceof Text t ? t.getString() : "";
			Deaths.message(tc.getKey(), !by.isEmpty() && !by.equals(me) && MinecraftClient.getInstance().getNetworkHandler() != null
					&& MinecraftClient.getInstance().getNetworkHandler().getPlayerListEntry(by) != null);
			ClientPlayerEntity p = MinecraftClient.getInstance().player;
			if (p != null && TeamClient.get().isOnline()) ownDeath(p);
		}
		if (args.length < 2) return;
		String killer = args[1] instanceof Text t ? t.getString() : String.valueOf(args[1]);
		String victim = args[0] instanceof Text t ? t.getString() : String.valueOf(args[0]);
		TeamStore ts = TeamStore.get();
		// kill feed: anything involving the team; I report my own kills and deaths to teammates elsewhere
		if (killer.equals(me) || victim.equals(me)) Events.kill(killer, victim);
		else if (ts.isMateName(killer) || ts.isMateName(victim)) ts.addKill(killer, victim);
		if (!victim.equals(me)) dev.luca.deflink.pvp.Fights.killed(victim);
		if (killer.equals(me) && !victim.equals(me)) {
			dev.luca.deflink.pvp.Fights.killed(victim);
			dev.luca.deflink.cosmetics.KillEffects.onMyKill(victim);
			Events.stat("kills");
			Map<String, Config.Mark> marks = Config.get().marks;
			Config.Mark m = marks.get(Config.key(victim));
			if (m != null) TeamStore.get().notice("You killed " + victim);
		}
	}
}
