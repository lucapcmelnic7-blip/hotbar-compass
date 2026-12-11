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
	private static Map<String, Integer> last;
	private static final Map<String, String> sentSig = new LinkedHashMap<>();

	public static void tick(MinecraftClient mc) {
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
				openPos = pos;
				openBlock = mc.world.getBlockState(pos).getBlock().getName().getString();
			}
			if (openPos == BlockPos.ORIGIN) return;
			Map<String, Integer> items = new LinkedHashMap<>();
			for (Slot s : hs.getScreenHandler().slots) {
				if (s.inventory == mc.player.getInventory()) continue;
				ItemStack st = s.getStack();
				if (st.isEmpty()) continue;
				items.merge(Registries.ITEM.getId(st.getItem()).toString(), st.getCount(), Integer::sum);
			}
			last = items;
			return;
		}
		// closed: share what was inside (only if it changed since we last shared it)
		if (openPos != null && openPos != BlockPos.ORIGIN && last != null) send(mc, openPos, openBlock, last);
		openPos = null;
		last = null;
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
			for (Map.Entry<String, Integer> e : items.entrySet()) { if (n++ >= 64) break; o.addProperty(e.getKey(), e.getValue()); }
			d.add("items", o);
		}
		TeamStore.get().sendEvent("stash", d);
	}
}
