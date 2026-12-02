package fr.killi.ipvelocityfix.mixin;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import fr.killi.ipvelocityfix.FixConfig;
import fr.killi.ipvelocityfix.PortalCrossing;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.teleportation.ServerTeleportationManager;

/**
 * Patch B — raycast path used by arrows and tridents.
 *
 * <p>{@code AbstractArrow.tick} does not use {@code Entity.move}: it raycasts
 * the segment {@code pos -> pos + velocity} with {@code Level.clip} and stops
 * on the first block hit. When a block sits behind a portal, the ray crosses
 * the portal plane and hits that block in <i>this</i> dimension, so the arrow
 * sticks into it and loses all velocity before Immersive Portals teleports it.
 *
 * <p>Note: we deliberately do <b>not</b> rely on Immersive Portals' own
 * {@code PortalCollisionHandler} entry to detect the portal. That entry is
 * created by the portal entity's tick, so on the exact tick where a fast
 * arrow crosses the plane it may not exist yet — which is precisely the tick
 * where the block hit happens. Instead we look up the portals directly along
 * the ray segment.
 *
 * <p>Three wraps, all only active when the movement segment crosses a
 * teleportable portal inside its area:
 * <ol>
 *   <li>The {@code Level.clip} result is turned into a miss when the hit
 *       block lies behind the portal plane (blocks in front are untouched),
 *       so {@code onHitBlock} never zeroes the velocity.</li>
 *   <li>On the server, Immersive Portals' own teleport is started directly
 *       ({@code ServerTeleportationManager.startTeleportingRegularEntity}).
 *       Waiting for IP's portal-tick eye-segment check is unreliable for fast
 *       projectiles: depending on portal/arrow tick order the check can miss
 *       its one-tick window and strand the arrow behind the portal. The
 *       queued task runs at the end of the server tick and performs the
 *       regular teleport, including the velocity transformation relative to
 *       the portal.</li>
 *   <li>The final {@code setPos} of the tick is truncated to just before the
 *       portal plane, so the arrow does not end its step inside the block
 *       behind the portal (which would stick it via the start-of-tick
 *       in-ground check) while it waits for the teleport task.</li>
 * </ol>
 */
@Mixin(AbstractArrow.class)
public abstract class AbstractArrowMixin {
    @Unique
    private static final Logger IPVELOCITYFIX_LOGGER = LoggerFactory.getLogger("ip_velocity_fix");


    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;clip(Lnet/minecraft/world/level/ClipContext;)Lnet/minecraft/world/phys/BlockHitResult;"))
    private BlockHitResult ipvelocityfix$ignoreBlockBehindPortal(Level level, ClipContext context, Operation<BlockHitResult> original) {
        BlockHitResult hit = original.call(level, context);

        Vec3 from = context.getFrom();
        Vec3 to = context.getTo();
        Portal portal = ipvelocityfix$findCrossedPortal(level, from, to);
        if (portal == null) {
            return hit;
        }

        if (level instanceof ServerLevel serverLevel && FixConfig.TRIGGER_PORTAL_TELEPORT.get()) {
            ServerTeleportationManager.of(serverLevel.getServer())
                    .startTeleportingRegularEntity(portal, (Entity) (Object) this);
            if (FixConfig.debugLogging()) {
                IPVELOCITYFIX_LOGGER.info("[ip_velocity_fix] starting IP teleport for projectile segment {} -> {} through portal at {}",
                        from, to, portal.getOriginPos());
            }
        }

        if (FixConfig.IGNORE_BLOCK_HIT_BEHIND_PORTAL.get() && hit.getType() != HitResult.Type.MISS && PortalCrossing.crossesPortalBeforeHit(portal, from, to, hit.getLocation())) {
            if (FixConfig.debugLogging()) {
                IPVELOCITYFIX_LOGGER.info("[ip_velocity_fix] ignoring block hit at {}: segment {} -> {} crosses portal at {} before the hit, preserving projectile velocity",
                        hit.getLocation(), from, to, portal.getOriginPos());
            }
            return BlockHitResult.miss(to, hit.getDirection(), BlockPos.containing(to));
        }
        return hit;
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/projectile/AbstractArrow;setPos(DDD)V"))
    private void ipvelocityfix$stopAtPortalPlane(AbstractArrow entity, double x, double y, double z, Operation<Void> original) {
        if (!FixConfig.STOP_BEFORE_PORTAL_PLANE.get()) {
            original.call(entity, x, y, z);
            return;
        }
        Vec3 from = entity.position();
        Vec3 to = new Vec3(x, y, z);
        if (from.distanceToSqr(to) > 1.0e-8) {
            Portal portal = ipvelocityfix$findCrossedPortal(entity.level(), from, to);
            if (portal != null) {
                Vec3 crossing = PortalCrossing.crossingPoint(portal, from, to);
                if (crossing != null) {
                    // Stop slightly BEFORE the plane, not on it: IP teleports
                    // projectiles when the eye segment lastPos -> pos+velocity
                    // crosses the portal shape, and a segment starting exactly
                    // on the plane does not count as crossing it.
                    double segLen = from.distanceTo(to);
                    double t = segLen > 0.0 ? from.distanceTo(crossing) / segLen : 0.0;
                    Vec3 stop = from.lerp(to, Math.max(0.0, t - 0.1));
                    if (FixConfig.debugLogging()) {
                        IPVELOCITYFIX_LOGGER.info("[ip_velocity_fix] stopping projectile just before portal plane at {} (crossing {}, step {} -> {}), waiting for IP teleport with velocity {}",
                                stop, crossing, from, to, entity.getDeltaMovement());
                    }
                    original.call(entity, stop.x, stop.y, stop.z);
                    return;
                }
            }
        }
        original.call(entity, x, y, z);
    }

    @Unique
    private Portal ipvelocityfix$findCrossedPortal(Level level, Vec3 from, Vec3 to) {
        AABB segmentBox = new AABB(from, to).inflate(1.0);
        List<Portal> portals = level.getEntitiesOfClass(Portal.class, segmentBox);
        for (Portal portal : portals) {
            if (portal.isTeleportable() && PortalCrossing.crossingPoint(portal, from, to) != null) {
                return portal;
            }
        }
        return null;
    }
}
