package dev.defynex.purgatory.entity;

import dev.defynex.purgatory.Ferry;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/** The long black ferry. Moved only by the server; the Ferryman stands at the stern, a passenger sits at the bow. */
public class FerryEntity extends MobEntity {
	public FerryEntity(EntityType<? extends MobEntity> type, World world) {
		super(type, world);
		setAiDisabled(true);
		setSilent(true);
		setInvulnerable(true);
		setNoGravity(true);
	}

	@Override
	public void tick() {
		super.tick();
		setBodyYaw(getYaw());
		setHeadYaw(getYaw());
	}

	@Override
	protected boolean canAddPassenger(Entity passenger) {
		return getPassengerList().size() < 3;
	}

	@Override
	protected Vec3d getPassengerAttachmentPos(Entity passenger, EntityDimensions dimensions, float scaleFactor) {
		Vec3d local = passenger instanceof FerrymanEntity ? new Vec3d(0, 0.05, -1.15)
				: getPassengerList().indexOf(passenger) <= 1 ? new Vec3d(0, -0.1, 0.35) : new Vec3d(0, -0.1, -0.6);
		return local.rotateY(-getYaw() * ((float) Math.PI / 180f));
	}

	@Override
	public @Nullable LivingEntity getControllingPassenger() { return null; }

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
