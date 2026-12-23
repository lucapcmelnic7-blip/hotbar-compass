package dev.luca.deflink.pvp.train;

/** What you practise. */
public enum Style {
	SWORD("Sword", "minecraft:diamond_sword", "Diamond with Protection and Sharpness, one sword, nothing to eat. In the Colosseum."),
	AXE("Axe & shield", "minecraft:diamond_axe", "Plain diamond: axe, sword, shield, bow, crossbow and 6 arrows. In the Frost Ring."),
	MACE("Mace", "minecraft:mace", "Density, Breach and Wind Burst maces, wind charges, pearls, shield, elytra, totems. In the Sky Temple."),
	CRYSTALS("Crystals", "minecraft:end_crystal", "Crystals, obsidian, anchors, glowstone, pearls, totems. In the Crystal Valley, which heals after every round."),
	CARTS("Carts", "minecraft:tnt_minecart", "Rails, TNT carts, flame bow, crossbow, flint and steel, totems, for both of you. In the Red Canyon.");

	public final String name, icon, about;
	Style(String n, String i, String a) { name = n; icon = i; about = a; }
}
