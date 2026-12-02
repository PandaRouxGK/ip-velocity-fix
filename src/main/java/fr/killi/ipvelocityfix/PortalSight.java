package fr.killi.ipvelocityfix;

import java.util.Comparator;
import java.util.Optional;

import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.IPMcHelper;
import qouteall.imm_ptl.core.portal.Portal;

/**
 * Shared helpers to treat a portal between two dimensions as transparent for
 * perception: transform a point through the portal and test the sight line on
 * the destination side.
 */
public final class PortalSight {
    /** Vanilla {@code LivingEntity.hasLineOfSight} range limit. */
    private static final double MAX_SIGHT_DISTANCE = 128.0;

    private PortalSight() {
    }

    /**
     * Sight line between two eye positions that live in different levels:
     * true when a portal links the levels, the viewer can see the portal, and
     * the transformed sight line is clear in the destination level.
     */
    public static boolean hasLineOfSightThroughPortal(Level fromLevel, Vec3 from, Level toLevel, Vec3 to) {
        return findConnectingPortal(fromLevel, from, toLevel, to).isPresent();
    }

    /**
     * Finds a portal in {@code fromLevel} leading to {@code toLevel} through
     * which {@code from} can see {@code to}.
     */
    public static Optional<Portal> findConnectingPortal(Level fromLevel, Vec3 from, Level toLevel, Vec3 to) {
        if (fromLevel == toLevel) {
            return Optional.empty();
        }
        for (Portal portal : IPMcHelper.getNearbyPortals(fromLevel, from, 64).toList()) {
            if (portal.getDestDim() != toLevel.dimension() || !portal.isInteractable()) {
                continue;
            }
            Vec3 transformedFrom = portal.transformPoint(from);
            if (transformedFrom.distanceTo(to) > MAX_SIGHT_DISTANCE) {
                continue;
            }
            // The viewer must be able to see the portal itself.
            BlockHitResult toPortal = fromLevel.clip(new ClipContext(from, portal.getOriginPos(),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (toPortal.getType() != HitResult.Type.MISS
                    && toPortal.getLocation().distanceTo(portal.getOriginPos()) > 1.5) {
                continue;
            }
            BlockHitResult hit = toLevel.clip(new ClipContext(transformedFrom, to,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (hit.getType() == HitResult.Type.MISS) {
                return Optional.of(portal);
            }
        }
        return Optional.empty();
    }

    /**
     * Smallest distance from {@code from} to {@code to} measured through any
     * portal near {@code from}, or the raw distance when no portal is near.
     * Used when the target's level is not available (range checks): the
     * transformed position only lands near {@code to} for the portal that
     * actually links the two levels.
     */
    public static double distanceThroughAnyPortal(Level fromLevel, Vec3 from, Vec3 to) {
        double best = from.distanceTo(to);
        for (Portal portal : IPMcHelper.getNearbyPortals(fromLevel, from, 64).toList()) {
            if (!portal.isInteractable()) {
                continue;
            }
            double dist = portal.transformPoint(from).distanceTo(to);
            if (dist < best) {
                best = dist;
            }
        }
        return best;
    }

    /**
     * Nearest portal in {@code fromLevel} that leads to {@code toLevel}.
     * Its {@code transformPoint} maps positions of {@code fromLevel} into the
     * destination level, which is what range and knockback need.
     */
    public static Optional<Portal> findPortalTo(Level fromLevel, Vec3 from, Level toLevel, double radius) {
        if (fromLevel == toLevel) {
            return Optional.empty();
        }
        return IPMcHelper.getNearbyPortals(fromLevel, from, radius)
                .filter(portal -> portal.getDestDim() == toLevel.dimension())
                .min(Comparator.comparingDouble(p -> p.getDistanceToNearestPointInPortal(from)));
    }

    /**
     * Distance between a point in one level and a point in another level,
     * measured through the best connecting portal (transformed position).
     * Falls back to the raw distance when no portal connects them.
     */
    public static double distanceThroughPortal(Level fromLevel, Vec3 from, Level toLevel, Vec3 to) {
        if (fromLevel == toLevel) {
            return from.distanceTo(to);
        }
        double best = Double.MAX_VALUE;
        for (Portal portal : IPMcHelper.getNearbyPortals(fromLevel, from, 64).toList()) {
            if (portal.getDestDim() != toLevel.dimension()) {
                continue;
            }
            double dist = portal.transformPoint(from).distanceTo(to);
            if (dist < best) {
                best = dist;
            }
        }
        for (Portal portal : IPMcHelper.getNearbyPortals(toLevel, to, 64).toList()) {
            if (portal.getDestDim() != fromLevel.dimension()) {
                continue;
            }
            double dist = from.distanceTo(portal.transformPoint(to));
            if (dist < best) {
                best = dist;
            }
        }
        return best == Double.MAX_VALUE ? from.distanceTo(to) : best;
    }
}
