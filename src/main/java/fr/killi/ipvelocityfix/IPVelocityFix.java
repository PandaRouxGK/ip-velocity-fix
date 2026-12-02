package fr.killi.ipvelocityfix;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Preserves projectile/entity velocity through Immersive Portals when a solid
 * block sits behind the portal.
 *
 * <p>Root cause (Immersive Portals Revamped / ip_aeronautics): the cross-portal
 * collision handling in {@code PortalCollisionHandler} only discards this-side
 * block shapes that are <b>fully contained</b> in the portal's collision
 * exclusion shape. A block behind the portal that sticks out of the exclusion
 * box (e.g. the wall the portal is mounted on) therefore still stops the
 * entity on this side, and the entity's velocity is wiped out before the
 * portal teleport happens. Arrows additionally raycast ({@code Level.clip})
 * in {@code AbstractArrow.tick}, which hits the block behind the portal in
 * this dimension before Immersive Portals ever teleports the arrow.
 *
 * <p>This mod adds mixins on top of ip_aeronautics, each behind its own
 * toggle in {@code config/ip_velocity_fix-common.toml} (see {@link FixConfig}):
 * <ul>
 *   <li>Patch A ({@code discardBlocksBehindPortal}): shapes fully behind the
 *       portal's outer clipping plane are discarded; shapes straddling the
 *       plane are clipped to the front half-space. Covers every entity that
 *       moves through {@code Entity.move} (players, mobs, minecarts,
 *       move-based projectiles).</li>
 *   <li>Patch B1 ({@code ignoreBlockHitBehindPortal}): a block hit from an
 *       arrow's segment raycast is ignored when the segment crosses a
 *       colliding portal before reaching the hit block.</li>
 *   <li>Patch B2 ({@code triggerPortalTeleport}): on the server, Immersive
 *       Portals' own teleport is started directly when a projectile crosses
 *       a portal, instead of waiting for IP's portal-tick eye-segment check
 *       which can miss its one-tick window for fast projectiles.</li>
 *   <li>Patch B3 ({@code stopBeforePortalPlane}): the projectile's final
 *       {@code setPos} of the tick is truncated to just before the portal
 *       plane, so it does not end its step inside the block behind the
 *       portal while waiting for the teleport task.</li>
 *   <li>TACZ ({@code tacz.*}): the bullet patch above, plus a refresh of
 *       TACZ's per-entity gun state after a portal teleport - IP bypasses
 *       {@code Entity#changeDimension}, so TACZ never sees the dimension
 *       change and the player's gun stops firing after a crossing. See
 *       {@link TaczPlayerTeleportRefresh}.</li>
 *   <li>Cross-portal behaviour ({@code crossPortal.*}): Immersive Portals
 *       already handles block interaction, container access and particles
 *       through a portal natively; this mod adds what IP does not do:
 *       line of sight and mob targeting through a cross-dimension portal
 *       ({@code EntityLineOfSightMixin}, {@code TargetingConditionsMixin},
 *       {@code MobCrossPortalMixin}) and player attacks / interactions on
 *       entities seen through a portal ({@code client/GameRendererEntityPickMixin}
 *       and {@code ServerInteractThroughPortalMixin}).</li>
 * </ul>
 */
@Mod(IPVelocityFix.MODID)
public class IPVelocityFix {
    public static final String MODID = "ip_velocity_fix";

    public IPVelocityFix(IEventBus modEventBus, ModContainer modContainer) {
        modContainer.registerConfig(ModConfig.Type.COMMON, FixConfig.SPEC, "ip_velocity_fix-common.toml");
        // TACZ is optional: only touch its classes (TaczPlayerTeleportRefresh
        // references them) when it is installed.
        if (ModList.get().isLoaded("tacz")) {
            NeoForge.EVENT_BUS.register(new TaczPlayerTeleportRefresh());
        }
    }
}
