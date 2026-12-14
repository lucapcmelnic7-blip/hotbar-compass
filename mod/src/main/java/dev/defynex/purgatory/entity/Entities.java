package dev.defynex.purgatory.entity;

import dev.defynex.purgatory.Purgatory;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;

public final class Entities {
	private Entities() {}

	public static final EntityType<FerrymanEntity> FERRYMAN = register("ferryman",
			EntityType.Builder.create(FerrymanEntity::new, SpawnGroup.MISC).dimensions(0.7f, 2.5f).maxTrackingRange(10).trackingTickInterval(1));
	public static final EntityType<FerryEntity> FERRY = register("ferry",
			EntityType.Builder.create(FerryEntity::new, SpawnGroup.MISC).dimensions(1.4f, 0.6f).maxTrackingRange(10).trackingTickInterval(1));

	private static <T extends net.minecraft.entity.Entity> EntityType<T> register(String name, EntityType.Builder<T> b) {
		RegistryKey<EntityType<?>> key = RegistryKey.of(RegistryKeys.ENTITY_TYPE, Identifier.of(Purgatory.MOD_ID, name));
		return Registry.register(Registries.ENTITY_TYPE, key, b.build(key));
	}

	public static void init() {
		FabricDefaultAttributeRegistry.register(FERRYMAN, MobEntity.createMobAttributes());
		FabricDefaultAttributeRegistry.register(FERRY, MobEntity.createMobAttributes());
	}
}
