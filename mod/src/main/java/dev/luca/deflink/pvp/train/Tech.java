package dev.luca.deflink.pvp.train;

import java.util.ArrayList;
import java.util.List;

/** The things a bot can do on purpose. Each can be practised alone: then the bot does only that. */
public enum Tech {
	// swords
	W_TAP(Style.SWORD, 0, "W-tap combos", "Sprint hit, a short stop, sprint hit again, so every hit knocks you back.", "Jump as you get hit, then hit back before it reaches you again."),
	SPACING(Style.SWORD, 1, "Spacing (S-tap)", "Hits from the edge of its reach and steps back while its swing charges.", "Step in right after its swing, or make it miss by stopping short."),
	CRITS(Style.SWORD, 1, "Crit chains", "Jumps while its swing charges and lands every hit falling.", "Sprint-hit it on the way up: that breaks the crit."),
	HIT_SELECT(Style.SWORD, 1, "Hit select", "Waits just outside, then hits right after you swung.", "Don't swing first at the edge. Fake a step in and make it go first."),
	P_CRIT(Style.SWORD, 2, "P-crits", "Lets your hit lift it and crits you on the way down.", "Step back after your hit instead of holding W."),
	JUMP_RESET(Style.SWORD, 1, "Jump resets", "Jumps at the moment it's hit and barely flies back.", "Change the rhythm of your hits so its jump comes too early."),
	FAKES(Style.SWORD, 2, "Fakes", "Runs in, stops, steps out, and comes in when you've wasted your swing.", "Hold your swing until it is really in reach."),
	// axe
	SHIELD_PUNISH(Style.AXE, 0, "Shield and instant punish", "Keeps its shield up and its axe ready: the moment you break the shield, it hits you.", "Break the shield, then step straight out of reach."),
	SHIELD_BAIT(Style.AXE, 1, "Shield bait", "Drops its shield so that you swing, then punishes the swing.", "Wait half a second when a shield drops for no reason."),
	STUN(Style.AXE, 1, "Break and stun", "Breaks your shield and follows up at once with sword or crossbow.", "Drop your shield before its axe lands, and hit it during the swing."),
	AXE_CRITS(Style.AXE, 1, "Axe crits", "Jumps for the big hits: 13 damage before armour.", "Shield up when it jumps, or hit it while it still goes up."),
	SHOTS(Style.AXE, 0, "Bow and crossbow", "Shoots from a distance and right after breaking your shield.", "Shield up while you walk in, and strafe when it draws."),
	// mace
	WIND_SMASH(Style.MACE, 0, "Wind charge smash", "Jumps on a wind charge and comes down with the mace.", "Sprint sideways when it is above you: the smash needs you within reach."),
	PEARL_CATCH(Style.MACE, 2, "Pearl catch", "Throws a pearl up, catches it with a wind charge and drops from high above.", "Watch the pearl. Move away as soon as it appears in the sky."),
	STUN_SLAM(Style.MACE, 2, "Stun slam", "Axe on your shield and mace on your head in the same moment.", "A shield doesn't save you here. Move, or meet it in the air."),
	BREACH_SWAP(Style.MACE, 2, "Breach swap", "Swings the sword and swaps to the Breach mace: sword damage that ignores much of your armour.", "Don't trade hits on the ground."),
	WIND_BURST(Style.MACE, 1, "Wind Burst chain", "Bounces up from every smash and falls again.", "Move right after the first smash, it steers slowly in the air."),
	ELYTRA_DIVE(Style.MACE, 2, "Elytra dive", "Up with rockets, down on you, elytra off just before the hit.", "Change direction at the last moment."),
	// crystals
	HIT_CRYSTAL(Style.CRYSTALS, 1, "Hit crystal", "Knocks you up with the sword and blows a crystal under your feet.", "Jump-reset the hit, or break its crystal first."),
	D_TAP(Style.CRYSTALS, 2, "D-tap", "Two crystals, the second timed to the end of your damage immunity.", "Move out after the first one."),
	ANCHOR(Style.CRYSTALS, 1, "Anchors", "Anchor, glowstone, boom.", "Hit it while it charges the anchor, or put a block in between."),
	SAFE_ANCHOR(Style.CRYSTALS, 2, "Safe anchor", "Puts a block between itself and the anchor, so only you get hurt.", "Go around the block before it goes off."),
	DOUBLE_ANCHOR(Style.CRYSTALS, 3, "Double anchor", "A second anchor in the same place right after the first.", "Leave the crater at once."),
	BLOCK_OFF(Style.CRYSTALS, 2, "Blocking off", "Obsidian between itself and your crystals.", "Come from above or from the other side."),
	PEARL_OUT(Style.CRYSTALS, 1, "Pearling out", "Leaves with a pearl when it's low, eats, and comes back.", "Pearl after it: it needs a second and a half to eat."),
	// carts
	CART(Style.CARTS, 0, "Rail, cart, arrow", "Places a rail and a TNT cart next to you and shoots it with the flame bow.", "Hit the cart: it breaks before the arrow comes."),
	INSTA_CART(Style.CARTS, 2, "Instant cart", "Shoots first and places rail and cart while the arrow flies.", "Never stand still in front of a drawn bow."),
	XBOW_CART(Style.CARTS, 2, "Crossbow cart", "Rail, cart, fire, and a loaded crossbow through the flames.", "Step away when fire appears next to a cart."),
	CART_STACK(Style.CARTS, 3, "Stacked carts", "Two carts on one rail, one arrow.", "Break the rail or run: that is one totem for certain.");

	public final Style style;
	/** From which level on (0 = New) it is used well enough to notice. */
	public final int from;
	public final String name, does, beat;
	Tech(Style s, int f, String n, String d, String b) { style = s; from = f; name = n; does = d; beat = b; }

	public static List<Tech> of(Style s) { List<Tech> l = new ArrayList<>(); for (Tech t : values()) if (t.style == s) l.add(t); return l; }
	public static Tech named(String n) { for (Tech t : values()) if (t.name().equals(n)) return t; return null; }
}
