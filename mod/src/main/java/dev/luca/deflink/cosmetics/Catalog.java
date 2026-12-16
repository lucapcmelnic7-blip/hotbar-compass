package dev.luca.deflink.cosmetics;

import net.minecraft.item.Item;
import net.minecraft.item.Items;

/** Every cosmetic there is, by slot. The ids are what gets sent to other players. */
public final class Catalog {
	private Catalog() {}

	public enum Slot {
		WINGS("Wings"), BACK("Back"), TAIL("Tail"), HEAD("Head"), HALO("Halo"), FACE("Face"), CAPE("Cape"), AURA("Aura"), TRAIL("Trail"), BODY("Body"), KILL("Kill FX");
		public final String label;
		Slot(String l) { label = l; }
	}

	public record Entry(Slot slot, String id, String name, Item icon) {}

	public static final Entry[] ALL = {
			new Entry(Slot.WINGS, "angel", "Angel wings", Items.FEATHER),
			new Entry(Slot.WINGS, "demon", "Demon wings", Items.NETHER_WART),
			new Entry(Slot.WINGS, "dragon", "Dragon wings", Items.DRAGON_BREATH),
			new Entry(Slot.WINGS, "butterfly", "Butterfly wings", Items.LIGHT_BLUE_DYE),
			new Entry(Slot.WINGS, "phoenix", "Phoenix wings", Items.BLAZE_ROD),
			new Entry(Slot.WINGS, "fairy", "Fairy wings", Items.PINK_DYE),
			new Entry(Slot.WINGS, "mech", "Mech wings", Items.IRON_BARS),
			new Entry(Slot.WINGS, "crystal", "Crystal wings", Items.DIAMOND),
			new Entry(Slot.WINGS, "shadow", "Shadow wings", Items.BLACK_DYE),
			new Entry(Slot.WINGS, "ender", "Ender wings", Items.ENDER_EYE),
			new Entry(Slot.BACK, "backpack", "Backpack", Items.BUNDLE),
			new Entry(Slot.BACK, "jetpack", "Jetpack", Items.FIREWORK_ROCKET),
			new Entry(Slot.BACK, "guitar", "Guitar", Items.NOTE_BLOCK),
			new Entry(Slot.BACK, "sword", "Sword", Items.DIAMOND_SWORD),
			new Entry(Slot.TAIL, "fox_tail", "Fox tail", Items.SWEET_BERRIES),
			new Entry(Slot.TAIL, "cat_tail", "Cat tail", Items.STRING),
			new Entry(Slot.BACK, "quiver", "Quiver", Items.ARROW),
			new Entry(Slot.HEAD, "crown", "Crown", Items.GOLD_INGOT),
			new Entry(Slot.HEAD, "top_hat", "Top hat", Items.BLACK_WOOL),
			new Entry(Slot.HEAD, "witch_hat", "Witch hat", Items.PURPLE_WOOL),
			new Entry(Slot.HEAD, "cowboy_hat", "Cowboy hat", Items.LEATHER),
			new Entry(Slot.HEAD, "beanie", "Beanie", Items.RED_WOOL),
			new Entry(Slot.HEAD, "santa_hat", "Santa hat", Items.SNOWBALL),
			new Entry(Slot.HEAD, "party_hat", "Party hat", Items.CAKE),
			new Entry(Slot.HEAD, "wizard_hat", "Wizard hat", Items.BLUE_WOOL),
			new Entry(Slot.HEAD, "pirate_hat", "Pirate hat", Items.BLACK_BANNER),
			new Entry(Slot.HEAD, "viking_helmet", "Viking helmet", Items.IRON_HELMET),
			new Entry(Slot.HEAD, "chef_hat", "Chef hat", Items.BREAD),
			new Entry(Slot.HEAD, "propeller_cap", "Propeller cap", Items.FEATHER),
			new Entry(Slot.HEAD, "headphones", "Headphones", Items.JUKEBOX),
			new Entry(Slot.HEAD, "flower_crown", "Flower crown", Items.POPPY),
			new Entry(Slot.HEAD, "cat_ears", "Cat ears", Items.STRING),
			new Entry(Slot.HEAD, "bunny_ears", "Bunny ears", Items.RABBIT_FOOT),
			new Entry(Slot.HEAD, "devil_horns", "Devil horns", Items.NETHER_WART),
			new Entry(Slot.HEAD, "fedora", "Fedora", Items.BROWN_WOOL),
			new Entry(Slot.HEAD, "grad_cap", "Graduation cap", Items.BOOK),
			new Entry(Slot.HEAD, "frog_hat", "Frog hat", Items.LILY_PAD),
			new Entry(Slot.HEAD, "mushroom_cap", "Mushroom cap", Items.RED_MUSHROOM),
			new Entry(Slot.HEAD, "astronaut", "Astronaut helmet", Items.GLASS),
			new Entry(Slot.HALO, "halo", "Halo", Items.GLOWSTONE_DUST),
			new Entry(Slot.FACE, "sunglasses", "Sunglasses", Items.TINTED_GLASS),
			new Entry(Slot.FACE, "mask", "Mask", Items.BLACK_DYE),
			new Entry(Slot.FACE, "monocle", "Monocle", Items.GOLD_NUGGET),
			new Entry(Slot.FACE, "3d_glasses", "3D glasses", Items.CYAN_STAINED_GLASS_PANE),
			new Entry(Slot.FACE, "clown_nose", "Clown nose", Items.RED_DYE),
			new Entry(Slot.CAPE, "copper", "Deflink cape", Items.COPPER_INGOT),
			new Entry(Slot.CAPE, "night", "Night sky cape", Items.ENDER_EYE),
			new Entry(Slot.CAPE, "ember", "Ember cape", Items.BLAZE_POWDER),
			new Entry(Slot.CAPE, "aurora", "Aurora cape", Items.PRISMARINE_SHARD),
			new Entry(Slot.CAPE, "sakura", "Sakura cape", Items.PINK_PETALS),
			new Entry(Slot.CAPE, "ocean", "Ocean cape", Items.HEART_OF_THE_SEA),
			new Entry(Slot.CAPE, "galaxy", "Galaxy cape", Items.AMETHYST_SHARD),
			new Entry(Slot.CAPE, "lava", "Lava cape", Items.LAVA_BUCKET),
			new Entry(Slot.CAPE, "storm", "Storm cape", Items.TRIDENT),
			new Entry(Slot.CAPE, "royal", "Royal cape", Items.GOLD_BLOCK),
			new Entry(Slot.CAPE, "frost", "Frost cape", Items.BLUE_ICE),
			new Entry(Slot.CAPE, "digital", "Digital rain cape", Items.SCULK_SENSOR),
			new Entry(Slot.CAPE, "custom", "My own picture", Items.PAINTING),
			new Entry(Slot.AURA, "flames", "Flames", Items.BLAZE_POWDER),
			new Entry(Slot.AURA, "hearts", "Hearts", Items.POPPY),
			new Entry(Slot.AURA, "snow", "Snow", Items.SNOWBALL),
			new Entry(Slot.AURA, "enchant", "Runes", Items.ENCHANTING_TABLE),
			new Entry(Slot.AURA, "souls", "Soul fire", Items.SOUL_LANTERN),
			new Entry(Slot.AURA, "notes", "Music", Items.NOTE_BLOCK),
			new Entry(Slot.AURA, "cherry", "Cherry petals", Items.CHERRY_SAPLING),
			new Entry(Slot.TRAIL, "sparkle", "Sparkles", Items.END_ROD),
			new Entry(Slot.TRAIL, "rainbow", "Rainbow", Items.PRISMARINE_CRYSTALS),
			new Entry(Slot.TRAIL, "clouds", "Clouds", Items.WHITE_WOOL),
			new Entry(Slot.TRAIL, "totem", "Totem", Items.TOTEM_OF_UNDYING),
			new Entry(Slot.TRAIL, "fire", "Fire", Items.FIRE_CHARGE),
			new Entry(Slot.TRAIL, "blood", "Blood", Items.REDSTONE),
			new Entry(Slot.TRAIL, "metal", "Metal sparks", Items.IRON_INGOT),
			new Entry(Slot.BODY, "outline", "Glowing outline", Items.GLOW_INK_SAC),
			new Entry(Slot.BODY, "ghosts", "Sprint afterimages", Items.PHANTOM_MEMBRANE),
			new Entry(Slot.BODY, "footprints", "Glowing footprints", Items.LEATHER_BOOTS),
			new Entry(Slot.BODY, "soul_shadow", "Soul shadow", Items.SOUL_LANTERN),
			new Entry(Slot.KILL, "lightning", "Lightning", Items.LIGHTNING_ROD),
			new Entry(Slot.KILL, "confetti", "Confetti", Items.FIREWORK_STAR),
			new Entry(Slot.KILL, "blood", "Blood burst", Items.REDSTONE_BLOCK),
			new Entry(Slot.KILL, "souls", "Souls", Items.SOUL_SAND),
			new Entry(Slot.KILL, "explosion", "Boom", Items.TNT),
			new Entry(Slot.KILL, "ender", "Void", Items.ENDER_PEARL),
			new Entry(Slot.KILL, "meteor", "Meteor", Items.MAGMA_BLOCK),
			new Entry(Slot.KILL, "tornado", "Tornado", Items.WIND_CHARGE),
			new Entry(Slot.KILL, "totem", "Totem", Items.TOTEM_OF_UNDYING),
			new Entry(Slot.KILL, "frost", "Frost", Items.PACKED_ICE),
			new Entry(Slot.KILL, "hearts", "Love", Items.PINK_DYE),
			new Entry(Slot.KILL, "sculk", "Warden", Items.SCULK_SHRIEKER),
			new Entry(Slot.KILL, "rainbow", "Rainbow", Items.PRISMARINE_CRYSTALS),
	};

	public static Entry find(Slot s, String id) {
		for (Entry e : ALL) if (e.slot == s && e.id.equals(id)) return e;
		return null;
	}

	/** Emotes: id, name, how long it plays (ms, 0 = until you move). */
	public record Emote(String id, String name, int ms, Item icon) {}

	public static final Emote[] EMOTES = {
			new Emote("wave", "Wave", 2200, Items.LEATHER_HORSE_ARMOR),
			new Emote("clap", "Clap", 2000, Items.GOLDEN_CARROT),
			new Emote("cheer", "Cheer", 2400, Items.FIREWORK_ROCKET),
			new Emote("dance", "Groove", 0, Items.MUSIC_DISC_CAT),
			new Emote("disco", "Disco", 0, Items.MUSIC_DISC_BLOCKS),
			new Emote("headbang", "Headbang", 0, Items.NOTE_BLOCK),
			new Emote("point", "Point", 2000, Items.SPECTRAL_ARROW),
			new Emote("salute", "Salute", 2000, Items.IRON_HELMET),
			new Emote("bow", "Bow", 2200, Items.GOLDEN_HELMET),
			new Emote("facepalm", "Facepalm", 2400, Items.PUFFERFISH),
			new Emote("think", "Think", 3000, Items.BOOK),
			new Emote("shrug", "Shrug", 1600, Items.PAPER),
			new Emote("yes", "Yes", 1500, Items.LIME_DYE),
			new Emote("no", "No", 1500, Items.RED_DYE),
			new Emote("flex", "Flex", 2200, Items.IRON_INGOT),
			new Emote("zombie", "Zombie", 0, Items.ROTTEN_FLESH),
			new Emote("tpose", "T-pose", 3000, Items.ARMOR_STAND),
			new Emote("backflip", "Backflip", 1100, Items.SLIME_BALL),
			new Emote("sit", "Sit", 0, Items.OAK_STAIRS),
			new Emote("lay", "Lay down", 0, Items.RED_BED),
			new Emote("sleep", "Sleep", 0, Items.WHITE_BED),
			new Emote("spin", "Spin", 0, Items.HEART_OF_THE_SEA),
			new Emote("jumpingjacks", "Jumping jacks", 0, Items.RABBIT_HIDE),
			new Emote("cry", "Cry", 3000, Items.GHAST_TEAR),
			new Emote("laugh", "Laugh", 2200, Items.EMERALD),
			new Emote("hug", "Hug", 2500, Items.PINK_TULIP),
			new Emote("kneel", "Kneel", 3000, Items.SHIELD),
			new Emote("victory", "Victory", 2400, Items.GOLD_BLOCK),
	};


	/** Emotes for two (started together with a teammate, see DuoEmotes). */
	public static final Emote[] DUO = {
			new Emote("duo_highfive", "High five", 1600, Items.SLIME_BALL),
			new Emote("duo_hug", "Hug", 2400, Items.PINK_TULIP),
			new Emote("duo_handshake", "Handshake", 1900, Items.LEAD),
			new Emote("duo_fistbump", "Fist bump", 1400, Items.IRON_INGOT),
			new Emote("duo_dance", "Dance together", 0, Items.MUSIC_DISC_CAT),
			new Emote("duo_bow", "Bow to each other", 2200, Items.GOLDEN_HELMET),
	};

	public static Emote emote(String id) {
		for (Emote e : EMOTES) if (e.id.equals(id)) return e;
		for (Emote e : DUO) if (e.id.equals(id)) return e;
		return null;
	}
}
