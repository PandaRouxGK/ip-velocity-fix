package fr.killi.ipvelocityfix.mixin;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.util.block.BlockRayTrace;

import fr.killi.ipvelocityfix.FixConfig;
import fr.killi.ipvelocityfix.PortalCrossing;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.portal.Portal;

/**
 * TACZ bullets ({@code EntityKineticBullet}) through Immersive Portals.
 *
 * <p>TACZ does not use vanilla projectile movement at all:
 * <ul>
 *   <li>{@code onBulletTick} (server side) raycasts {@code pos -> pos + velocity}
 *       with its own {@link BlockRayTrace#rayTraceBlocks} and resolves the hit,
 *       which discards the bullet when a block sits behind the portal;</li>
 *   <li>{@code tick} then teleports the bullet blindly with
 *       {@code setPos(pos + velocity)}, a step of ~12 blocks at rifle speed
 *       (bullet data {@code speed / 20}), so the bullet jumps straight through
 *       the portal plane without IP ever getting a chance to handle it.</li>
 * </ul>
 *
 * <p>Immersive Portals' own {@code startTeleportingRegularEntity} cannot help
 * here: it silently refuses entities that moved more than ~4.5 blocks in a
 * tick ({@code lastTickPos.distanceToSqr(pos) > 20}), which every TACZ bullet
 * does. So this patch performs the teleport itself with IP's public helpers:
 * {@code transformPoint} for the position and {@code transformLocalVec} for the
 * velocity, keeping the full bullet speed instead of IP's 15 blocks/tick cap.
 *
 * <p>Two wraps:
 * <ol>
 *   <li>{@code onBulletTick}: a block hit behind a crossed portal is turned
 *       into a miss, so the bullet is not consumed by the wall behind the
 *       portal (and no impact effects/ignite happen there).</li>
 *   <li>{@code tick}: the blind {@code setPos} is replaced by a teleport to
 *       the transformed crossing point, with the velocity rotated into the
 *       destination frame.</li>
 * </ol>
 *
 * <p>Same-dimension portals move the bullet in place (all TACZ data kept).
 * Cross-dimension portals need a new entity. TACZ's own spawn data does
 * <em>not</em> carry everything: {@code startPos} (used by
 * {@code getDamage} for the falloff distance) is only set by the "shoot"
 * constructor, and {@code damageAmount} is likewise missing, so a bullet
 * rebuilt from spawn data alone crashes with a {@code NullPointerException}
 * the first time it hits an entity. Every declared TACZ field is therefore
 * copied from the old bullet onto the fresh one, and {@code startPos} is
 * reset so the damage falloff still measures the distance actually flown
 * before the portal.
 */
@Mixin(EntityKineticBullet.class)
public abstract class EntityKineticBulletMixin {
    @Unique
    private static final Logger IPVELOCITYFIX_LOGGER = LoggerFactory.getLogger("ip_velocity_fix");

    @Shadow
    private Vec3 startPos;

    /**
     * Ticks left during which this bullet must not be teleported again.
     * A bullet lands exactly on the destination portal's plane, and a segment
     * starting on a plane counts as crossing it, so without this guard the
     * bullet would bounce straight back through the portal it just exited
     * (IP itself uses the same idea via {@code isJustTeleported}).
     */
    @Unique
    private int ipvelocityfix$portalCooldown;

    @WrapOperation(method = "onBulletTick", at = @At(value = "INVOKE", target = "Lcom/tacz/guns/util/block/BlockRayTrace;rayTraceBlocks(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/ClipContext;)Lnet/minecraft/world/phys/BlockHitResult;"))
    private static BlockHitResult ipvelocityfix$ignoreBlockBehindPortal(Level level, ClipContext context, Operation<BlockHitResult> original) {
        BlockHitResult hit = original.call(level, context);
        if (!FixConfig.TACZ_IGNORE_BLOCK_HIT.get() || hit.getType() == HitResult.Type.MISS) {
            return hit;
        }

        Vec3 from = context.getFrom();
        Vec3 to = context.getTo();
        Portal portal = ipvelocityfix$findCrossedPortal(level, from, to);
        if (portal != null && PortalCrossing.crossesPortalBeforeHit(portal, from, to, hit.getLocation())) {
            if (FixConfig.debugLogging()) {
                IPVELOCITYFIX_LOGGER.info("[ip_velocity_fix] [tacz] ignoring block hit at {}: segment {} -> {} crosses portal at {} first",
                        hit.getLocation(), from, to, portal.getOriginPos());
            }
            return BlockHitResult.miss(to, hit.getDirection(), BlockPos.containing(to));
        }
        return hit;
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lcom/tacz/guns/entity/EntityKineticBullet;setPos(DDD)V"))
    private void ipvelocityfix$teleportThroughPortal(EntityKineticBullet bullet, double x, double y, double z, Operation<Void> original) {
        if (!FixConfig.TACZ_TELEPORT_THROUGH_PORTAL.get() || bullet.level().isClientSide()) {
            original.call(bullet, x, y, z);
            return;
        }

        if (this.ipvelocityfix$portalCooldown > 0) {
            this.ipvelocityfix$portalCooldown--;
            original.call(bullet, x, y, z);
            return;
        }

        Vec3 from = bullet.position();
        Vec3 to = new Vec3(x, y, z);
        if (from.distanceToSqr(to) < 1.0e-8) {
            original.call(bullet, x, y, z);
            return;
        }

        Portal portal = ipvelocityfix$findCrossedPortal(bullet.level(), from, to);
        if (portal == null) {
            original.call(bullet, x, y, z);
            return;
        }

        Vec3 crossing = PortalCrossing.crossingPoint(portal, from, to);
        if (crossing == null) {
            original.call(bullet, x, y, z);
            return;
        }

        Vec3 destination = portal.transformPoint(crossing);
        Vec3 newVelocity = portal.transformLocalVec(bullet.getDeltaMovement());

        // transformPoint lands the bullet exactly on the destination plane.
        // Nudge it past the plane along the through-direction so the next
        // tick's segment starts off the plane instead of retriggering us.
        Vec3 sourceNormal = portal.getNormal();
        double normalSpeed = bullet.getDeltaMovement().dot(sourceNormal);
        Vec3 through = normalSpeed == 0.0 ? newVelocity : sourceNormal.scale(Math.signum(normalSpeed));
        destination = destination.add(portal.transformLocalVec(through).scale(0.5));

        // Keep the damage-falloff accounting honest: getDamage() measures the
        // distance from startPos, so shift startPos back along the new heading
        // by the distance already flown before the portal.
        double flownBefore = this.startPos != null ? this.startPos.distanceTo(crossing) : 0.0;
        double speed = newVelocity.length();
        Vec3 newStartPos = destination;
        if (speed > 1.0e-8 && flownBefore > 0.0) {
            newStartPos = destination.subtract(newVelocity.scale(flownBefore / speed));
        }

        boolean sameDimension = portal.getDestDim().equals(bullet.level().dimension());
        if (sameDimension) {
            if (FixConfig.debugLogging()) {
                IPVELOCITYFIX_LOGGER.info("[ip_velocity_fix] [tacz] teleporting bullet in place to {} (crossing {}), velocity {} -> {}",
                        destination, crossing, bullet.getDeltaMovement(), newVelocity);
            }
            this.startPos = newStartPos;
            this.ipvelocityfix$portalCooldown = 2;
            bullet.setDeltaMovement(newVelocity);
            original.call(bullet, destination.x, destination.y, destination.z);
        } else {
            if (FixConfig.debugLogging()) {
                IPVELOCITYFIX_LOGGER.info("[ip_velocity_fix] [tacz] teleporting bullet to {} in {} (crossing {}), velocity {} -> {}",
                        destination, portal.getDestDim().location(), crossing, bullet.getDeltaMovement(), newVelocity);
            }
            ipvelocityfix$recreateInDimension(bullet, portal, destination, newVelocity, newStartPos);
        }
    }

    /**
     * Cross-dimension: IP recreates entities with {@code EntityType.create} +
     * {@code restoreFrom}, which drops every TACZ-specific field, and TACZ's
     * spawn data misses {@code startPos}/{@code damageAmount} too. Rebuild
     * from spawn data, then copy every declared TACZ field from the old
     * bullet so the fresh one is indistinguishable from it.
     */
    @Unique
    private static void ipvelocityfix$recreateInDimension(EntityKineticBullet bullet, Portal portal, Vec3 destination, Vec3 newVelocity, Vec3 newStartPos) {
        Level destWorld = portal.getDestWorld();
        if (!(destWorld instanceof ServerLevel destLevel)) {
            bullet.setDeltaMovement(newVelocity);
            bullet.setPos(destination.x, destination.y, destination.z);
            return;
        }

        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), destLevel.registryAccess());
        bullet.writeSpawnData(buffer);

        EntityKineticBullet fresh = new EntityKineticBullet(
                EntityKineticBullet.TYPE,
                destination.x, destination.y, destination.z,
                destLevel);
        fresh.readSpawnData(buffer);
        ipvelocityfix$copyTaczFields(bullet, fresh);
        ipvelocityfix$setStartPos(fresh, newStartPos);
        ipvelocityfix$setPortalCooldown(fresh, 2);
        fresh.setDeltaMovement(newVelocity);
        fresh.setOwner(bullet.getOwner());
        fresh.setPos(destination.x, destination.y, destination.z);
        // Orientation for the spawn packet; tick() recomputes it from the
        // velocity every frame anyway, using TACZ's own formula.
        fresh.setYRot((float) Math.toDegrees(Math.atan2(newVelocity.x, newVelocity.z)));
        fresh.setXRot((float) Math.toDegrees(Math.atan2(newVelocity.y, newVelocity.horizontalDistance())));

        destLevel.addFreshEntity(fresh);
        bullet.discard();
    }

    /**
     * Copies every instance field declared by {@code EntityKineticBullet}
     * itself (superclass {@code Entity} fields are deliberately untouched).
     * Reflection keeps this working if TACZ adds fields in an update.
     */
    @Unique
    private static void ipvelocityfix$copyTaczFields(EntityKineticBullet from, EntityKineticBullet to) {
        for (Field field : EntityKineticBullet.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) {
                continue;
            }
            try {
                field.setAccessible(true);
                field.set(to, field.get(from));
            } catch (ReflectiveOperationException e) {
                IPVELOCITYFIX_LOGGER.warn("[ip_velocity_fix] [tacz] could not copy field {} to recreated bullet", field.getName(), e);
            }
        }
    }

    @Unique
    private static void ipvelocityfix$setPortalCooldown(EntityKineticBullet bullet, int cooldown) {
        try {
            Field field = EntityKineticBullet.class.getDeclaredField("ipvelocityfix$portalCooldown");
            field.setAccessible(true);
            field.setInt(bullet, cooldown);
        } catch (ReflectiveOperationException e) {
            IPVELOCITYFIX_LOGGER.warn("[ip_velocity_fix] [tacz] could not set portal cooldown on recreated bullet", e);
        }
    }

    @Unique
    private static void ipvelocityfix$setStartPos(EntityKineticBullet bullet, Vec3 pos) {
        try {
            Field field = EntityKineticBullet.class.getDeclaredField("startPos");
            field.setAccessible(true);
            field.set(bullet, pos);
        } catch (ReflectiveOperationException e) {
            IPVELOCITYFIX_LOGGER.warn("[ip_velocity_fix] [tacz] could not set startPos on recreated bullet", e);
        }
    }

    @Unique
    private static Portal ipvelocityfix$findCrossedPortal(Level level, Vec3 from, Vec3 to) {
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
