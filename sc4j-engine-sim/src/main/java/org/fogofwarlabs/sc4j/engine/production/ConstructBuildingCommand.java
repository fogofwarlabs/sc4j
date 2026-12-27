package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.entity.EntityRef;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the decoded payload of one command of a {@link ConstructBuildingCommandType}: a reference to the worker, the index of the building type
 * in the game content, the site's center and whether the order is queued. {@link ConstructBuildingCommandType#execute} resolves the reference
 * and the index against the game.
 */
public final class ConstructBuildingCommand {
    private final @NotNull EntityRef<Unit> worker;
    private final int buildingTypeIndex;

    private final int siteX;
    private final int siteY;

    private final boolean queued;

    /**
     * Creates a {@link ConstructBuildingCommand} instance.
     *
     * @param worker            the reference to the worker in the game's unit pool
     * @param buildingTypeIndex the index of the building type in the game content
     * @param siteX             the x coordinate of the site's center in world units
     * @param siteY             the y coordinate of the site's center in world units
     * @param queued            whether the order is appended after the worker's orders instead of replacing them
     */
    public ConstructBuildingCommand(@NotNull EntityRef<Unit> worker, int buildingTypeIndex, int siteX, int siteY, boolean queued) {
        this.worker            = worker;
        this.buildingTypeIndex = buildingTypeIndex;

        this.siteX = siteX;
        this.siteY = siteY;

        this.queued = queued;
    }

    /**
     * @return the reference to the worker in the game's unit pool
     */
    public @NotNull EntityRef<Unit> getWorker() {
        return this.worker;
    }

    /**
     * @return the index of the building type in the game content
     */
    public int getBuildingTypeIndex() {
        return this.buildingTypeIndex;
    }

    /**
     * @return the x coordinate of the site's center in world units
     */
    public int getSiteX() {
        return this.siteX;
    }

    /**
     * @return the y coordinate of the site's center in world units
     */
    public int getSiteY() {
        return this.siteY;
    }

    /**
     * @return {@code true} if the order is appended after the worker's orders, {@code false} if it replaces them
     */
    public boolean isQueued() {
        return this.queued;
    }
}
