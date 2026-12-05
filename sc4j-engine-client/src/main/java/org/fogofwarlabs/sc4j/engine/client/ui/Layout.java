package org.fogofwarlabs.sc4j.engine.client.ui;

import org.jetbrains.annotations.NotNull;

/**
 * Places the children of a {@link Container} inside its bounds; the container calls it when its bounds or its children change.
 */
@FunctionalInterface
public interface Layout {
    /**
     * Sets the bounds of the container's children.
     *
     * @param container the container
     */
    void arrange(@NotNull Container container);
}
