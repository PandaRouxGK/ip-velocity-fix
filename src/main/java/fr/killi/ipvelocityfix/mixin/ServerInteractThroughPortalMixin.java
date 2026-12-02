package fr.killi.ipvelocityfix.mixin;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import fr.killi.ipvelocityfix.FixConfig;
import fr.killi.ipvelocityfix.PortalSight;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.IPGlobal;
import qouteall.imm_ptl.core.IPMcHelper;

/**
 * Attack / interact with an entity seen through a portal.
 *
 * <p>Vanilla {@code ServerGamePacketListenerImpl.handleInteract} resolves the
 * entity id in the player's own level only, so an entity behind a
 * cross-dimension portal is never found. When the id resolves to an entity in
 * another level that a portal brings within entity-interaction reach, this
 * performs the action there: {@code player.attack} for attacks,
 * {@code interact} / {@code interactAt} for uses.
 *
 * <p>Entity ids are per-level, so a same-id entity may exist in the player's
 * level. Vanilla keeps priority for it while it is in normal reach; the
 * cross-portal entity is only used when the local one is out of reach.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerInteractThroughPortalMixin {
    private static final Logger IPVELOCITYFIX_LOGGER = LoggerFactory.getLogger("ip_velocity_fix");

    @Shadow
    public ServerPlayer player;

    @Inject(method = "handleInteract", at = @At("HEAD"), cancellable = true)
    private void ipvelocityfix$interactThroughPortal(ServerboundInteractPacket packet, CallbackInfo ci) {
        if (!FixConfig.ENTITY_ATTACK_THROUGH_PORTAL.get()) {
            return;
        }
        ServerLevel playerLevel = player.serverLevel();
        Entity localTarget = packet.getTarget(playerLevel);
        double reach = player.entityInteractionRange() + 1.0;
        if (localTarget != null && localTarget.position().distanceTo(player.position()) <= reach) {
            return;
        }

        Entity found = null;
        double bestDistance = Double.MAX_VALUE;
        for (ServerLevel level : player.server.getAllLevels()) {
            if (level == playerLevel) {
                continue;
            }
            Entity candidate = packet.getTarget(level);
            if (candidate == null) {
                continue;
            }
            double distance = PortalSight.distanceThroughPortal(playerLevel, player.position(),
                    candidate.level(), candidate.position());
            if (distance < bestDistance) {
                bestDistance = distance;
                found = candidate;
            }
        }
        if (found == null) {
            return;
        }
        if (bestDistance > reach) {
            if (FixConfig.debugLogging()) {
                IPVELOCITYFIX_LOGGER.info(
                        "[ip_velocity_fix] [crossPortal] dropped interact on {}: {} blocks through portal (reach {})",
                        found.getName().getString(), String.format("%.2f", bestDistance),
                        String.format("%.2f", reach));
            }
            return;
        }
        final Entity target = found;
        boolean linked = IPMcHelper.getNearbyPortals(player, IPGlobal.maxNormalPortalRadius)
                .anyMatch(portal -> portal.getDestDim() == target.level().dimension());
        if (!linked) {
            if (FixConfig.debugLogging()) {
                IPVELOCITYFIX_LOGGER.info(
                        "[ip_velocity_fix] [crossPortal] dropped interact on {}: no portal to {}",
                        target.getName().getString(), target.level().dimension().location());
            }
            return;
        }
        player.resetLastActionTime();
        player.setShiftKeyDown(packet.isUsingSecondaryAction());
        if (!target.level().getWorldBorder().isWithinBounds(target.blockPosition())) {
            ci.cancel();
            return;
        }
        if (FixConfig.debugLogging()) {
            IPVELOCITYFIX_LOGGER.info(
                    "[ip_velocity_fix] [crossPortal] interact through portal: {} -> {} in {} ({} blocks)",
                    player.getGameProfile().getName(), target.getName().getString(),
                    target.level().dimension().location(), String.format("%.2f", bestDistance));
        }
        packet.dispatch(new ServerboundInteractPacket.Handler() {
            @Override
            public void onInteraction(InteractionHand hand) {
                target.interact(player, hand);
            }

            @Override
            public void onInteraction(InteractionHand hand, Vec3 location) {
                target.interactAt(player, location, hand);
            }

            @Override
            public void onAttack() {
                player.attack(target);
            }
        });
        ci.cancel();
    }
}
