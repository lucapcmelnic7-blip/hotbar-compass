package com.luca.scrambler;

import net.minecraft.util.Identifier;

import java.util.*;

/** Builds the "texture A now loads texture B" map for one seed. */
public final class TextureShuffle {
    private TextureShuffle() {}

    /** Folders never touched: fonts (keeps text readable) and trims (palettes crash if swapped). */
    private static final Set<String> NEVER = Set.of("font", "trims");

    public static boolean shouldScramble(Identifier id, boolean everything) {
        String p = id.getPath();
        if (!p.startsWith("textures/") || !p.endsWith(".png")) return false;
        String group = group(id);
        if (NEVER.contains(group)) return false;
        return everything || group.equals("item");
    }

    /** First folder after textures/, e.g. block, item, entity, gui. Textures only swap inside their group. */
    public static String group(Identifier id) {
        String rest = id.getPath().substring("textures/".length());
        int slash = rest.indexOf('/');
        return slash < 0 ? "" : rest.substring(0, slash);
    }

    public static Map<Identifier, Identifier> build(Collection<Identifier> all, long seed, boolean everything) {
        Map<String, List<Identifier>> groups = new TreeMap<>();
        for (Identifier id : all) {
            if (shouldScramble(id, everything)) groups.computeIfAbsent(group(id), g -> new ArrayList<>()).add(id);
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
