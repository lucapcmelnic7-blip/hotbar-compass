package dev.luca.deflink.pvp.train;

/** What you practise. */
public enum Style {
	SWORD("Sword", "minecraft:diamond_sword", "Combos, crits and timing. No shields, no totems."),
	AXE("Axe & shield", "minecraft:diamond_axe", "Break the shield, then punish."),
	MACE("Mace", "minecraft:mace", "Wind charges up, smash down. Totems on both sides."),
	CRYSTALS("Crystals", "minecraft:end_crystal", "Obsidian, crystal, boom. The ground heals after each round."),
	CARTS("Carts", "minecraft:tnt_minecart", "You get rails, TNT carts, a crossbow and a flame bow. The bot comes at you with a sword and totems.");

	public final String name, icon, about;
	Style(String n, String i, String a) { name = n; icon = i; about = a; }
}
