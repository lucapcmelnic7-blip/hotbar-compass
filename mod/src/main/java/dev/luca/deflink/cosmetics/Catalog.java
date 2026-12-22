package dev.luca.deflink.cosmetics;

import net.minecraft.item.Item;
import net.minecraft.item.Items;

/** Every cosmetic there is, by slot. The ids are what gets sent to other players. */
public final class Catalog {
	private Catalog() {}

	public enum Slot {
		WINGS("Wings"), BACK("Back"), TAIL("Tail"), HEAD("Head"), HALO("Halo"), FACE("Face"), CAPE("Cape"), AURA("Aura"), TRAIL("Trail"), BODY("Body"), KILL("Kill FX"), PET("Pet");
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
			new Entry(Slot.PET, "axolotl", "Axolotl", Items.AXOLOTL_BUCKET),
			new Entry(Slot.PET, "axolotl_blue", "Blue axolotl", Items.AXOLOTL_SPAWN_EGG),
			new Entry(Slot.PET, "axolotl_gold", "Gold axolotl", Items.GOLD_NUGGET),
			new Entry(Slot.PET, "allay", "Allay", Items.ALLAY_SPAWN_EGG),
			new Entry(Slot.PET, "bee", "Bee", Items.HONEYCOMB),
			new Entry(Slot.PET, "ghastling", "Ghastling", Items.DRIED_GHAST),
			new Entry(Slot.PET, "parrot", "Red parrot", Items.PARROT_SPAWN_EGG),
			new Entry(Slot.PET, "parrot_blue", "Blue parrot", Items.BLUE_DYE),
			new Entry(Slot.PET, "mini_dragon", "Mini dragon", Items.DRAGON_HEAD),
			new Entry(Slot.PET, "mini_wither", "Mini wither", Items.WITHER_SKELETON_SKULL),
			new Entry(Slot.PET, "vex", "Vex", Items.VEX_SPAWN_EGG),
			new Entry(Slot.PET, "bat", "Bat", Items.BAT_SPAWN_EGG),
			new Entry(Slot.PET, "phantom", "Phantom", Items.PHANTOM_MEMBRANE),
			new Entry(Slot.PET, "blaze", "Blaze", Items.BLAZE_ROD),
			new Entry(Slot.PET, "glow_squid", "Glow squid", Items.GLOW_INK_SAC),
			new Entry(Slot.PET, "nautilus", "Nautilus", Items.NAUTILUS_SHELL),
			new Entry(Slot.PET, "cat", "Cat", Items.COD),
			new Entry(Slot.PET, "fox", "Fox", Items.SWEET_BERRIES),
			new Entry(Slot.PET, "puppy", "Puppy", Items.BONE),
			new Entry(Slot.PET, "chick", "Chick", Items.EGG),
			new Entry(Slot.PET, "bunny", "Bunny", Items.CARROT),
			new Entry(Slot.PET, "frog", "Frog", Items.SLIME_BALL),
			new Entry(Slot.PET, "panda", "Baby panda", Items.BAMBOO),
			new Entry(Slot.PET, "piglet", "Piglet", Items.PORKCHOP),
			new Entry(Slot.PET, "snifflet", "Snifflet", Items.SNIFFER_EGG),
			new Entry(Slot.PET, "slime", "Slime", Items.SLIME_BLOCK),
			new Entry(Slot.PET, "copper_golem", "Copper golem", Items.COPPER_BLOCK),
			new Entry(Slot.PET, "snow_golem", "Snow golem", Items.CARVED_PUMPKIN),
			new Entry(Slot.PET, "creeper", "Creeper", Items.CREEPER_HEAD),
			new Entry(Slot.PET, "mini_enderman", "Mini enderman", Items.ENDER_PEARL),
			new Entry(Slot.PET, "mini_warden", "Mini warden", Items.SCULK_CATALYST),
			new Entry(Slot.PET, "turtle", "Baby turtle", Items.TURTLE_EGG),
	};

	public static Entry find(Slot s, String id) {
		for (Entry e : ALL) if (e.slot == s && e.id.equals(id)) return e;
		return null;
	}

	/** Emotes: id, name, how long it plays (ms, 0 = until you move). */
	public record Emote(String id, String name, int ms, Item icon) {}

	public static final Emote[] EMOTES = {
			new Emote("wave", "Wave", 2400, Items.LEATHER_HORSE_ARMOR),
			new Emote("clap", "Clap", 2000, Items.GOLDEN_CARROT),
			new Emote("cheer", "Cheer", 2400, Items.FIREWORK_ROCKET),
			new Emote("dance", "Groove", 0, Items.MUSIC_DISC_CAT),
			new Emote("disco", "Disco", 0, Items.MUSIC_DISC_BLOCKS),
			new Emote("headbang", "Headbang", 0, Items.NOTE_BLOCK),
			new Emote("point", "Point", 2000, Items.SPECTRAL_ARROW),
			new Emote("salute", "Salute", 2200, Items.IRON_HELMET),
			new Emote("bow", "Bow", 2400, Items.GOLDEN_HELMET),
			new Emote("facepalm", "Facepalm", 2600, Items.PUFFERFISH),
			new Emote("think", "Think", 3400, Items.BOOK),
			new Emote("shrug", "Shrug", 1800, Items.PAPER),
			new Emote("yes", "Yes", 1600, Items.LIME_DYE),
			new Emote("no", "No", 1700, Items.RED_DYE),
			new Emote("flex", "Flex", 2800, Items.IRON_INGOT),
			new Emote("zombie", "Zombie", 0, Items.ROTTEN_FLESH),
			new Emote("tpose", "T-pose", 3000, Items.ARMOR_STAND),
			new Emote("backflip", "Backflip", 1200, Items.SLIME_BALL),
			new Emote("sit", "Sit", 0, Items.OAK_STAIRS),
			new Emote("lay", "Lay down", 0, Items.RED_BED),
			new Emote("sleep", "Sleep", 0, Items.WHITE_BED),
			new Emote("spin", "Spin", 0, Items.HEART_OF_THE_SEA),
			new Emote("jumpingjacks", "Jumping jacks", 0, Items.RABBIT_HIDE),
			new Emote("cry", "Cry", 3200, Items.GHAST_TEAR),
			new Emote("laugh", "Laugh", 2600, Items.EMERALD),
			new Emote("hug", "Hug", 2600, Items.PINK_TULIP),
			new Emote("kneel", "Kneel", 3200, Items.SHIELD),
			new Emote("victory", "Victory", 2600, Items.GOLD_BLOCK),
			new Emote("dab", "Dab", 1500, Items.BLUE_ICE),
			new Emote("floss", "Floss", 0, Items.STRING),
			new Emote("robot", "Robot", 0, Items.IRON_BLOCK),
			new Emote("chicken", "Chicken dance", 0, Items.EGG),
			new Emote("airguitar", "Air guitar", 0, Items.MUSIC_DISC_PIGSTEP),
			new Emote("drums", "Air drums", 0, Items.CAULDRON),
			new Emote("blowkiss", "Blow a kiss", 2200, Items.POPPY),
			new Emote("meditate", "Meditate", 0, Items.ENDER_EYE),
			new Emote("popcorn", "Eat popcorn", 0, Items.POPPED_CHORUS_FRUIT),
			new Emote("rage", "Rage", 2400, Items.BLAZE_POWDER),
			new Emote("worship", "Worship", 0, Items.TOTEM_OF_UNDYING),
			new Emote("swim", "Axolotl swim", 0, Items.AXOLOTL_BUCKET),
			new Emote("pushups", "Push-ups", 0, Items.ANVIL),
			new Emote("cartwheel", "Cartwheel", 1300, Items.COMPASS),
			new Emote("stretch", "Stretch", 3000, Items.LEATHER),
	};


	/** Which group an emote is in on the Emotes page. */
	public static String group(String id) {
		return switch (id) {
			case "dance", "disco", "headbang", "spin", "floss", "robot", "chicken", "airguitar", "drums", "dab" -> "Dances";
			case "sit", "lay", "sleep", "meditate", "popcorn", "think", "kneel", "worship" -> "Chill";
			case "backflip", "cartwheel", "jumpingjacks", "pushups", "stretch", "swim", "tpose", "zombie", "flex" -> "Moves";
			default -> "Feelings";
		};
	}

	/** Emotes for two (started together with a teammate, see DuoEmotes). */
	public static final Emote[] DUO = {
			new Emote("duo_highfive", "High five", 1600, Items.SLIME_BALL),
			new Emote("duo_hug", "Hug", 2600, Items.PINK_TULIP),
			new Emote("duo_handshake", "Handshake", 2000, Items.LEAD),
			new Emote("duo_fistbump", "Fist bump", 1500, Items.IRON_INGOT),
			new Emote("duo_dance", "Dance together", 0, Items.MUSIC_DISC_CAT),
			new Emote("duo_bow", "Bow to each other", 2400, Items.GOLDEN_HELMET),
	};

	public static Emote emote(String id) {
		for (Emote e : EMOTES) if (e.id.equals(id)) return e;
		for (Emote e : DUO) if (e.id.equals(id)) return e;
		return null;
	}
}
