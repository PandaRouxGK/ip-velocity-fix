package fr.killi.ipvelocityfix;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * One toggle per fix, in {@code config/ip_velocity_fix-common.toml}.
 *
 * <p>Disabling a fix makes its mixin a no-op (the wrapped call runs exactly
 * as if this mod were absent for that path), which is useful to isolate
 * which part of the patch is responsible for a remaining issue.
 */
public final class FixConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec SPEC;

    /** Patch A: discard/clip this-side block shapes behind the portal plane in PortalCollisionHandler (Entity.move path). */
    public static final ModConfigSpec.BooleanValue DISCARD_BLOCKS_BEHIND_PORTAL;
    /** Patch B1: ignore arrow/trident block hits that land behind a crossed portal plane (Level.clip path). */
    public static final ModConfigSpec.BooleanValue IGNORE_BLOCK_HIT_BEHIND_PORTAL;
    /** Patch B2: start Immersive Portals' own teleport directly on the server when a projectile crosses a portal. */
    public static final ModConfigSpec.BooleanValue TRIGGER_PORTAL_TELEPORT;
    /** Patch B3: stop the projectile just before the portal plane instead of ending its step behind it. */
    public static final ModConfigSpec.BooleanValue STOP_BEFORE_PORTAL_PLANE;
    /** TACZ: ignore TACZ bullet block hits that land behind a crossed portal plane. */
    public static final ModConfigSpec.BooleanValue TACZ_IGNORE_BLOCK_HIT;
    /** TACZ: teleport TACZ bullets through portals ourselves (IP refuses them: too fast for its distance guard). */
    public static final ModConfigSpec.BooleanValue TACZ_TELEPORT_THROUGH_PORTAL;
    /** TACZ: re-run TACZ's own gun-state refresh when a player is added to a level (IP's portal teleport path). */
    public static final ModConfigSpec.BooleanValue TACZ_REFRESH_GUN_STATE;
    /** TACZ: keep a reload/bolt in progress alive across the gun-state refresh above. */
    public static final ModConfigSpec.BooleanValue TACZ_KEEP_RELOAD;
    /** Allow line of sight through a portal between two dimensions, so mobs (and endermen) can see a player on the other side. */
    public static final ModConfigSpec.BooleanValue LINE_OF_SIGHT_THROUGH_PORTAL;
    /** Allow mob targeting (range check) through a portal between two dimensions. */
    public static final ModConfigSpec.BooleanValue MOB_TARGET_THROUGH_PORTAL;
    /** Allow the player to attack / interact with entities seen through a portal. */
    public static final ModConfigSpec.BooleanValue ENTITY_ATTACK_THROUGH_PORTAL;
    /** Draw the projection of an entity standing in another dimension without Immersive Portals' clip plane. */
    public static final ModConfigSpec.BooleanValue REMOTE_PROJECTION_CLIP_FIX;
    /** Verbose per-crossing logs (also enabled by -Dipvelocityfix.debug=true). */
    public static final ModConfigSpec.BooleanValue DEBUG_LOGGING;

    static {
        BUILDER.push("fixes");
        DISCARD_BLOCKS_BEHIND_PORTAL = BUILDER
                .comment("Patch A (entities / Entity.move): discard block shapes fully behind the portal plane and clip straddling shapes to the front half-space in PortalCollisionHandler.processThisSideCollisionShape.")
                .define("discardBlocksBehindPortal", true);
        IGNORE_BLOCK_HIT_BEHIND_PORTAL = BUILDER
                .comment("Patch B1 (arrows/tridents): ignore a Level.clip block hit when the segment crosses a portal before reaching the block behind it.")
                .define("ignoreBlockHitBehindPortal", true);
        TRIGGER_PORTAL_TELEPORT = BUILDER
                .comment("Patch B2 (arrows/tridents): on the server, start Immersive Portals' teleport directly when a projectile segment crosses a portal, instead of waiting for IP's portal-tick eye-segment check.")
                .define("triggerPortalTeleport", true);
        STOP_BEFORE_PORTAL_PLANE = BUILDER
                .comment("Patch B3 (arrows/tridents): truncate the projectile's final setPos of the tick to just before the portal plane, so it does not end its step inside the block behind the portal.")
                .define("stopBeforePortalPlane", true);
        BUILDER.pop();

        BUILDER.push("tacz");
        TACZ_IGNORE_BLOCK_HIT = BUILDER
                .comment("TACZ bullets: ignore EntityKineticBullet's block raycast hit when the bullet segment crosses a portal before reaching the block behind it. Requires TACZ.")
                .define("ignoreBlockHitBehindPortal", true);
        TACZ_TELEPORT_THROUGH_PORTAL = BUILDER
                .comment("TACZ bullets: teleport bullets through portals from this mod. Immersive Portals refuses them because a TACZ bullet moves ~12 blocks per tick, above IP's 4.5 blocks per tick teleport limit. Velocity is rotated by the portal without IP's 15 blocks/tick cap.")
                .define("teleportThroughPortal", true);
        TACZ_REFRESH_GUN_STATE = BUILDER
                .comment("TACZ players: re-run TACZ's own gun-state refresh when a player is added to a level, which is the only hook Immersive Portals triggers when it teleports a player through a portal. Without it the gun keeps firing client-side (animation and sound) but the server rejects every shot and spends no ammo, until the gun is drawn again by switching hotbar slots.")
                .define("refreshGunStateAfterTeleport", true);
        TACZ_KEEP_RELOAD = BUILDER
                .comment("TACZ players: keep a reload or bolt action that is in progress across the refresh above. Without it, crossing a portal while reloading resets TACZ's reload state on the server only: the reload never finishes, no ammo is transferred and the gun stays unusable until it is drawn again.")
                .define("keepReloadThroughTeleport", true);
        BUILDER.pop();

        BUILDER.push("crossPortal");
        LINE_OF_SIGHT_THROUGH_PORTAL = BUILDER
                .comment("NOT STABLE - Disabled by default since True Immersion is re-activated. Allow line of sight through a portal between two dimensions: a mob (or enderman) on one side can see a player on the other side when the sight line goes through the portal and is clear there. Vanilla returns false across dimensions, so without this mobs never acquire a target seen through a portal.")
                .define("lineOfSight", false);
        MOB_TARGET_THROUGH_PORTAL = BUILDER
                .comment("Allow mob targeting through a portal between two dimensions: the follow-range check uses the portal-transformed distance, and a mob that targets a player in another dimension walks to the portal to cross to them.")
                .define("mobTarget", true);
        ENTITY_ATTACK_THROUGH_PORTAL = BUILDER
                .comment("NOT STABLE - Disabled by default since True Immersion is re-activated. Allow the player to attack and interact with entities seen through a portal: the client picks entities in the world behind the portal, and the server resolves the interact packet in that world when the portal brings the player within reach.")
                .define("entityAttack", false);
        REMOTE_PROJECTION_CLIP_FIX = BUILDER
                .comment("Draw the projection of a straddling entity that stands in another dimension without Immersive Portals' front clipping. Veil does not apply that clip plane the way IP expects, so the projection is clipped away entirely and a mob straddling a portal in a dimension other than yours only shows the half drawn inside the portal view. Disable to leave IP's clipping untouched.")
                .define("remoteProjectionClip", true);
        BUILDER.pop();

        BUILDER.push("debug");
        DEBUG_LOGGING = BUILDER
                .comment("Log every portal crossing handled by this mod. Also enabled by the JVM argument -Dipvelocityfix.debug=true.")
                .define("debugLogging", false);
        BUILDER.pop();

        SPEC = BUILDER.build();
    }

    private FixConfig() {
    }

    public static boolean debugLogging() {
        return DEBUG_LOGGING.get() || Boolean.getBoolean("ipvelocityfix.debug");
    }
}
