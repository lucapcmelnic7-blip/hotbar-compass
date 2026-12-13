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
    /** Folders where any size can swap with any size (they're drawn stretched, so nothing breaks). */
    private static final Set<String> ANY_SIZE = Set.of("item", "gui/sprites", "environment", "particle", "mob_effect", "painting", "entity", "misc");

    public static boolean shouldScramble(Identifier id, int mode) {
        String p = id.getPath();
        if (!p.startsWith("textures/") || !p.endsWith(".png")) return false;
        String group = group(id);
        if (NEVER.contains(group)) return false;
        for (String pre : NEVER_PREFIX) if (p.startsWith(pre)) return false;
        return mode > 0 || group.equals("item");
    }

    /** First folder after textures/, e.g. block, item, entity, gui. Textures only swap inside their group. */
    public static String group(Identifier id) {
        String rest = id.getPath().substring("textures/".length());
        int slash = rest.indexOf('/');
        return slash < 0 ? "" : rest.substring(0, slash);
    }

    /** Width and height straight from the PNG header (cheap: reads 24 bytes), or -1 if unreadable. */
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

    /**
     * Mode 0 (Items): items only. Mode 1 (Everything): every folder; sky, GUI sprites (buttons...),
     * entities, particles etc. swap with any size, blocks and plain GUI screens only with the same size.
     * Mode 2 (Chaos): any size everywhere.
     */
    public static Map<Identifier, Identifier> build(Map<Identifier, Resource> all, long seed, int mode) {
        Map<String, List<Identifier>> groups = new TreeMap<>();
        List<Identifier> squares = new ArrayList<>(); // square block/item/entity pictures, for the sky
        for (Map.Entry<Identifier, Resource> en : all.entrySet()) {
            Identifier id = en.getKey();
            if (!shouldScramble(id, mode)) continue;
            long sz = size(en.getValue());
            if (sz < 0) continue;
            String g = group(id);
            String key = id.getPath().startsWith("textures/gui/sprites/") ? "gui/sprites" : g;
            boolean anySize = mode == 2 || ANY_SIZE.contains(key) || key.equals("item");
            groups.computeIfAbsent(anySize ? key : key + "@" + sz, k -> new ArrayList<>()).add(id);
            if (mode > 0 && (sz >>> 32) == (sz & 0xFFFFFFFFL) && (g.equals("block") || g.equals("item"))) squares.add(id);
        }
        Map<Identifier, Identifier> map = new HashMap<>();
        for (Map.Entry<String, List<Identifier>> e : groups.entrySet()) {
            List<Identifier> ids = e.getValue();
            ids.sort(Comparator.comparing(Identifier::toString));
            List<Identifier> shuffled = new ArrayList<>(ids);
            Collections.shuffle(shuffled, new Random(seed ^ e.getKey().hashCode()));
            for (int i = 0; i < ids.size(); i++) map.put(ids.get(i), shuffled.get(i));
        }
        // the sky: sun, moon, clouds, end sky, rain and snow can also become any block or item
        if (mode > 0 && !squares.isEmpty()) {
            squares.sort(Comparator.comparing(Identifier::toString));
            Random r = new Random(seed ^ 0x5C1EL);
            List<Identifier> sky = new ArrayList<>(groups.getOrDefault("environment", List.of()));
            sky.sort(Comparator.comparing(Identifier::toString));
            for (Identifier id : sky) if (r.nextInt(3) != 0) map.put(id, squares.get(r.nextInt(squares.size())));
        }
        return map;
    }

    /**
     * Sounds (Everything/Chaos): every sound plays some other random sound. Music and music discs
     * only swap with each other, so a click never turns into a 3 minute song.
     */
    public static void addSounds(Map<Identifier, Identifier> map, Collection<Identifier> all, long seed, int mode) {
        if (mode == 0) return;
        List<Identifier> songs = new ArrayList<>(), rest = new ArrayList<>();
        for (Identifier id : all) {
            String p = id.getPath();
            if (!p.startsWith("sounds/") || !p.endsWith(".ogg")) continue;
            (p.startsWith("sounds/music/") || p.startsWith("sounds/records/") ? songs : rest).add(id);
        }
        for (List<Identifier> ids : List.of(songs, rest)) {
            ids.sort(Comparator.comparing(Identifier::toString));
            List<Identifier> sh = new ArrayList<>(ids);
            Collections.shuffle(sh, new Random(seed ^ 0x50D5L ^ ids.size()));
            for (int i = 0; i < ids.size(); i++) map.put(ids.get(i), sh.get(i));
        }
    }

    /** Skins a player can be given (player-shaped 64x64 textures). */
    public static final List<Identifier> SKINS = new ArrayList<>();

    static {
        for (String n : List.of("alex", "ari", "efe", "kai", "makena", "noor", "steve", "sunny", "zuri"))
            for (String t : List.of("wide", "slim")) SKINS.add(Identifier.ofVanilla("textures/entity/player/" + t + "/" + n + ".png"));
        SKINS.add(Identifier.ofVanilla("textures/entity/zombie/zombie.png"));
        SKINS.add(Identifier.ofVanilla("textures/entity/zombie/husk.png"));
        SKINS.add(Identifier.ofVanilla("textures/entity/zombie/drowned.png"));
    }

    /** The skin a player gets this round (same player = same new skin until the next scramble). */
    public static Identifier skinFor(Identifier original, long seed) {
        long h = original.toString().hashCode() * 0x9E3779B97F4A7C15L ^ seed;
        return SKINS.get((int) Math.floorMod(h ^ (h >>> 29), (long) SKINS.size()));
    }
}
