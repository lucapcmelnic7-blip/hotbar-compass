package dev.luca.deflink.ui;

import net.minecraft.client.gui.DrawContext;

import java.util.Map;

/** Small 8x8 pixel icons drawn with fills, in the same style as Minecraft items. */
public final class Icons {
	private Icons() {}

	public record Icon(String[] rows, Map<Character, Integer> palette) {}

	public static final Icon BOOK = new Icon(new String[]{
			"........", ".BBBBBB.", ".BPPPPB.", ".BPLLPB.", ".BPPPPB.", ".BPLLPB.", ".BPPPPB.", ".BBBBBB."},
			Map.of('B', 0xFF8A5228, 'P', 0xFFE8DFC4, 'L', 0xFF8A8270));
	public static final Icon PAWN = new Icon(new String[]{
			"...KK...", "..KWWK..", "..KWWK..", "...KK...", "..KWWK..", "..KWWK..", ".KWWWWK.", ".KKKKKK."},
			Map.of('K', 0xFF6A6E78, 'W', 0xFFF2F2F2));
	public static final Icon BELL = new Icon(new String[]{
			"...YY...", "..YyyY..", ".YyyyyY.", ".YyyyyY.", ".YyyyyY.", "YYYYYYYY", "...DD...", "........"},
			Map.of('Y', 0xFFB8891A, 'y', 0xFFF2D04B, 'D', 0xFF7A5A10));
	public static final Icon TORCH = new Icon(new String[]{
			"...RR...", "..RrrR..", "...RR...", "...WW...", "...WW...", "...WW...", "...WW...", "...WW..."},
			Map.of('R', 0xFF7A0F0F, 'r', 0xFFFF3B30, 'W', 0xFF7A5532));
	public static final Icon HEAD = new Icon(new String[]{
			"HHHHHHHH", "HHHHHHHH", "HSSSSSSH", "SSSSSSSS", "SWBSSBWS", "SSSNNSSS", "SSMMMMSS", "SSSSSSSS"},
			Map.of('H', 0xFF3B2A1E, 'S', 0xFFC99A72, 'W', 0xFFFFFFFF, 'B', 0xFF3557A8, 'N', 0xFFA87A55, 'M', 0xFF6B3A2A));
	public static final Icon CHECK = new Icon(new String[]{
			"........", ".......G", "......GG", "G....GG.", "GG..GG..", ".GGGG...", "..GG....", "........"},
			Map.of('G', 0xFF55FF55));
	public static final Icon CROSS = new Icon(new String[]{
			"R......R", "RR....RR", ".RR..RR.", "..RRRR..", "..RRRR..", ".RR..RR.", "RR....RR", "R......R"},
			Map.of('R', 0xFFFF5555));
	public static final Icon SEND = new Icon(new String[]{
			"........", "KK......", ".KKKK...", "..KKKKK.", "..KKKKK.", ".KKKK...", "KK......", "........"},
			Map.of('K', 0xFF0B0C10));
	public static final Icon EYE = new Icon(new String[]{
			"..GGGG..", ".GgGGgG.", "GGkkkkGG", "GkKKKKkG", "GkKKKKkG", "GGkkkkGG", ".GgGGgG.", "..GGGG.."},
			Map.of('G', 0xFF2E8B57, 'g', 0xFF7FE8AE, 'k', 0xFF1C5A3A, 'K', 0xFF0B1A12));
	public static final Icon SHIELD = new Icon(new String[]{
			".WWWWWW.", "WwwwwwwW", "WwRRRRwW", "WwRRRRwW", "WwwRRwwW", ".WwwwwW.", "..WwwW..", "...WW..."},
			Map.of('W', 0xFF5A3D22, 'w', 0xFF9A6A35, 'R', 0xFFB02E26));

	public static void draw(DrawContext ctx, Icon icon, int x, int y, int scale) {
		for (int r = 0; r < 8; r++) {
			String row = icon.rows[r];
			for (int c = 0; c < 8; c++) {
				Integer col = icon.palette.get(row.charAt(c));
				if (col != null) ctx.fill(x + c * scale, y + r * scale, x + (c + 1) * scale, y + (r + 1) * scale, col);
			}
		}
	}

	/** A player's skin face, size must be a multiple of 8. */
	public static void head(DrawContext ctx, String uuid, int x, int y, int size) {
		int[] face = SkinHeads.face(uuid);
		int p = Math.max(1, size / 8);
		for (int i = 0; i < 64; i++) {
			int c = i % 8, r = i / 8;
			ctx.fill(x + c * p, y + r * p, x + (c + 1) * p, y + (r + 1) * p, face[i]);
		}
	}
}
