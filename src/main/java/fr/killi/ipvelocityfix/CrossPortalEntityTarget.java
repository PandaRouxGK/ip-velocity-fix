package fr.killi.ipvelocityfix;

import org.jetbrains.annotations.Nullable;

import net.minecraft.world.entity.Entity;

/**
 * The entity the client picked through a portal on the current frame.
 *
 * <p>Immersive Portals replaces {@code Minecraft.hitResult} with the block hit
 * of the world behind the portal right before {@code startAttack}, so an
 * entity picked behind a portal is never seen by the attack code. The pick is
 * therefore kept here, out of reach of that swap, and the attack / use
 * handlers act on it directly.
 */
public final class CrossPortalEntityTarget {
    @Nullable
    private static Entity target;
    private static long pickedAt;

    private CrossPortalEntityTarget() {
    }

    public static void set(@Nullable Entity entity) {
        target = entity;
        pickedAt = entity == null ? 0L : System.currentTimeMillis();
    }

    public static void clear() {
        target = null;
        pickedAt = 0L;
    }

    @Nullable
    public static Entity get() {
        if (target != null && !target.isAlive()) {
            clear();
        }
        return target;
    }

    /** Milliseconds since the last successful pick, for timeout checks. */
    public static long ageMillis() {
        return target == null ? Long.MAX_VALUE : System.currentTimeMillis() - pickedAt;
    }
}
