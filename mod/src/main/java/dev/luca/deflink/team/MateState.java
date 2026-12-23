package dev.luca.deflink.team;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.luca.deflink.net.Wire;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The latest live info a teammate shared. Fields are null/empty when they hide it. */
public final class MateState {
	public final String uuid;
	public String name = "";
	public long receivedAt;
	public boolean offline;

	public float hp = 20, maxHp = 20, absorption;
	public int food = 20;
	public boolean dead;
	/** What they say they are doing ("Building"), or "". */
	public String status = "";
	/** Their ping to the server they play on, or -1. */
	public int ping = -1;
	public final ItemStack[] armor = new ItemStack[]{ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY}; // head..feet
	public ItemStack offhand = ItemStack.EMPTY;
	public ItemStack hand = ItemStack.EMPTY;
	public int selected = -1;
	/** Their last real totem pop (their clock), -1 = their Deflink doesn't say. */
	public long popAt = -1;
	public List<ItemStack> hotbar; // 9 slots, null if hidden
	public final List<Effect> effects = new ArrayList<>();
	public int totems = -1, carts = -1, pearls = -1, gapples = -1, crystals = -1;
	public List<ItemStack> inventory; // 36 slots, hotbar = 0..8; null if hidden
	public Vec3d pos, prevPos;
	public long posTime;
	public float yaw;
	public String dim = "", server = "";
	public boolean showCoords = true;
	/** They let the team watch their screen any time, without a call or a question. */
	public boolean watchAnytime;
	public final Set<String> hidden = new HashSet<>();
	/** When they last lost health, for a red flash on their frame. */
	public long hurtAt;

	public static final class Effect {
		public String id;
		public int amp, dur;
	}

	public MateState(String uuid) { this.uuid = uuid; }

	void update(JsonObject m) {
		receivedAt = System.currentTimeMillis();
		offline = false;
		hidden.clear();
		if (m.has("hidden")) for (JsonElement e : m.getAsJsonArray("hidden")) hidden.add(e.getAsString());
		if (m.has("hp")) {
			float before = hp + absorption;
			hp = (float) Math.max(0, Wire.dbl(m, "hp", 20));
			maxHp = (float) Math.max(1, Wire.dbl(m, "max", 20));
			absorption = (float) Math.max(0, Wire.dbl(m, "abs", 0));
			food = Wire.num(m, "food", 20);
			if (hp + absorption < before - 0.5f) hurtAt = receivedAt;
		}
		dead = Wire.bool(m, "dead");
		ping = Math.max(-1, Math.min(9999, Wire.num(m, "ms", -1)));
		status = Status.clean(Wire.str(m, "st", ""));
		if (m.has("armor")) {
			JsonArray a = m.getAsJsonArray("armor");
			for (int i = 0; i < 4 && i < a.size(); i++) armor[i] = stack(a.get(i));
			offhand = m.has("off") ? stack(m.get("off")) : ItemStack.EMPTY;
		}
		effects.clear();
		if (m.has("fx")) {
			for (JsonElement e : m.getAsJsonArray("fx")) {
				JsonObject o = e.getAsJsonObject();
				Effect ef = new Effect();
				ef.id = Wire.str(o, "i", "");
				ef.amp = Wire.num(o, "a", 0);
				ef.dur = Wire.num(o, "d", 0);
				effects.add(ef);
			}
		}
		if (m.has("cnt")) {
			JsonObject c = m.getAsJsonObject("cnt");
			totems = Wire.num(c, "totem", 0);
			carts = Wire.num(c, "cart", 0);
			pearls = Wire.num(c, "pearl", 0);
			gapples = Wire.num(c, "gapple", 0);
			crystals = Wire.num(c, "crystal", 0);
		} else {
			totems = carts = pearls = gapples = crystals = -1;
		}
		popAt = m.has("popAt") ? Wire.lng(m, "popAt", -1) : -1;
		hand = m.has("hand") ? stack(m.get("hand")) : ItemStack.EMPTY;
		selected = m.has("sel") ? Math.max(-1, Math.min(8, Wire.num(m, "sel", -1))) : -1;
		if (m.has("bar")) {
			List<ItemStack> bar = new ArrayList<>(9);
			for (JsonElement e : m.getAsJsonArray("bar")) if (bar.size() < 9) bar.add(stack(e));
			while (bar.size() < 9) bar.add(ItemStack.EMPTY);
			hotbar = bar;
		} else if (hidden.contains("inventory")) {
			hotbar = null;
		}
		if (m.has("inv")) {
			List<ItemStack> inv = new ArrayList<>(36);
			for (JsonElement e : m.getAsJsonArray("inv")) if (inv.size() < 36) inv.add(stack(e));
			while (inv.size() < 36) inv.add(ItemStack.EMPTY);
			inventory = inv;
		} else if (hidden.contains("inventory")) {
			inventory = null;
		}
		if (m.has("pos")) {
			JsonArray p = m.getAsJsonArray("pos");
			Vec3d np = new Vec3d(p.get(0).getAsDouble(), p.get(1).getAsDouble(), p.get(2).getAsDouble());
			// start the glide from where they appear right now, so a late update doesn't snap them back
			Vec3d shown = smoothPos();
			prevPos = shown == null || shown.squaredDistanceTo(np) > 400 ? np : shown;
			pos = np;
			posTime = receivedAt;
			yaw = m.has("yaw") ? m.get("yaw").getAsFloat() : 0;
		} else {
			pos = prevPos = null;
		}
		showCoords = !hidden.contains("coords");
		watchAnytime = Wire.bool(m, "watch");
		dim = Wire.str(m, "dim", "");
		server = Wire.str(m, "srv", "");
	}

	/** Smoothly moving position between updates. */
	public Vec3d smoothPos() {
		if (pos == null) return null;
		if (prevPos == null) return pos;
		double t = Math.min(1.0, (System.currentTimeMillis() - posTime) / 250.0);
		return prevPos.lerp(pos, t);
	}

	public int lowestArmorPercent() {
		int low = 100;
		for (ItemStack s : armor) {
			if (s.isEmpty() || !s.isDamageable() || s.getMaxDamage() <= 0) continue;
			low = Math.min(low, (int) (100.0 * (s.getMaxDamage() - s.getDamage()) / s.getMaxDamage()));
		}
		return low;
	}

	public static ItemStack stack(JsonElement e) {
		if (e == null || e.isJsonNull() || !e.isJsonObject()) return ItemStack.EMPTY;
		JsonObject o = e.getAsJsonObject();
		String id = Wire.str(o, "i", "");
		if (id.isEmpty()) return ItemStack.EMPTY;
		Identifier ident = Identifier.tryParse(id);
		if (ident == null || !Registries.ITEM.containsId(ident)) return ItemStack.EMPTY;
		Item item = Registries.ITEM.get(ident);
		ItemStack s = new ItemStack(item, Math.max(1, Math.min(99, Wire.num(o, "c", 1))));
		int dmg = Wire.num(o, "d", 0);
		if (dmg > 0 && s.isDamageable()) s.setDamage(Math.min(dmg, Math.max(0, s.getMaxDamage() - 1)));
		// enchanted items shimmer like the real thing
		if (Wire.num(o, "g", 0) == 1) s.set(net.minecraft.component.DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
		return s;
	}

	public static JsonElement json(ItemStack s) {
		JsonObject o = new JsonObject();
		if (s == null || s.isEmpty()) return o;
		o.addProperty("i", Registries.ITEM.getId(s.getItem()).toString());
		if (s.getCount() > 1) o.addProperty("c", s.getCount());
		if (s.isDamageable() && s.getDamage() > 0) o.addProperty("d", s.getDamage());
		if (s.hasGlint()) o.addProperty("g", 1);
		return o;
	}
}
