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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.portal.Portal;

/**
 * Attack / interact with an entity seen through a portal.
 *
 * <p>Vanilla {@code ServerGamePacketListenerImpl.handleInteract} resolves the
 * entity id in the player's own level only, so an entity behind a
 * cross-dimension portal is never found. When the id resolves to a player's
 * reach through a portal to another level, this performs the action there:
 * {@code player.attack} for attacks, {@code interact} / {@code interactAt} for
 * uses.
 *
 * <p>Both the reach check and the knockback need positions projected through
 * the portal. Vanilla computes the knockback direction from raw world
 * coordinates ({@code LivingEntity.hurt}), which across dimensions is a
 * meaningless vector and throws the mob sideways; it is replaced with the
 * direction measured through the portal.
 *
 * <p>Entity ids are per-level, so a same-id entity may exist in the player's
 * level. Vanilla keeps priority for it while it is in normal reach.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerInteractThroughPortalMixin {
    private static final Logger IPVELOCITYFIX_LOGGER = LoggerFactory.getLogger("ip_velocity_fix");
    private static final double PORTAL_SEARCH_RADIUS = 64.0;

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
        Portal usedPortal = null;
        Vec3 foundSelfPos = null;
        double bestDistance = Double.MAX_VALUE;
        for (ServerLevel level : player.server.getAllLevels()) {
            if (level == playerLevel) {
                continue;
            }
            Entity candidate = packet.getTarget(level);
            if (candidate == null) {
                continue;
            }
            Portal portal = PortalSight
                    .findPortalTo(playerLevel, player.position(), candidate.level(), PORTAL_SEARCH_RADIUS)
                    .orElse(null);
            if (portal == null) {
                continue;
            }
            Vec3 selfPos = portal.transformPoint(player.position());
            double distance = selfPos.distanceTo(candidate.position());
            if (distance < bestDistance) {
                bestDistance = distance;
                found = candidate;
                usedPortal = portal;
                foundSelfPos = selfPos;
            }
        }
        if (found == null) {
            if (FixConfig.debugLogging()) {
                IPVELOCITYFIX_LOGGER.info(
                        "[ip_velocity_fix] [crossPortal] dropped interact: no linked entity for the packet id");
            }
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
        final Vec3 selfPos = foundSelfPos;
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
                if (!(target instanceof LivingEntity living)) {
                    player.attack(target);
                    return;
                }
                Vec3 velocityBefore = living.getDeltaMovement();
                player.attack(living);
                ipvelocityfix$correctKnockback(living, velocityBefore, selfPos);
            }
        });
        ci.cancel();
    }

    /**
     * Replaces the knockback {@code LivingEntity.hurt} derived from raw
     * coordinates with the same push along the direction the player faces
     * through the portal.
     *
     * <p>{@code knockback(strength, x, z)} subtracts {@code (x, z)} from the
     * velocity, so — like {@code hurt} with {@code source - self} — the
     * arguments are the direction from the target toward the attacker:
     * {@code selfPos - target}. Passing the inverse pushed the mob toward the
     * player instead of away.
     */
    private static void ipvelocityfix$correctKnockback(LivingEntity target, Vec3 velocityBefore, Vec3 selfPos) {
        Vec3 towardAttacker = new Vec3(selfPos.x - target.getX(), 0.0, selfPos.z - target.getZ());
        if (towardAttacker.lengthSqr() < 1.0E-4) {
            return;
        }
        target.setDeltaMovement(velocityBefore);
        target.knockback(0.4, towardAttacker.x, towardAttacker.z);
        target.hurtMarked = true;
    }
}
