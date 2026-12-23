package dev.luca.deflink.mixin;

import dev.luca.deflink.pvp.Fights;
import dev.luca.deflink.util.Safe;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.entity.Entity;
import net.minecraft.network.packet.s2c.play.EntityAnimationS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityDamageS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityStatusS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hits, crits and totems, for the fight recap. Only listens; nothing is changed or sent. */
@Mixin(ClientPlayNetworkHandler.class)
public class FightPacketsMixin {
	@Inject(method = "onEntityDamage", at = @At("TAIL"), require = 0)
	private void deflink$damage(EntityDamageS2CPacket p, CallbackInfo ci) {
		Safe.run("fight recap", () -> Fights.onDamage(p.entityId(), p.sourceType(), p.sourceCauseId(), p.sourceDirectId()));
	}

	@Inject(method = "onEntityAnimation", at = @At("TAIL"), require = 0)
	private void deflink$crit(EntityAnimationS2CPacket p, CallbackInfo ci) {
		if (p.getAnimationId() == EntityAnimationS2CPacket.CRIT) Safe.run("fight recap", () -> Fights.onCrit(p.getEntityId()));
	}

	@Inject(method = "onEntityStatus", at = @At("TAIL"), require = 0)
	private void deflink$pop(EntityStatusS2CPacket p, CallbackInfo ci) {
		if (p.getStatus() != 35) return;
		Safe.run("fight recap", () -> {
			MinecraftClient mc = MinecraftClient.getInstance();
			Entity e = mc.world == null ? null : p.getEntity(mc.world);
			if (e != null) Fights.onPop(e.getId());
		});
	}
}
