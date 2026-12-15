package dev.defynex.worldsmith;

import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.WorldSavePath;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Per-player state that must survive crashes: return point, swapped inventories, test-mode snapshot. */
public final class PlayerData {
	// where to send them back to
	public String returnDim = "";
	public double rx, ry, rz;
	public float ryaw, rpitch;
	// what Worldsmith changed, so it can be undone exactly
	public String appliedDim = "";
	public boolean appliedRules = false;
	public String modeBefore = "";
	public boolean invSwapped = false;
	/** The rule settings that were applied (game mode + inventory), so live changes re-apply. */
	public String appliedKey = "";
	/** Stored inventories: "main" = their normal one, "dim:<id>" = their inventory inside a dimension. */
	public final Map<String, NbtList> inventories = new HashMap<>();
	/** Checkpoints per dimension: x, y, z, yaw. */
	public final Map<String, double[]> checkpoints = new HashMap<>();
	// builder test mode
	public boolean testing = false;
	public NbtList testInv = null;
	public String testMode = "", testDim = "";
	public double tx, ty, tz;
	public float tyaw, tpitch;

	private static final Map<UUID, PlayerData> cache = new HashMap<>();

	public static PlayerData of(ServerPlayerEntity p) {
		return cache.computeIfAbsent(p.getUuid(), u -> load(p.getEntityWorld().getServer(), u));
	}

	public static void forget(UUID u) { cache.remove(u); }

	private static Path file(MinecraftServer s, UUID u) {
		return s.getSavePath(WorldSavePath.ROOT).resolve("worldsmith").resolve("players").resolve(u + ".dat");
	}

	private static PlayerData load(MinecraftServer s, UUID u) {
		PlayerData d = new PlayerData();
		Path f = file(s, u);
		if (!Files.exists(f)) return d;
		try {
			NbtCompound n = NbtIo.readCompressed(f, NbtSizeTracker.ofUnlimitedBytes());
			d.returnDim = n.getString("returnDim", "");
			d.rx = n.getDouble("rx", 0); d.ry = n.getDouble("ry", 0); d.rz = n.getDouble("rz", 0);
			d.ryaw = n.getFloat("ryaw", 0); d.rpitch = n.getFloat("rpitch", 0);
			d.appliedDim = n.getString("appliedDim", "");
			d.appliedRules = n.getBoolean("appliedRules", false);
			d.modeBefore = n.getString("modeBefore", "");
			d.invSwapped = n.getBoolean("invSwapped", false);
			d.appliedKey = n.getString("appliedKey", "");
			NbtCompound inv = n.getCompoundOrEmpty("inventories");
			for (String k : inv.getKeys()) d.inventories.put(k, inv.getListOrEmpty(k));
			NbtCompound cps = n.getCompoundOrEmpty("checkpoints");
			for (String k : cps.getKeys()) {
				NbtCompound c = cps.getCompoundOrEmpty(k);
				d.checkpoints.put(k, new double[]{c.getDouble("x", 0), c.getDouble("y", 0), c.getDouble("z", 0), c.getDouble("yaw", 0)});
			}
			d.testing = n.getBoolean("testing", false);
			if (n.contains("testInv")) d.testInv = n.getListOrEmpty("testInv");
			d.testMode = n.getString("testMode", "");
			d.testDim = n.getString("testDim", "");
			d.tx = n.getDouble("tx", 0); d.ty = n.getDouble("ty", 0); d.tz = n.getDouble("tz", 0);
			d.tyaw = n.getFloat("tyaw", 0); d.tpitch = n.getFloat("tpitch", 0);
		} catch (Exception e) {
			Worldsmith.LOGGER.error("Could not read Worldsmith data for {}", u, e);
		}
		return d;
	}

	public void save(ServerPlayerEntity p) {
		NbtCompound n = new NbtCompound();
		n.putString("returnDim", returnDim);
		n.putDouble("rx", rx); n.putDouble("ry", ry); n.putDouble("rz", rz);
		n.putFloat("ryaw", ryaw); n.putFloat("rpitch", rpitch);
		n.putString("appliedDim", appliedDim);
		n.putBoolean("appliedRules", appliedRules);
		n.putString("modeBefore", modeBefore);
		n.putBoolean("invSwapped", invSwapped);
		n.putString("appliedKey", appliedKey);
		NbtCompound inv = new NbtCompound();
		inventories.forEach(inv::put);
		n.put("inventories", inv);
		NbtCompound cps = new NbtCompound();
		checkpoints.forEach((k, v) -> {
			NbtCompound c = new NbtCompound();
			c.putDouble("x", v[0]); c.putDouble("y", v[1]); c.putDouble("z", v[2]); c.putDouble("yaw", v[3]);
			cps.put(k, c);
		});
		n.put("checkpoints", cps);
		n.putBoolean("testing", testing);
		if (testInv != null) n.put("testInv", testInv);
		n.putString("testMode", testMode);
		n.putString("testDim", testDim);
		n.putDouble("tx", tx); n.putDouble("ty", ty); n.putDouble("tz", tz);
		n.putFloat("tyaw", tyaw); n.putFloat("tpitch", tpitch);
		try {
			Path f = file(p.getEntityWorld().getServer(), p.getUuid());
			Files.createDirectories(f.getParent());
			Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
			NbtIo.writeCompressed(n, tmp);
			Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
		} catch (Exception e) {
			Worldsmith.LOGGER.error("Could not save Worldsmith data for {}", p.getName().getString(), e);
		}
	}

	// ------------------------------------------------------------------ inventories

	private static RegistryOps<NbtElement> ops(ServerPlayerEntity p) {
		return p.getEntityWorld().getServer().getRegistryManager().getOps(NbtOps.INSTANCE);
	}

	public static NbtList saveInventory(ServerPlayerEntity p) {
		PlayerInventory inv = p.getInventory();
		NbtList list = new NbtList();
		RegistryOps<NbtElement> ops = ops(p);
		for (int i = 0; i < inv.size(); i++) {
			ItemStack st = inv.getStack(i);
			if (st.isEmpty()) continue;
			NbtElement e = ItemStack.CODEC.encodeStart(ops, st).result().orElse(null);
			if (e == null) continue;
			NbtCompound slot = new NbtCompound();
			slot.putInt("slot", i);
			slot.put("item", e);
			list.add(slot);
		}
		return list;
	}

	public static void loadInventory(ServerPlayerEntity p, NbtList list) {
		PlayerInventory inv = p.getInventory();
		inv.clear();
		if (list == null) return;
		RegistryOps<NbtElement> ops = ops(p);
		for (NbtElement el : list) {
			if (!(el instanceof NbtCompound slot)) continue;
			int i = slot.getInt("slot", -1);
			ItemStack st = ItemStack.CODEC.parse(ops, slot.get("item")).result().orElse(ItemStack.EMPTY);
			if (st.isEmpty()) continue;
			if (i >= 0 && i < inv.size()) inv.setStack(i, st);
			else inv.insertStack(st);
		}
		p.playerScreenHandler.sendContentUpdates();
	}
}
