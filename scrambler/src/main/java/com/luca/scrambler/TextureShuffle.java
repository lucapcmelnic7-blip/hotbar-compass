package com.luca.scrambler;

import net.minecraft.resource.Resource;
import net.minecraft.util.Identifier;

import java.io.InputStream;
import java.util.*;

/** Builds the "texture A now loads texture B" map for one seed. */
public final class TextureShuffle {
    private TextureShuffle() {}

    /**
     * Folders never touched: fonts (keeps text readable), trims (palettes crash if swapped),
     * colormaps (grass/leaf colours are read pixel by pixel) and effect (shader helper textures).
     */
    private static final Set<String> NEVER = Set.of("font", "trims", "colormap", "effect");
    /** Exact paths never touched: the title screen panorama must stay 6 matching squares. */
    private static final List<String> NEVER_PREFIX = List.of("textures/gui/title/", "textures/misc/unknown_pack", "textures/misc/unknown_server");

    public static boolean shouldScramble(Identifier id, boolean everything) {
        String p = id.getPath();
        if (!p.startsWith("textures/") || !p.endsWith(".png")) return false;
        String group = group(id);
        if (NEVER.contains(group)) return false;
        for (String pre : NEVER_PREFIX) if (p.startsWith(pre)) return false;
        return everything || group.equals("item");
    }

    /** Width and height straight from the PNG header (cheap: reads 24 bytes), or null if unreadable. */
    static long size(Resource r) {
        try (InputStream in = r.getInputStream()) {
            byte[] b = in.readNBytes(24);
            if (b.length < 24 || b[12] != 'I' || b[13] != 'H' || b[14] != 'D' || b[15] != 'R') return -1;
            long w = ((b[16] & 0xFFL) << 24) | ((b[17] & 0xFF) << 16) | ((b[18] & 0xFF) << 8) | (b[19] & 0xFF);
            long h = ((b[20] & 0xFFL) << 24) | ((b[21] & 0xFF) << 16) | ((b[22] & 0xFF) << 8) | (b[23] & 0xFF);
            return (w << 32) | h;
        } catch (Exception e) {
            return -1;
        }
    }

    /** First folder after textures/, e.g. block, item, entity, gui. Textures only swap inside their group. */
    public static String group(Identifier id) {
        String rest = id.getPath().substring("textures/".length());
        int slash = rest.indexOf('/');
        return slash < 0 ? "" : rest.substring(0, slash);
    }

    /**
     * Textures only swap with others in the same folder group AND of exactly the same size, so nothing
     * that expects a certain size (atlases, animations, sliced GUI parts, sky...) can break.
     */
    public static Map<Identifier, Identifier> build(Map<Identifier, Resource> all, long seed, boolean everything) {
        Map<String, List<Identifier>> groups = new TreeMap<>();
        for (Map.Entry<Identifier, Resource> en : all.entrySet()) {
            Identifier id = en.getKey();
            if (!shouldScramble(id, everything)) continue;
            long sz = size(en.getValue());
            if (sz < 0) continue;
            String sub = id.getPath().startsWith("textures/gui/sprites/") ? "/sprites" : "";
            groups.computeIfAbsent(group(id) + sub + "@" + sz, g -> new ArrayList<>()).add(id);
        }
        Map<Identifier, Identifier> map = new HashMap<>();
        for (Map.Entry<String, List<Identifier>> e : groups.entrySet()) {
            List<Identifier> ids = e.getValue();
            ids.sort(Comparator.comparing(Identifier::toString));
            List<Identifier> shuffled = new ArrayList<>(ids);
            Collections.shuffle(shuffled, new Random(seed ^ e.getKey().hashCode()));
            for (int i = 0; i < ids.size(); i++) map.put(ids.get(i), shuffled.get(i));
        }
        return map;
    }
}
