package dev.luca.deflink.ui;

/** Colours used across the UI. Names use Minecraft's own chat colours. */
public final class Colors {
	private Colors() {}

	public static final int PANEL = 0xF2121317;
	public static final int PANEL_EDGE = 0xFF2A2C33;
	public static final int SIDEBAR = 0x40000000;
	public static final int ROW = 0x33FFFFFF;
	public static final int ROW_SOFT = 0x14FFFFFF;
	public static final int TEXT = 0xFFE9EAEC;
	public static final int MUTED = 0xFF9A9FA8;
	public static final int ACCENT = 0xFF55FFFF;   // §b aqua
	public static final int ME = 0xFF55FF55;       // §a green
	public static final int ONLINE = 0xFF55FF55;
	public static final int YELLOW = 0xFFFFFF55;   // §e, like "joined the game"
	public static final int ERROR = 0xFFFF5555;    // §c
	public static final int GOLD = 0xFFFFAA00;     // §6

	private static final int[] FRIEND = {0xFF55FFFF, 0xFFFF55FF, 0xFFFFAA00, 0xFFFFFF55, 0xFFFF5555, 0xFF5555FF};

	/** Every friend keeps the same chat colour. */
	public static int forPlayer(String uuid) {
		return FRIEND[Math.floorMod(uuid.hashCode(), FRIEND.length)];
	}
}
