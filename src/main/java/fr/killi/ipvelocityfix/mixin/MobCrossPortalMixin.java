package fr.killi.ipvelocityfix.mixin;

import java.util.Comparator;

import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import fr.killi.ipvelocityfix.FixConfig;
import fr.killi.ipvelocityfix.PortalSight;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.IPMcHelper;
import qouteall.imm_ptl.core.chunk_loading.ImmPtlChunkTracking;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.teleportation.ServerTeleportationManager;

/**
 * Mobs that attack a player on the other side of a cross-dimension portal.
 *
 * <p>Line of sight and range alone are not enough: {@code NearestAttackableTargetGoal}
 * searches a box around the mob in the mob's own level, so a player in another
 * level is never even a candidate, and the melee goal compares raw
 * coordinates. This does the acquisition itself for hostile mobs: every ten
 * ticks, a monster without a same-level target looks for a player on the other
 * side of a nearby portal, within follow range measured through that portal and
 * in clear sight through it, and takes it as target.
 *
 * <p>The target cannot be left to vanilla: {@code MeleeAttackGoal.stop()} clears
 * it as soon as the goal sees a target outside its restriction, every tick.
 * The target is therefore also kept here, re-applied after the AI ran, and the
 * mob is walked through the portal plane, where Immersive Portals teleports it.
 */
@Mixin(Mob.class)
public abstract class MobCrossPortalMixin {
    private static final Logger IPVELOCITYFIX_LOGGER = LoggerFactory.getLogger("ip_velocity_fix");
    private static final int SEARCH_INTERVAL = 10;
    private static final double PORTAL_SEARCH_RADIUS = 32.0;

    @Unique
    private int ipvelocityfix$nextCrossPortalSearch;

    @Unique
    @Nullable
    private Portal ipvelocityfix$crossPortal;

    @Unique
    @Nullable
    private LivingEntity ipvelocityfix$crossPortalTarget;

    @Unique
    private int ipvelocityfix$lastForcedTeleportTick = -100;

    @Inject(method = "isWithinMeleeAttackRange", at = @At("HEAD"), cancellable = true)
    private void ipvelocityfix$meleeRangeThroughPortal(LivingEntity target, CallbackInfoReturnable<Boolean> cir) {
        if (!FixConfig.MOB_TARGET_THROUGH_PORTAL.get()) {
            return;
        }
        final Mob self = (Mob) (Object) this;
        if (self.level() == target.level()) {
            return;
        }
        double distance = PortalSight.distanceThroughPortal(self.level(), self.position(),
                target.level(), target.position());
        if (distance < 2.5) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "serverAiStep", at = @At("HEAD"))
    private void ipvelocityfix$acquireCrossPortalTarget(CallbackInfo ci) {
        if (!FixConfig.MOB_TARGET_THROUGH_PORTAL.get()) {
            return;
        }
        final Mob self = (Mob) (Object) this;
        if (!(self.level() instanceof ServerLevel server)) {
            return;
        }
        if (FixConfig.debugLogging() && self.tickCount % 20 == 0) {
            ipvelocityfix$logTrackingState(self);
        }
        LivingEntity current = self.getTarget();
        if (current != null && current.isAlive() && current.level() == self.level()) {
            // Normal same-level combat: leave it alone.
            ipvelocityfix$crossPortal = null;
            ipvelocityfix$crossPortalTarget = null;
            return;
        }
        if (self.tickCount < ipvelocityfix$nextCrossPortalSearch) {
            return;
        }
        ipvelocityfix$nextCrossPortalSearch = self.tickCount + SEARCH_INTERVAL;

        if (!(self instanceof Monster)) {
            return;
        }
        if (server.getDifficulty() == Difficulty.PEACEFUL) {
            return;
        }

        double followRange = Math.min(self.getAttributeValue(Attributes.FOLLOW_RANGE), 32.0);
        StringBuilder searchLog = FixConfig.debugLogging()
                ? new StringBuilder(String.format("search: %s at (%.1f, %.1f, %.1f) in %s, followRange=%.1f, ",
                        self.getName().getString(), self.getX(), self.getY(), self.getZ(),
                        self.level().dimension().location(), followRange))
                : null;
        int portalCount = 0;
        for (Portal portal : IPMcHelper.getNearbyPortals(self, PORTAL_SEARCH_RADIUS).toList()) {
            portalCount++;
            if (!portal.isInteractable()) {
                if (searchLog != null) {
                    searchLog.append("portal not interactable; ");
                }
                continue;
            }
            ServerLevel destination = server.getServer().getLevel(portal.getDestDim());
            if (destination == null) {
                if (searchLog != null) {
                    searchLog.append("no destination level; ");
                }
                continue;
            }
            for (ServerPlayer candidate : destination.players()) {
                if (candidate.isSpectator() || candidate.isCreative() || !self.canAttack(candidate)) {
                    if (searchLog != null) {
                        searchLog.append(String.format("player %s rejected (spectator=%s creative=%s canAttack=%s); ",
                                candidate.getGameProfile().getName(), candidate.isSpectator(),
                                candidate.isCreative(), self.canAttack(candidate)));
                    }
                    continue;
                }
                double projectedDistance = portal.transformPoint(self.position())
                        .distanceTo(candidate.position());
                if (projectedDistance > followRange) {
                    if (searchLog != null) {
                        searchLog.append(String.format("player %s too far through portal (%.1f); ",
                                candidate.getGameProfile().getName(), projectedDistance));
                    }
                    continue;
                }
                if (!PortalSight.hasLineOfSightThroughPortal(self.level(), self.getEyePosition(),
                        candidate.level(), candidate.getEyePosition())) {
                    if (searchLog != null) {
                        searchLog.append(String.format("player %s no line of sight through portal; ",
                                candidate.getGameProfile().getName()));
                    }
                    continue;
                }
                self.setTarget(candidate);
                ipvelocityfix$crossPortal = portal;
                ipvelocityfix$crossPortalTarget = candidate;
                if (searchLog != null) {
                    searchLog.append("ACQUIRED");
                }
                if (FixConfig.debugLogging()) {
                    IPVELOCITYFIX_LOGGER.info(
                            "[ip_velocity_fix] [crossPortal] {} acquired {} through portal to {} "
                                    + "from ({}, {}, {}) in {}",
                            self.getName().getString(), candidate.getGameProfile().getName(),
                            portal.getDestDim().location(),
                            String.format("%.1f", self.getX()), String.format("%.1f", self.getY()),
                            String.format("%.1f", self.getZ()), self.level().dimension().location());
                }
                return;
            }
        }
        if (searchLog != null) {
            IPVELOCITYFIX_LOGGER.info("[ip_velocity_fix] [crossPortal] {} (portals={})",
                    searchLog, portalCount);
        }
    }

    /**
     * Debug: whether Immersive Portals thinks players receive this mob's chunk.
     * Entity spawn packets are only paired through {@code ImmPtlChunkTracking}
     * watch records, so a missing record (or one not loaded to the player)
     * means that client never learns the mob exists, however the portal looks.
     * Logged from the AI step, so a mob that does not tick logs nothing: that
     * alone says its chunk is not entity-ticking on the server.
     */
    @Unique
    private static void ipvelocityfix$logTrackingState(Mob self) {
        var records = ImmPtlChunkTracking.getWatchRecordForChunk(
                self.level().dimension(), self.chunkPosition().x, self.chunkPosition().z);
        StringBuilder detail = new StringBuilder();
        LivingEntity target = self.getTarget();
        if (target != null) {
            detail.append("target=").append(target.getName().getString()).append('@')
                    .append(target.level().dimension().location());
        } else {
            detail.append("target=none");
        }
        if (records != null) {
            for (var entry : records.entrySet()) {
                detail.append("; watcher ").append(entry.getKey().getGameProfile().getName())
                        .append(" distanceToSource=").append(entry.getValue().distanceToSource)
                        .append(" loadedToPlayer=").append(entry.getValue().isLoadedToPlayer);
            }
        }
        IPVELOCITYFIX_LOGGER.info(
                "[ip_velocity_fix] [crossPortal] tracking {} chunk ({},{}) in {} tick={} [{}]",
                self.getName().getString(), self.chunkPosition().x, self.chunkPosition().z,
                self.level().dimension().location(), self.tickCount,
                records == null || records.isEmpty() ? detail + "; no watch record" : detail);
    }

    @Inject(method = "serverAiStep", at = @At("RETURN"))
    private void ipvelocityfix$walkToPortal(CallbackInfo ci) {
        if (!FixConfig.MOB_TARGET_THROUGH_PORTAL.get()) {
            return;
        }
        final Mob self = (Mob) (Object) this;
        if (self.isRemoved()) {
            // Immersive Portals recreated us on the other side: the new copy
            // drives itself from now on.
            Portal crossed = ipvelocityfix$crossPortal;
            if (FixConfig.debugLogging() && crossed != null) {
                IPVELOCITYFIX_LOGGER.info(
                        "[ip_velocity_fix] [crossPortal] {} crossed through portal to {}",
                        self.getName().getString(), crossed.getDestDim().location());
            }
            ipvelocityfix$crossPortal = null;
            ipvelocityfix$crossPortalTarget = null;
            return;
        }
        LivingEntity target = ipvelocityfix$crossPortalTarget;
        if (target == null || !target.isAlive() || target.level() == self.level()) {
            // Crossed over (or lost it): let the normal AI drive.
            ipvelocityfix$crossPortal = null;
            ipvelocityfix$crossPortalTarget = null;
            return;
        }
        // The melee goal drops a target it cannot reach with raw coordinates,
        // every tick; putting it back keeps the mob aggressive and able to
        // attack as soon as it is on the other side.
        if (self.getTarget() != target) {
            self.setTarget(target);
        }


        Portal portal = ipvelocityfix$crossPortal;
        if (portal == null || portal.isRemoved() || portal.getDestDim() != target.level().dimension()) {
            portal = IPMcHelper.getNearbyPortals(self, PORTAL_SEARCH_RADIUS)
                    .filter(p -> p.isInteractable() && p.getDestDim() == target.level().dimension())
                    .min(Comparator.comparingDouble(p -> p.getDistanceToNearestPointInPortal(self.position())))
                    .orElse(null);
            ipvelocityfix$crossPortal = portal;
        }
        if (portal == null) {
            return;
        }

        // Walk at feet level, in the middle of the portal: navigating to the
        // portal origin (its centre, often well above the ground) declares the
        // path done several blocks short of the plane, and the mob stands
        // there instead of reaching it.
        Vec3 origin = portal.getOriginPos();
        Vec3 waypoint = new Vec3(origin.x, self.getY(), origin.z);
        double distance = portal.getDistanceToNearestPointInPortal(self.position());
        if (distance < 4.0) {
            // Aim past the plane: Immersive Portals teleports the mob once it
            // walks through, and stopping in front of it would leave it there.
            Vec3 normal = portal.getNormal();
            Vec3 approach = self.position().subtract(origin).dot(normal) >= 0.0 ? normal : normal.scale(-1.0);
            waypoint = waypoint.subtract(approach.scale(1.5));
        }
        // Immersive Portals only teleports an entity whose eye segment crossed
        // the portal shape during its last move. A mob that reaches the plane
        // and stops (navigation done) never crosses it, so it stands at the
        // portal forever. Once it is on the plane, start IP's own teleport
        // directly instead of waiting for a crossing that will not happen.
        if ((distance < 1.0 || (self.getNavigation().isDone() && distance < 4.0))
                && self.tickCount - ipvelocityfix$lastForcedTeleportTick > 30
                && self.level() instanceof ServerLevel serverLevel && serverLevel.getServer() != null) {
            ipvelocityfix$lastForcedTeleportTick = self.tickCount;
            ServerTeleportationManager.of(serverLevel.getServer())
                    .startTeleportingRegularEntity(portal, self);
            if (FixConfig.debugLogging()) {
                IPVELOCITYFIX_LOGGER.info(
                        "[ip_velocity_fix] [crossPortal] {} forcing teleport through portal to {}",
                        self.getName().getString(), portal.getDestDim().location());
            }
        }
        self.getNavigation().moveTo(waypoint.x, waypoint.y, waypoint.z, 1.0);
        if (FixConfig.debugLogging() && self.tickCount % 20 == 0) {
            IPVELOCITYFIX_LOGGER.info(
                    "[ip_velocity_fix] [crossPortal] {} walking to portal: {} blocks away, navDone={}, "
                            + "in {} at ({}, {}, {})",
                    self.getName().getString(), String.format("%.2f", distance),
                    self.getNavigation().isDone(), self.level().dimension().location(),
                    String.format("%.1f", self.getX()), String.format("%.1f", self.getY()),
                    String.format("%.1f", self.getZ()));
        }
    }
}
