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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.IPGlobal;
import qouteall.imm_ptl.core.IPMcHelper;

/**
 * Attack / interact with an entity seen through a portal.
 *
 * <p>Vanilla {@code ServerGamePacketListenerImpl.handleInteract} resolves
 * the entity id in the player's own level only, so an entity behind a
 * cross-dimension portal is never found. When the id is not in the player's
 * level, this searches the other levels for it and, if a portal brings the
 * player within entity-interaction reach of it (portal-transformed
 * distance), performs the action there: {@code player.attack} for attacks,
 * {@code entity.interact} / {@code interactAt} for uses.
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
        if (packet.getTarget(playerLevel) != null) {
            return;
        }
        Entity found = null;
        for (ServerLevel level : player.server.getAllLevels()) {
            if (level == playerLevel) {
                continue;
            }
            found = packet.getTarget(level);
            if (found != null) {
                break;
            }
        }
        if (found == null) {
            return;
        }
        final Entity target = found;
        double dist = PortalSight.distanceThroughPortal(playerLevel, player.position(),
                target.level(), target.position());
        if (dist > player.entityInteractionRange() + 1.0) {
            return;
        }
        // Must actually go through a nearby portal, not just any dimension.
        boolean nearPortal = IPMcHelper.getNearbyPortals(player, IPGlobal.maxNormalPortalRadius)
                .anyMatch(portal -> portal.getDestDim() == target.level().dimension());
        if (!nearPortal) {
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
                    "[ip_velocity_fix] [crossPortal] interact through portal: {} -> {} in {} (dist {})",
                    player.getGameProfile().getName(), target.getName().getString(),
                    target.level().dimension().location(), dist);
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
