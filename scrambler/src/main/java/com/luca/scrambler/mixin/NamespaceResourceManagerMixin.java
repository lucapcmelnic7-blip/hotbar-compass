package com.luca.scrambler.mixin;

import com.luca.scrambler.ScramblerClient;
import com.luca.scrambler.TextureShuffle;
import net.minecraft.resource.NamespaceResourceManager;
import net.minecraft.resource.Resource;
import net.minecraft.resource.ResourceType;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Texture scrambling. When the game asks for texture A it secretly gets texture B
 * (including B's .mcmeta, so animations and GUI slicing come along).
 * Works for atlases (blocks, items, GUI sprites...) and on-demand textures (entities, screens...).
 */
@Mixin(NamespaceResourceManager.class)
public abstract class NamespaceResourceManagerMixin {
    @Shadow @Final private ResourceType type;

    @Shadow public abstract Optional<Resource> getResource(Identifier id);
    @Shadow public abstract Map<Identifier, Resource> findResources(String startingPath, Predicate<Identifier> allowedPathPredicate);

    /** Stops our hooks from scrambling our own internal lookups. */
    @Unique private static final ThreadLocal<Boolean> scrambler$bypass = ThreadLocal.withInitial(() -> false);

    @Unique private volatile Map<Identifier, Identifier> scrambler$map;
    @Unique private volatile long scrambler$mapSeed;
    @Unique private volatile int scrambler$mapMode;

    @Unique
    private Map<Identifier, Identifier> scrambler$map() {
        long seed = ScramblerClient.seed;
        int mode = ScramblerClient.mode;
        if (seed == 0 || type != ResourceType.CLIENT_RESOURCES) return Map.of();
        Map<Identifier, Identifier> m = scrambler$map;
        if (m != null && scrambler$mapSeed == seed && scrambler$mapMode == mode) return m;
        synchronized (this) {
            if (scrambler$map != null && scrambler$mapSeed == seed && scrambler$mapMode == mode) return scrambler$map;
            scrambler$bypass.set(true);
            try {
                Map<Identifier, Resource> all = findResources("textures", id -> id.getPath().endsWith(".png"));
                m = new HashMap<>(TextureShuffle.build(all, seed, mode));
                if (mode > 0) {
                    try {
                        TextureShuffle.addSounds(m, findResources("sounds", id -> id.getPath().endsWith(".ogg")).keySet(), seed, mode);
                    } catch (Throwable ignored) {
                    }
                }
            } catch (Throwable t) {
                m = Map.of(); // can't build a shuffle: show normal textures instead of failing
            } finally {
                scrambler$bypass.set(false);
            }
            scrambler$mapSeed = seed;
            scrambler$mapMode = mode;
            scrambler$map = m;
            return m;
        }
    }

    @Unique
    private Optional<Resource> scrambler$original(Identifier id) {
        scrambler$bypass.set(true);
        try { return getResource(id); } finally { scrambler$bypass.set(false); }
    }

    @Inject(method = "getResource", at = @At("HEAD"), cancellable = true)
    private void scrambler$getResource(Identifier id, CallbackInfoReturnable<Optional<Resource>> cir) {
        if (scrambler$bypass.get()) return;
        try {
            Identifier source = scrambler$map().get(id);
            if (source == null || source.equals(id)) return;
            Optional<Resource> swapped = scrambler$original(source);
            if (swapped.isPresent()) cir.setReturnValue(swapped);
        } catch (Throwable ignored) {
            // something odd: just load the real texture
        }
    }

    @Inject(method = "findResources", at = @At("RETURN"), cancellable = true)
    private void scrambler$findResources(String startingPath, Predicate<Identifier> allowedPathPredicate,
                                         CallbackInfoReturnable<Map<Identifier, Resource>> cir) {
        if (scrambler$bypass.get()) return;
        Map<Identifier, Identifier> map;
        try { map = scrambler$map(); } catch (Throwable t) { return; }
        if (map.isEmpty()) return;
        Map<Identifier, Resource> original = cir.getReturnValue();
        Map<Identifier, Resource> out = new HashMap<>(original);
        boolean changed = false;
        for (Identifier id : original.keySet()) {
            Identifier source = map.get(id);
            if (source == null || source.equals(id)) continue;
            Resource r = original.get(source);
            if (r == null) r = scrambler$original(source).orElse(null);
            if (r != null) { out.put(id, r); changed = true; }
        }
        if (changed) cir.setReturnValue(out);
    }
}
