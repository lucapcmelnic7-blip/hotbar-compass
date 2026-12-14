package dev.defynex.purgatory.entity;

import dev.defynex.purgatory.Ferry;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.world.World;

/** The Ferryman: tall, hooded, silent. Never walks; he only rows. */
public class FerrymanEntity extends MobEntity {
	private static final TrackedData<Boolean> ROWING = DataTracker.registerData(FerrymanEntity.class, TrackedDataHandlerRegistry.BOOLEAN);

	public FerrymanEntity(EntityType<? extends MobEntity> type, World world) {
		super(type, world);
		setAiDisabled(true);
		setSilent(true);
		setInvulnerable(true);
		setNoGravity(true);
	}

	@Override
	protected void initDataTracker(DataTracker.Builder builder) {
		super.initDataTracker(builder);
		builder.add(ROWING, false);
	}

	public boolean isRowing() { return dataTracker.get(ROWING); }

	public void setRowing(boolean v) { dataTracker.set(ROWING, v); }

	@Override
	protected ActionResult interactMob(PlayerEntity player, Hand hand) {
		if (player instanceof ServerPlayerEntity p) Ferry.talk(p);
		return ActionResult.SUCCESS;
	}

	@Override
	public boolean isPushable() { return false; }

	@Override
	public boolean cannotDespawn() { return true; }
}
