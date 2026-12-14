package dev.defynex.purgatory;

import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.registry.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.WorldSavePath;
import net.minecraft.world.GameMode;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Everything Purgatory remembers between restarts, saved in world/purgatory.dat. */
public final class State {
	public boolean closed = false;
	public String winner = "", winnerName = "";
	public boolean weaponGiven = false;
	public NbtElement weapon = null;
	/** Where the ferry waits on your lake, and the route it rows to the cave (last point = inside the cave). */
	public boolean restSet = false;
	public double restX, restY, restZ;
	public float restYaw;
	public final java.util.List<double[]> route = new java.util.ArrayList<>();
	/** Items and game mode of players currently inside, keyed by uuid. */
	public final Map<UUID, NbtCompound> held = new HashMap<>();

	private static State current = new State();

	public static State get() { return current; }

	private static Path file(MinecraftServer server) {
		return server.getSavePath(WorldSavePath.ROOT).resolve("purgatory.dat");
	}

	public static void load(MinecraftServer server) {
		current = new State();
		Path f = file(server);
		if (!Files.exists(f)) return;
		try {
			NbtCompound n = NbtIo.readCompressed(f, NbtSizeTracker.ofUnlimitedBytes());
			State s = current;
			s.closed = n.getBoolean("closed", false);
			s.winner = n.getString("winner", "");
			s.winnerName = n.getString("winnerName", "");
			s.weaponGiven = n.getBoolean("weaponGiven", false);
			s.weapon = n.get("weapon");
			s.restSet = n.getBoolean("restSet", false);
			s.restX = n.getDouble("restX", 0);
			s.restY = n.getDouble("restY", 0);
			s.restZ = n.getDouble("restZ", 0);
			s.restYaw = n.getFloat("restYaw", 0);
			for (NbtElement el : n.getListOrEmpty("route")) {
				if (el instanceof NbtCompound c) s.route.add(new double[]{c.getDouble("x", 0), c.getDouble("y", 0), c.getDouble("z", 0)});
			}
			NbtCompound h = n.getCompoundOrEmpty("held");
			for (String k : h.getKeys()) s.held.put(UUID.fromString(k), h.getCompoundOrEmpty(k));
		} catch (Exception e) {
			Purgatory.LOGGER.error("Could not read purgatory.dat", e);
		}
	}

	public static void save(MinecraftServer server) {
		State s = current;
		NbtCompound n = new NbtCompound();
		n.putBoolean("closed", s.closed);
		n.putString("winner", s.winner);
		n.putString("winnerName", s.winnerName);
		n.putBoolean("weaponGiven", s.weaponGiven);
		if (s.weapon != null) n.put("weapon", s.weapon);
		n.putBoolean("restSet", s.restSet);
		n.putDouble("restX", s.restX);
		n.putDouble("restY", s.restY);
		n.putDouble("restZ", s.restZ);
		n.putFloat("restYaw", s.restYaw);
		NbtList route = new NbtList();
		for (double[] r : s.route) {
			NbtCompound c = new NbtCompound();
			c.putDouble("x", r[0]);
			c.putDouble("y", r[1]);
			c.putDouble("z", r[2]);
			route.add(c);
		}
		n.put("route", route);
		NbtCompound h = new NbtCompound();
		s.held.forEach((k, v) -> h.put(k.toString(), v));
		n.put("held", h);
		try {
			NbtIo.writeCompressed(n, file(server));
		} catch (Exception e) {
			Purgatory.LOGGER.error("Could not save purgatory.dat", e);
		}
	}

	// ------------------------------------------------------------------ items

	static RegistryOps<NbtElement> ops(MinecraftServer server) {
		return server.getRegistryManager().getOps(NbtOps.INSTANCE);
	}

	public static NbtElement encode(MinecraftServer server, ItemStack stack) {
		return ItemStack.CODEC.encodeStart(ops(server), stack).result().orElse(null);
	}

	public static ItemStack decode(MinecraftServer server, NbtElement nbt) {
		if (nbt == null) return ItemStack.EMPTY;
		return ItemStack.CODEC.parse(ops(server), nbt).result().orElse(ItemStack.EMPTY);
	}

	/** Takes the player's items and game mode into safekeeping. */
	public void hold(ServerPlayerEntity p) {
		if (held.containsKey(p.getUuid())) return;
		MinecraftServer server = p.getEntityWorld().getServer();
		PlayerInventory inv = p.getInventory();
		NbtCompound c = new NbtCompound();
		NbtList items = new NbtList();
		for (int i = 0; i < inv.size(); i++) {
			ItemStack st = inv.getStack(i);
			if (st.isEmpty()) continue;
			NbtElement e = encode(server, st);
			if (e == null) continue;
			NbtCompound slot = new NbtCompound();
			slot.putInt("slot", i);
			slot.put("item", e);
			items.add(slot);
		}
		c.put("items", items);
		c.putString("mode", p.getGameMode().name());
		c.putInt("xp", p.totalExperience);
		held.put(p.getUuid(), c);
		inv.clear();
		save(server);
	}

	/** Gives everything back. */
	public void giveBack(ServerPlayerEntity p) {
		NbtCompound c = held.remove(p.getUuid());
		MinecraftServer server = p.getEntityWorld().getServer();
		PlayerInventory inv = p.getInventory();
		inv.clear();
		if (c == null) return;
		for (NbtElement el : c.getListOrEmpty("items")) {
			if (!(el instanceof NbtCompound slot)) continue;
			int i = slot.getInt("slot", -1);
			ItemStack st = decode(server, slot.get("item"));
			if (i >= 0 && i < inv.size()) inv.setStack(i, st);
			else p.getInventory().insertStack(st);
		}
		try {
			p.changeGameMode(GameMode.valueOf(c.getString("mode", "SURVIVAL")));
		} catch (IllegalArgumentException e) {
			p.changeGameMode(GameMode.SURVIVAL);
		}
		save(server);
	}
}
