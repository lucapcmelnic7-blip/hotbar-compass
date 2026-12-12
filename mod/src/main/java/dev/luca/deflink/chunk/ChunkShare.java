package dev.luca.deflink.chunk;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.luca.deflink.net.Wire;
import dev.luca.deflink.team.TeamStore;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.registry.Registries;
import net.minecraft.util.math.BlockPos;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * "Share my chunk": the blocks of the chunk you stand in (a slice around your height) packed into a
 * small message for team chat. Teammates open it as a 3D view with Minecraft's own block textures.
 */
public final class ChunkShare {
	private ChunkShare() {}

	public static final int HEIGHT = 48;

	/** A decoded chunk: palette of block ids and the blocks (x, y, z), 0 = air. */
	public record Grid(int w, int h, int d, List<String> palette, short[] blocks, int markX, int markY, int markZ) {
		public int at(int x, int y, int z) {
			if (x < 0 || y < 0 || z < 0 || x >= w || y >= h || z >= d) return 0;
			return blocks[(y * d + z) * w + x];
		}
	}

	/** Packs the chunk around me and posts it in the open chat. */
	public static void share(String channel) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null || mc.player == null) return;
		BlockPos me = mc.player.getBlockPos();
		int cx = me.getX() & ~15, cz = me.getZ() & ~15;
		int bottom = mc.world.getBottomY(), top = bottom + mc.world.getHeight() - 1;
		int y0 = Math.max(bottom, Math.min(me.getY() - 20, top - HEIGHT + 1));
		Map<String, Integer> ids = new HashMap<>();
		List<String> palette = new ArrayList<>();
		palette.add("minecraft:air");
		ids.put("minecraft:air", 0);
		short[] blocks = new short[16 * HEIGHT * 16];
		BlockPos.Mutable p = new BlockPos.Mutable();
		for (int y = 0; y < HEIGHT; y++) {
			for (int z = 0; z < 16; z++) {
				for (int x = 0; x < 16; x++) {
					p.set(cx + x, y0 + y, cz + z);
					BlockState st = mc.world.getBlockState(p);
					if (st.isAir()) continue;
					String id = Registries.BLOCK.getId(st.getBlock()).toString();
					Integer i = ids.get(id);
					if (i == null) {
						if (palette.size() >= 4000) continue;
						i = palette.size();
						ids.put(id, i);
						palette.add(id);
					}
					blocks[(y * 16 + z) * 16 + x] = (short) (int) i;
				}
			}
		}
		byte[] raw = new byte[blocks.length * 2];
		for (int i = 0; i < blocks.length; i++) { raw[i * 2] = (byte) (blocks[i] >> 8); raw[i * 2 + 1] = (byte) blocks[i]; }
		Deflater def = new Deflater(9);
		def.setInput(raw);
		def.finish();
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		byte[] buf = new byte[8192];
		while (!def.finished()) out.write(buf, 0, def.deflate(buf));
		def.end();
		JsonObject extra = new JsonObject();
		JsonArray pal = new JsonArray();
		for (String s : palette) pal.add(s.startsWith("minecraft:") ? s.substring(10) : s);
		extra.add("pal", pal);
		extra.addProperty("h", HEIGHT);
		extra.addProperty("blk", Base64.getEncoder().encodeToString(out.toByteArray()));
		extra.addProperty("mx", me.getX() - cx);
		extra.addProperty("my", me.getY() - y0);
		extra.addProperty("mz", me.getZ() - cz);
		extra.addProperty("at", cx + " " + y0 + " " + cz);
		if (extra.toString().length() > 90_000) {
			TeamStore.get().notice("This area is too detailed to share");
			return;
		}
		TeamStore.get().sendChat(channel, "chunk", "shared a 3D view of their chunk", extra);
	}

	public static Grid decode(JsonObject m) {
		try {
			JsonArray pal = m.getAsJsonArray("pal");
			List<String> palette = new ArrayList<>();
			for (int i = 0; i < pal.size() && i < 4000; i++) {
				String s = pal.get(i).getAsString();
				palette.add(s.contains(":") ? s : "minecraft:" + s);
			}
			int h = Math.max(1, Math.min(64, Wire.num(m, "h", HEIGHT)));
			byte[] comp = Base64.getDecoder().decode(Wire.str(m, "blk", ""));
			Inflater inf = new Inflater();
			inf.setInput(comp);
			byte[] raw = new byte[16 * h * 16 * 2];
			int n = 0;
			while (n < raw.length && !inf.finished()) {
				int r = inf.inflate(raw, n, raw.length - n);
				if (r == 0 && (inf.needsInput() || inf.needsDictionary())) break;
				n += r;
			}
			inf.end();
			short[] blocks = new short[16 * h * 16];
			for (int i = 0; i < blocks.length; i++) {
				int v = ((raw[i * 2] & 0xFF) << 8) | (raw[i * 2 + 1] & 0xFF);
				blocks[i] = (short) (v < palette.size() ? v : 0);
			}
			return new Grid(16, h, 16, palette, blocks, Wire.num(m, "mx", -1), Wire.num(m, "my", -1), Wire.num(m, "mz", -1));
		} catch (Exception e) {
			return null;
		}
	}
}
