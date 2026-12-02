package fr.killi.ipvelocityfix;

import java.util.Comparator;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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
    private static final Logger IPVELOCITYFIX_LOGGER = LoggerFactory.getLogger("ip_velocity_fix");
    private static long lastSightLog;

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
     * which {@code from} can see {@code to}. With debug logging, reports once
     * a second why each candidate portal was rejected.
     */
    public static Optional<Portal> findConnectingPortal(Level fromLevel, Vec3 from, Level toLevel, Vec3 to) {
        if (fromLevel == toLevel) {
            return Optional.empty();
        }
        StringBuilder diag = FixConfig.debugLogging() && System.currentTimeMillis() - lastSightLog > 1000
                ? new StringBuilder(String.format("sight %s %s -> %s %s: ",
                        fromLevel.dimension().location(), fmt(from),
                        toLevel.dimension().location(), fmt(to)))
                : null;
        if (diag != null) {
            lastSightLog = System.currentTimeMillis();
        }
        for (Portal portal : IPMcHelper.getNearbyPortals(fromLevel, from, 64).toList()) {
            if (portal.getDestDim() != toLevel.dimension() || !portal.isInteractable()) {
                if (diag != null) {
                    diag.append(String.format("portal@%s skipped (dest=%s interactable=%s); ",
                            fmt(portal.getOriginPos()), portal.getDestDim().location(),
                            portal.isInteractable()));
                }
                continue;
            }
            Vec3 transformedFrom = portal.transformPoint(from);
            if (transformedFrom.distanceTo(to) > MAX_SIGHT_DISTANCE) {
                if (diag != null) {
                    diag.append(String.format("portal@%s transformed=%s too far (%.1f); ",
                            fmt(portal.getOriginPos()), fmt(transformedFrom),
                            transformedFrom.distanceTo(to)));
                }
                continue;
            }
            // The viewer must be able to see the portal itself.
            BlockHitResult toPortal = fromLevel.clip(new ClipContext(from, portal.getOriginPos(),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (toPortal.getType() != HitResult.Type.MISS
                    && toPortal.getLocation().distanceTo(portal.getOriginPos()) > 1.5) {
                if (diag != null) {
                    diag.append(String.format("portal@%s not visible: hit %s at %s; ",
                            fmt(portal.getOriginPos()), toPortal.getType(),
                            fmt(toPortal.getLocation())));
                }
                continue;
            }
            // The transformed eye can land inside the destination portal frame
            // or the terrain right behind the plane (the viewer stands below
            // the portal level, for instance). Then the exact segment fails
            // even though the target is plainly visible through the opening.
            // Retry from points nudged toward the target and from the portal
            // centre on the destination side; a wall near the target still
            // blocks every variant.
            BlockHitResult blockedHit = null;
            Vec3 direction = to.subtract(transformedFrom);
            double length = direction.length();
            Vec3 unit = length > 1.0E-4 ? direction.scale(1.0 / length) : Vec3.ZERO;
            for (double nudge : new double[] {0.0, 0.5, 1.0, 2.0}) {
                if (nudge > length) {
                    break;
                }
                Vec3 start = transformedFrom.add(unit.scale(nudge));
                BlockHitResult hit = toLevel.clip(new ClipContext(start, to,
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
                if (hit.getType() == HitResult.Type.MISS) {
                    if (diag != null) {
                        diag.append(String.format("CLEAR (from %s)", fmt(start)));
                        IPVELOCITYFIX_LOGGER.info("[ip_velocity_fix] [crossPortal] {}", diag);
                    }
                    return Optional.of(portal);
                }
                blockedHit = hit;
            }
            Vec3 centre = portal.transformPoint(portal.getOriginPos());
            BlockHitResult centreHit = toLevel.clip(new ClipContext(centre, to,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (centreHit.getType() == HitResult.Type.MISS) {
                if (diag != null) {
                    diag.append(String.format("CLEAR (from portal centre %s)", fmt(centre)));
                    IPVELOCITYFIX_LOGGER.info("[ip_velocity_fix] [crossPortal] {}", diag);
                }
                return Optional.of(portal);
            }
            if (diag != null) {
                diag.append(String.format("portal@%s blocked on destination: hit %s at %s (centre hit %s at %s); ",
                        fmt(portal.getOriginPos()), blockedHit.getType(), fmt(blockedHit.getLocation()),
                        centreHit.getType(), fmt(centreHit.getLocation())));
            }
        }
        if (diag != null) {
            IPVELOCITYFIX_LOGGER.info("[ip_velocity_fix] [crossPortal] {}", diag);
        }
        return Optional.empty();
    }

    private static String fmt(Vec3 pos) {
        return String.format("(%.1f, %.1f, %.1f)", pos.x, pos.y, pos.z);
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
