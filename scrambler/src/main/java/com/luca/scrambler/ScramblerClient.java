package com.luca.scrambler;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public class ScramblerClient implements ClientModInitializer {

    /** 0 = nothing scrambled (game start, before the first join). */
    public static volatile long seed = 0;
    /** 0 = items only, 1 = everything (sky, skins, buttons...), 2 = chaos (any size anywhere). */
    public static volatile int mode = 0;
    /** Translation key -> translation key whose text it should show. */
    public static volatile Map<String, String> nameMap = Map.of();

    private static final Path CONFIG = FabricLoader.getInstance().getConfigDir().resolve("scrambler.txt");

    @Override
    public void onInitializeClient() {
        loadConfig();

        // Every join = brand new scramble
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) ->
                client.execute(ScramblerClient::rescramble));

        // Buttons in the pause menu
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof GameMenuScreen)) return;

            Screens.getButtons(screen).add(ButtonWidget.builder(Text.literal("Rescramble"), b -> {
                rescramble();
                client.setScreen(null);
            }).dimensions(4, 4, 90, 20).build());

            Screens.getButtons(screen).add(ButtonWidget.builder(modeText(), b -> {
                mode = (mode + 1) % 3;
                saveConfig();
                b.setMessage(modeText());
                rescramble();
            }).dimensions(4, 28, 90, 20).build());
        });
    }

    private static Text modeText() {
        return Text.literal(mode == 2 ? "Mode: CHAOS" : mode == 1 ? "Mode: EVERYTHING" : "Mode: Items");
    }

    /** New random seed, new name shuffle, then reload textures. */
    public static void rescramble() {
        long s;
        do { s = new Random().nextLong(); } while (s == 0);
        seed = s;
        rebuildNames(s);
        MinecraftClient.getInstance().reloadResources();
    }

    private static void rebuildNames(long s) {
        List<String> keys = new ArrayList<>();
        for (Item item : Registries.ITEM) {
            if (item == Items.AIR) continue;
            keys.add(item.getTranslationKey());
        }
        keys = new ArrayList<>(new LinkedHashSet<>(keys)); // no duplicates
        Collections.sort(keys);
        List<String> shuffled = new ArrayList<>(keys);
        Collections.shuffle(shuffled, new Random(s ^ 0x5EEDL));
        Map<String, String> map = new HashMap<>();
        for (int i = 0; i < keys.size(); i++) map.put(keys.get(i), shuffled.get(i));
        nameMap = map;
    }

    private static void loadConfig() {
        try {
            if (Files.exists(CONFIG)) {
                String t = Files.readString(CONFIG).trim();
                if (t.equals("everything=true")) mode = 1; // older setting
                else if (t.startsWith("mode=")) mode = Math.max(0, Math.min(2, Integer.parseInt(t.substring(5).trim())));
            }
        } catch (IOException | NumberFormatException ignored) {}
    }

    private static void saveConfig() {
        try { Files.writeString(CONFIG, "mode=" + mode); } catch (IOException ignored) {}
    }
}
