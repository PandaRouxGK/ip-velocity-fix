package fr.killi.ipvelocityfix;

import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.q_misc_util.my_util.Plane;

/**
 * Geometry helpers shared by the mixins: does a world segment cross a portal
 * plane inside the portal area?
 */
public final class PortalCrossing {
    private PortalCrossing() {
    }

    /**
     * Returns the point where the segment {@code from -> to} crosses the
     * portal's plane inside the portal area, or {@code null} if it does not
     * cross. A segment starting exactly on the plane and moving to the far
     * side counts as crossing at {@code from} (t = 0): this is the state of a
     * projectile that was stopped on the plane by the patch and is waiting
     * for Immersive Portals to teleport it.
     */
    public static Vec3 crossingPoint(Portal portal, Vec3 from, Vec3 to) {
        Plane plane = new Plane(portal.getOriginPos(), portal.getNormal());
        double dFrom = plane.getDistanceTo(from);
        double dTo = plane.getDistanceTo(to);
        if (dTo == 0.0) {
            return null;
        }
        if (Math.abs(dFrom) < 1.0e-6) {
            // Starting on the plane only counts as crossing if the segment
            // actually leaves the plane to the far side. A projectile falling
            // parallel to the portal plane (tiny normal component) must not
            // be trapped on the plane.
            if (Math.abs(dTo) < 0.05) {
                return null;
            }
            return isInsidePortalArea(portal, from) ? from : null;
        }
        if (Math.signum(dFrom) == Math.signum(dTo)) {
            return null;
        }
        double t = dFrom / (dFrom - dTo);
        if (t < 0.0 || t > 1.0) {
            return null;
        }
        Vec3 crossing = from.lerp(to, t);
        return isInsidePortalArea(portal, crossing) ? crossing : null;
    }

    /**
     * Returns {@code true} when the segment crosses the portal plane inside
     * the portal area and {@code hit} lies on the far side of the plane, i.e.
     * the hit block sits <b>behind</b> the portal.
     *
     * <p>The crossing is computed from signed distances to the portal plane,
     * so it does not depend on which way the portal normal points.
     */
    public static boolean crossesPortalBeforeHit(Portal portal, Vec3 from, Vec3 to, Vec3 hit) {
        Vec3 crossing = crossingPoint(portal, from, to);
        if (crossing == null) {
            return false;
        }
        Plane plane = new Plane(portal.getOriginPos(), portal.getNormal());
        double dTo = plane.getDistanceTo(to);
        double dHit = plane.getDistanceTo(hit);
        // The hit must be on the far side, i.e. behind the portal.
        return dHit != 0.0 && Math.signum(dHit) == Math.signum(dTo);
    }

    private static boolean isInsidePortalArea(Portal portal, Vec3 point) {
        Vec3 local = point.subtract(portal.getOriginPos());
        double w = local.dot(portal.getAxisW());
        double h = local.dot(portal.getAxisH());
        // Margin: allow for the entity's own size around the portal border.
        double margin = 1.0;
        return Math.abs(w) <= portal.getWidth() / 2.0 + margin
                && Math.abs(h) <= portal.getHeight() / 2.0 + margin;
    }
}
