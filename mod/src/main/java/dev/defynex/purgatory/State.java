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
	/** The skull cave: walking into this box (in this world) takes you in. */
	public String entranceWorld = "";
	public int[] entrance = null; // x1 y1 z1 x2 y2 z2, inclusive, sorted
	/** The skull's ground (built by /purgatory buildentrance): unbreakable. x1 y1 z1 x2 y2 z2, and its centre. */
	public String shrineWorld = "";
	public int[] shrine = null;
	public int[] shrineCentre = null;
	/** When the event opens (epoch millis); 0 = as soon as it isn't closed. */
	public long opensAt = 0;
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
			s.entranceWorld = n.getString("entranceWorld", "");
			int[] box = n.getIntArray("entrance").orElse(null);
			s.entrance = box != null && box.length == 6 ? box : null;
			s.opensAt = n.getLong("opensAt", 0L);
			s.shrineWorld = n.getString("shrineWorld", "");
			int[] sh = n.getIntArray("shrine").orElse(null);
			s.shrine = sh != null && sh.length == 6 ? sh : null;
			int[] sc = n.getIntArray("shrineCentre").orElse(null);
			s.shrineCentre = sc != null && sc.length == 3 ? sc : null;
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
		n.putString("entranceWorld", s.entranceWorld);
		if (s.entrance != null) n.putIntArray("entrance", s.entrance);
		n.putLong("opensAt", s.opensAt);
		n.putString("shrineWorld", s.shrineWorld);
		if (s.shrine != null) n.putIntArray("shrine", s.shrine);
		if (s.shrineCentre != null) n.putIntArray("shrineCentre", s.shrineCentre);
		NbtCompound h = new NbtCompound();
		s.held.forEach((k, v) -> h.put(k.toString(), v));
		n.put("held", h);
		try {
			NbtIo.writeCompressed(n, file(server));
		} catch (Exception e) {
			Purgatory.LOGGER.error("Could not save purgatory.dat", e);
		}
	}

	public boolean isOpen() {
		return !closed && entrance != null && System.currentTimeMillis() >= opensAt;
	}

	public boolean inShrine(String world, net.minecraft.util.math.BlockPos pos) {
		if (shrine == null || !world.equals(shrineWorld)) return false;
		int[] b = shrine;
		return pos.getX() >= b[0] && pos.getX() <= b[3] && pos.getY() >= b[1] && pos.getY() <= b[4] && pos.getZ() >= b[2] && pos.getZ() <= b[5];
	}

	public dev.defynex.purgatory.net.Net.Shrine shrinePacket() {
		return shrineCentre == null ? new dev.defynex.purgatory.net.Net.Shrine("", 0, 0, 0)
				: new dev.defynex.purgatory.net.Net.Shrine(shrineWorld, shrineCentre[0], shrineCentre[1], shrineCentre[2]);
	}

	public boolean inEntrance(ServerPlayerEntity p) {
		if (entrance == null || !p.getEntityWorld().getRegistryKey().getValue().toString().equals(entranceWorld)) return false;
		int[] b = entrance;
		double x = p.getX(), y = p.getY(), z = p.getZ();
		return x >= b[0] && x < b[3] + 1 && y >= b[1] && y < b[4] + 1 && z >= b[2] && z < b[5] + 1;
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
