package fr.killi.ipvelocityfix;

import net.neoforged.bus.api.SubscribeEvent;
import qouteall.imm_ptl.core.block_manipulation.BlockManipulationServer;

/**
 * Cross-portal block interaction.
 *
 * <p>Immersive Portals lets a player who sees a block through a portal attack it
 * (mine it) or use an item on it (open a chest, place a block, use a lever...).
 * On the client, {@code BlockManipulationClient.updatePointedBlock} raycasts the
 * other world and, when it hits something, switches the client to that world so
 * vanilla's click handling runs there; the packet is then redirected to the
 * server, which re-runs it in the other level after a reach check. That path is
 * what makes a container behind a portal openable.
 *
 * <p>Every pick of that kind first posts
 * {@link BlockManipulationServer.CrossPortalInteractionEvent}; refusing it makes
 * {@code updatePointedBlock} return with no cross-portal target, so the click
 * stays in the player's own world and does nothing.
 */
public final class CrossPortalInteractionFix {
    @SubscribeEvent
    public void onCrossPortalInteraction(BlockManipulationServer.CrossPortalInteractionEvent event) {
        if (FixConfig.NO_BLOCK_INTERACTION_THROUGH_PORTAL.get()) {
            event.setCanDo(false);
        }
    }
}
