package dev.luca.deflink.team;

import com.google.gson.JsonObject;
import dev.luca.deflink.config.Config;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.CreativeInventoryScreen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.screen.slot.Slot;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Team stash: when you look into a chest (barrel, shulker box...), what's inside is shared with the team,
 * so anyone can search "where are the diamonds?". Ender chests are personal and never shared.
 */
public final class StashTracker {
	private StashTracker() {}

	private static BlockPos openPos;
	private static String openBlock;
	private static Map<String, Integer> last, first;
	private static int emptyTicks;
	private static final Map<String, String> sentSig = new LinkedHashMap<>();

	/** Another team: tell it about chests again. */
	static void reset() { sentSig.clear(); }

	public static void tick(MinecraftClient mc) {
		loadOwn();
		if (!Config.get().shareStash || mc.player == null || mc.world == null) { openPos = null; return; }
		boolean container = mc.currentScreen instanceof HandledScreen<?> && !(mc.currentScreen instanceof InventoryScreen)
				&& !(mc.currentScreen instanceof CreativeInventoryScreen);
		if (container) {
			HandledScreen<?> hs = (HandledScreen<?>) mc.currentScreen;
			if (openPos == null) {
				HitResult hit = mc.crosshairTarget;
				if (!(hit instanceof BlockHitResult bh) || hit.getType() != HitResult.Type.BLOCK) { openPos = BlockPos.ORIGIN; return; }
				BlockPos pos = bh.getBlockPos();
				BlockEntity be = mc.world.getBlockEntity(pos);
				String id = Registries.BLOCK.getId(mc.world.getBlockState(pos).getBlock()).getPath();
				if (!(be instanceof Inventory) || id.contains("ender_chest")) { openPos = BlockPos.ORIGIN; return; }
				// both halves of a double chest are one chest (else its items would count twice)
				var st = mc.world.getBlockState(pos);
				if (st.getBlock() instanceof net.minecraft.block.ChestBlock && st.get(net.minecraft.block.ChestBlock.CHEST_TYPE) != net.minecraft.block.enums.ChestType.SINGLE) {
					BlockPos other = pos.offset(net.minecraft.block.ChestBlock.getFacing(st));
					if (other.compareTo(pos) < 0) pos = other;
				}
				openPos = pos;
				ChestFinder.opened(pos);
				first = null;
				openBlock = mc.world.getBlockState(pos).getBlock().getName().getString();
			}
			if (openPos == BlockPos.ORIGIN) return;
			Map<String, Integer> items = new LinkedHashMap<>();
			for (Slot s : hs.getScreenHandler().slots) {
				if (s.inventory == mc.player.getInventory()) continue;
				ItemStack st = s.getStack();
				add(items, st);
			}
			last = items;
			// the server sends the contents a moment after the window opens
			if (first == null) { if (!items.isEmpty() || ++emptyTicks > 10) first = items; } else emptyTicks = 0;
			return;
		}
		// closed: share what was inside (only if it changed since we last shared it)
		if (openPos != null && openPos != BlockPos.ORIGIN && last != null) {
			send(mc, openPos, openBlock, last);
			if (first != null) {
				int in = 0;
				for (Map.Entry<String, Integer> e : last.entrySet()) in += Math.max(0, e.getValue() - first.getOrDefault(e.getKey(), 0));
				Docs.count("deposited", in);
			}
		}
		first = null;
		emptyTicks = 0;
		openPos = null;
		last = null;
	}

	/** Chests I opened while not in a team. */
	private static final Map<String, JsonObject> OWN = new LinkedHashMap<>();
	private static boolean ownLoaded, ownDirty, ownShown;
	private static long ownSaved;

	private static java.nio.file.Path ownFile() { return Config.dataDir().resolve("chests.json"); }

	private static void loadOwn() {
		if (!ownLoaded) {
			ownLoaded = true;
			try {
				if (java.nio.file.Files.exists(ownFile())) for (var e : com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(ownFile())).getAsJsonObject().entrySet()) OWN.put(e.getKey(), e.getValue().getAsJsonObject());
			} catch (Exception e) { dev.luca.deflink.util.SafeFiles.quarantine(ownFile()); }
		}
		boolean alone = !TeamActions.inTeam();
		if (alone && !ownShown) OWN.forEach((k, v) -> TeamStore.get().readStash(k, v));
		ownShown = alone;
		if (ownDirty && System.currentTimeMillis() - ownSaved > 20_000) flush();
	}

	public static void flush() {
		if (!ownDirty) return;
		ownDirty = false;
		ownSaved = System.currentTimeMillis();
		JsonObject o = new JsonObject();
		OWN.forEach(o::add);
		try { dev.luca.deflink.util.SafeFiles.writeString(ownFile(), o.toString()); } catch (Exception ignored) {}
	}

	/** Counts a stack, and what's inside it if it's a shulker box or bundle. */
	static void add(Map<String, Integer> items, ItemStack st) {
		if (st.isEmpty()) return;
		items.merge(Registries.ITEM.getId(st.getItem()).toString(), st.getCount(), Integer::sum);
		var box = st.get(net.minecraft.component.DataComponentTypes.CONTAINER);
		if (box != null) for (ItemStack in : box.iterateNonEmpty()) items.merge(Registries.ITEM.getId(in.getItem()).toString(), in.getCount() * st.getCount(), Integer::sum);
		var bundle = st.get(net.minecraft.component.DataComponentTypes.BUNDLE_CONTENTS);
		if (bundle != null) for (ItemStack in : bundle.iterate()) items.merge(Registries.ITEM.getId(in.getItem()).toString(), in.getCount(), Integer::sum);
	}

	private static void send(MinecraftClient mc, BlockPos pos, String block, Map<String, Integer> items) {
		String srv = StateSender.currentServer(mc);
		String dim = mc.world.getRegistryKey().getValue().toString();
		String key = srv + "|" + dim + "|" + pos.getX() + "," + pos.getY() + "," + pos.getZ();
		String sig = items.toString();
		if (sig.equals(sentSig.get(key))) return;
		sentSig.put(key, sig);
		if (sentSig.size() > 500) sentSig.remove(sentSig.keySet().iterator().next());
		JsonObject d = new JsonObject();
		d.addProperty("x", pos.getX());
		d.addProperty("y", pos.getY());
		d.addProperty("z", pos.getZ());
		d.addProperty("dim", dim);
		d.addProperty("srv", srv);
		d.addProperty("block", block);
		if (items.isEmpty()) d.addProperty("remove", true);
		else {
			JsonObject o = new JsonObject();
			int n = 0;
			for (Map.Entry<String, Integer> e : items.entrySet()) { if (n++ >= 128) break; o.addProperty(e.getKey(), e.getValue()); }
			d.add("items", o);
		}
		// with a team the host keeps it; alone it stays on this PC
		if (TeamActions.inTeam()) { TeamStore.get().sendEvent("stash", d); return; }
		d.addProperty("time", System.currentTimeMillis());
		d.addProperty("by", TeamStore.get().myName());
		TeamStore.get().readStash(key, d);
		if (d.has("remove")) OWN.remove(key); else OWN.put(key, d);
		while (OWN.size() > 1000) OWN.remove(OWN.keySet().iterator().next());
		ownDirty = true;
	}
}
