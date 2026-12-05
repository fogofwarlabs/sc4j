package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.jetbrains.annotations.Nullable;

/**
 * Fills the production queue role of a HUD: shows what the one selected unit makes (its construction, research or production queue) and cancels
 * it. The HUD hosts it in its queue region, which the layout gives room while the part's widget is visible and no replay controls take the
 * region. The engine default is the {@link ProductionQueuePanel}.
 */
public interface QueueDisplay extends HudPart {
    /**
     * Finds the unit whose production the display shows.
     *
     * @return the unit's view, or {@code null} while the display shows none
     */
    @Nullable UnitView findShownUnit();
}
