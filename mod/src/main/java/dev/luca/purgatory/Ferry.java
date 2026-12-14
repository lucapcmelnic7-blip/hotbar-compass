package dev.luca.purgatory;

import dev.luca.purgatory.gen.Noise;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.DyedColorComponent;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.mob.SkeletonEntity;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;

import java.util.List;

/** The lake with the skull cave, and the Ferryman who rows there at night. */
public final class Ferry {
	private Ferry() {}

	public static final String TAG = "purgatory_ferry";
	private static SkeletonEntity ferryman;
	private static BoatEntity boat;
	private static boolean riding;
	private static long lastTalk;

	// ------------------------------------------------------------------ the lake

	/** The point boats float at, in the middle of the lake. */
	static Vec3d rest() {
		State s = State.get();
		return new Vec3d(s.lakeX + 0.5, s.lakeY - 0.45, s.lakeZ + 4.5);
	}

	/** Inside the skull's mouth. */
	static Vec3d mouth() {
		State s = State.get();
		return new Vec3d(s.lakeX + 0.5, s.lakeY - 0.45, s.lakeZ - 26.5);
	}

	/** Builds the lake once, somewhere 700–1100 blocks from the world origin. */
	public static void ensureLake(MinecraftServer server) {
		State st = State.get();
		if (st.lakeBuilt) return;
		ServerWorld w = server.getOverworld();
		long seed = w.getSeed();
		for (int attempt = 0; attempt < 16; attempt++) {
			double ang = Noise.hash(seed, 900 + attempt) * Math.PI * 2;
			double dist = 700 + Noise.hash(seed, 950 + attempt) * 400;
			int x = (int) (Math.cos(ang) * dist), z = (int) (Math.sin(ang) * dist);
			w.getChunk(x >> 4, z >> 4);
			int y = w.getTopY(Heightmap.Type.OCEAN_FLOOR, x, z);
			if (y >= 63 && y <= 100 || attempt == 15) {
				build(w, x, Math.max(63, Math.min(100, y)), z);
				return;
			}
		}
	}

	public static void build(ServerWorld w, int cx, int wl, int cz) {
		State st = State.get();
		Purgatory.LOGGER.info("Building the Ferryman's lake at {} {} {}", cx, wl, cz);
		for (int ccx = (cx - 40) >> 4; ccx <= (cx + 40) >> 4; ccx++)
			for (int ccz = (cz - 50) >> 4; ccz <= (cz + 30) >> 4; ccz++) w.getChunk(ccx, ccz);
		BlockPos.Mutable p = new BlockPos.Mutable();
		BlockState air = Blocks.AIR.getDefaultState(), water = Blocks.WATER.getDefaultState();
		long seed = w.getSeed();
		// lake bowl, flattened shore, cleared sky above
		for (int dx = -30; dx <= 30; dx++) {
			for (int dz = -24; dz <= 24; dz++) {
				double r = Math.sqrt((dx / 22.0) * (dx / 22.0) + (dz / 17.0) * (dz / 17.0));
				if (r > 1.45) continue;
				int x = cx + dx, z = cz + dz;
				for (int y = wl; y <= wl + 30; y++) w.setBlockState(p.set(x, y, z), air, 2);
				if (r <= 1.0) {
					int depth = 1 + (int) Math.round(6 * (1 - r * r));
					for (int y = wl - depth; y < wl; y++) w.setBlockState(p.set(x, y, z), water, 2);
					w.setBlockState(p.set(x, wl - depth - 1, z), (Noise.hash(seed, x, z) < 0.5 ? Blocks.MUD : Blocks.CLAY).getDefaultState(), 2);
				} else {
					w.setBlockState(p.set(x, wl - 1, z), (Noise.hash(seed, x, z) < 0.6 ? Blocks.COARSE_DIRT : Blocks.GRAVEL).getDefaultState(), 2);
					for (int y = wl - 4; y < wl - 1; y++) w.setBlockState(p.set(x, y, z), Blocks.DIRT.getDefaultState(), 2);
				}
			}
		}
		// the skull: a squashed sphere of bone and stone on the north shore
		int sx = cx, sy = wl + 7, sz = cz - 30;
		for (int dx = -13; dx <= 13; dx++)
			for (int dy = -9; dy <= 12; dy++)
				for (int dz = -12; dz <= 12; dz++) {
					double e = (dx / 12.5) * (dx / 12.5) + (dy / (dy < 0 ? 8.5 : 11.5)) * (dy / (dy < 0 ? 8.5 : 11.5)) + (dz / 11.5) * (dz / 11.5);
					if (e > 1) continue;
					double n = Noise.hash(seed, sx + dx * 13L + dy, sz + dz);
					BlockState b = n < 0.55 ? Blocks.BONE_BLOCK.getDefaultState() : n < 0.8 ? Blocks.CALCITE.getDefaultState() : n < 0.93 ? Blocks.DIORITE.getDefaultState() : Blocks.MOSSY_COBBLESTONE.getDefaultState();
					w.setBlockState(p.set(sx + dx, sy + dy, sz + dz), b, 2);
				}
		// eye sockets, dark and deep
		for (int side = -1; side <= 1; side += 2)
			for (int dx = -3; dx <= 3; dx++)
				for (int dy = -3; dy <= 3; dy++)
					for (int dz = 0; dz <= 6; dz++) {
						if (dx * dx + dy * dy * 1.3 > 9.5) continue;
						w.setBlockState(p.set(sx + side * 5 + dx, sy + 3 + dy, sz + 11 - dz), dz >= 5 ? Blocks.BLACK_CONCRETE.getDefaultState() : air, 2);
					}
		// nose
		for (int dy = 0; dy <= 2; dy++)
			for (int dx = -dy; dx <= dy; dx++)
				for (int dz = 0; dz <= 3; dz++) w.setBlockState(p.set(sx + dx, sy - 1 + (2 - dy), sz + 11 - dz), air, 2);
		// the mouth: a flooded tunnel into the skull, joined to the lake by a channel
		for (int dx = -3; dx <= 3; dx++) {
			for (int z = sz - 6; z <= cz - 14; z++) {
				for (int y = wl - 3; y <= wl + 3; y++) w.setBlockState(p.set(sx + dx, y, z), y < wl ? water : air, 2);
				w.setBlockState(p.set(sx + dx, wl - 4, z), Blocks.MUD.getDefaultState(), 2);
			}
			// teeth along the top of the mouth
			if ((dx & 1) == 0) w.setBlockState(p.set(sx + dx, wl + 3, sz + 11), Blocks.BONE_BLOCK.getDefaultState(), 2);
		}
		// back of the throat: pitch black
		for (int dx = -3; dx <= 3; dx++)
			for (int y = wl - 3; y <= wl + 3; y++) w.setBlockState(p.set(sx + dx, y, sz - 7), Blocks.BLACK_CONCRETE.getDefaultState(), 2);
		st.lakeBuilt = true;
		st.lakeX = cx;
		st.lakeY = wl;
		st.lakeZ = cz;
		State.save(w.getServer());
	}

	// ------------------------------------------------------------------ the ferryman

	static boolean night(ServerWorld w) {
		long t = w.getTimeOfDay() % 24000L;
		return t >= 12800 && t <= 23200;
	}

	public static void tick(MinecraftServer server) {
		State st = State.get();
		if (!st.lakeBuilt) return;
		ServerWorld w = server.getOverworld();
		if (riding) { ride(w); return; }
		if (server.getTicks() % 20 != 0) return;
		Vec3d rest = rest();
		boolean loaded = w.isChunkLoaded(BlockPos.ofFloored(rest));
		boolean present = ferryman != null && ferryman.isAlive() && !ferryman.isRemoved() && boat != null && !boat.isRemoved();
		boolean wanted = loaded && night(w) && !st.closed;
		if (!loaded) { ferryman = null; boat = null; return; }
		if (wanted && !present) spawn(w);
		if (!wanted && present) vanish(w);
		if (wanted && present && boat.squaredDistanceTo(rest) > 4) boat.refreshPositionAndAngles(rest.x, rest.y, rest.z, 180f, 0);
	}

	private static void spawn(ServerWorld w) {
		Vec3d rest = rest();
		// reuse or clean up any left over from before a restart
		List<Entity> old = w.getEntitiesByClass(Entity.class, new Box(rest, rest).expand(48), e -> e.getCommandTags().contains(TAG));
		for (Entity e : old) e.discard();
		boat = EntityType.DARK_OAK_BOAT.create(w, SpawnReason.EVENT);
		ferryman = EntityType.SKELETON.create(w, SpawnReason.EVENT);
		if (boat == null || ferryman == null) return;
		boat.refreshPositionAndAngles(rest.x, rest.y, rest.z, 180f, 0);
		boat.addCommandTag(TAG);
		ferryman.refreshPositionAndAngles(rest.x, rest.y, rest.z, 180f, 0);
		ferryman.addCommandTag(TAG);
		ferryman.setAiDisabled(true);
		ferryman.setSilent(true);
		ferryman.setInvulnerable(true);
		ferryman.setPersistent();
		ferryman.equipStack(EquipmentSlot.HEAD, dyed(Items.LEATHER_HELMET));
		ferryman.equipStack(EquipmentSlot.CHEST, dyed(Items.LEATHER_CHESTPLATE));
		ferryman.equipStack(EquipmentSlot.LEGS, dyed(Items.LEATHER_LEGGINGS));
		ferryman.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.SOUL_LANTERN));
		for (EquipmentSlot s : EquipmentSlot.values()) ferryman.setEquipmentDropChance(s, 0f);
		w.spawnEntity(boat);
		w.spawnEntity(ferryman);
		ferryman.startRiding(boat);
	}

	private static ItemStack dyed(net.minecraft.item.Item item) {
		ItemStack s = new ItemStack(item);
		s.set(DataComponentTypes.DYED_COLOR, new DyedColorComponent(0x16141A));
		return s;
	}

	private static void vanish(ServerWorld w) {
		if (ferryman != null) ferryman.discard();
		if (boat != null) boat.discard();
		ferryman = null;
		boat = null;
	}

	public static boolean isFerryman(Entity e) {
		return e.getCommandTags().contains(TAG);
	}

	/** Right-clicking the Ferryman. */
	public static void talk(ServerPlayerEntity p) {
		if (State.get().closed || riding) return;
		long now = p.getEntityWorld().getTime();
		if (now - lastTalk < 10) return;
		lastTalk = now;
		p.networkHandler.sendPacket(new net.minecraft.network.packet.s2c.play.TitleFadeS2CPacket(10, 40, 20));
		p.networkHandler.sendPacket(new net.minecraft.network.packet.s2c.play.SubtitleS2CPacket(Text.empty()));
		p.networkHandler.sendPacket(new net.minecraft.network.packet.s2c.play.TitleS2CPacket(Text.literal("Worthy?").formatted(Formatting.GRAY, Formatting.ITALIC)));
		Text yes = Text.literal("[ Prove it ]").styled(s -> s.withColor(Formatting.DARK_RED)
				.withClickEvent(new ClickEvent.RunCommand("/purgatory board"))
				.withHoverEvent(new HoverEvent.ShowText(Text.literal("Nothing comes with you.").formatted(Formatting.GRAY))));
		p.sendMessage(Text.literal("The Ferryman holds out his hand.  ").formatted(Formatting.DARK_GRAY, Formatting.ITALIC).append(yes), false);
	}

	/** /purgatory board */
	public static void board(ServerPlayerEntity p) {
		State st = State.get();
		ServerWorld w = p.getEntityWorld();
		if (st.closed || boat == null || ferryman == null || riding || w != p.getEntityWorld().getServer().getOverworld()) return;
		if (p.squaredDistanceTo(boat) > 12 * 12) { p.sendMessage(Text.literal("He does not hear you from there.").formatted(Formatting.DARK_GRAY, Formatting.ITALIC), true); return; }
		if (!p.startRiding(boat)) return;
		riding = true;
		w.playSound(null, boat.getX(), boat.getY(), boat.getZ(), SoundEvents.ENTITY_BOAT_PADDLE_WATER, SoundCategory.NEUTRAL, 1f, 0.6f);
	}

	private static void ride(ServerWorld w) {
		if (boat == null || boat.isRemoved()) { riding = false; return; }
		List<ServerPlayerEntity> riders = boat.getPassengerList().stream()
				.filter(e -> e instanceof ServerPlayerEntity).map(e -> (ServerPlayerEntity) e).toList();
		if (riders.isEmpty()) { riding = false; return; }
		Vec3d to = mouth();
		Vec3d at = new Vec3d(boat.getX(), boat.getY(), boat.getZ());
		Vec3d d = to.subtract(at);
		double len = d.length();
		if (len < 1.0) {
			for (ServerPlayerEntity p : riders) Run.enter(p);
			riding = false;
			Vec3d rest = rest();
			boat.refreshPositionAndAngles(rest.x, rest.y, rest.z, 180f, 0);
			return;
		}
		Vec3d step = d.multiply(Math.min(0.11, len) / len);
		float yaw = (float) (Math.toDegrees(Math.atan2(-d.x, d.z)));
		boat.refreshPositionAndAngles(at.x + step.x, to.y, at.z + step.z, yaw, 0);
		if (w.getTime() % 25 == 0) w.playSound(null, boat.getX(), boat.getY(), boat.getZ(), SoundEvents.ENTITY_BOAT_PADDLE_WATER, SoundCategory.NEUTRAL, 0.8f, 0.7f);
	}
}
