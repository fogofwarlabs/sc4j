package org.fogofwarlabs.sc4j.engine.client.cursor;

import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Presents the cursor of a pointer: a screen passes it the pointer's {@link CursorContext} and the order type of the waiting targeted action at
 * every update. {@link CursorController} is the engine default; a game whose cursor is not a still picture implements its own presenter.
 */
@FunctionalInterface
public interface CursorPresenter {
    /**
     * Shows the cursor of a context.
     *
     * @param context   the cursor context of the pointer
     * @param orderType the order type of the waiting targeted action, or {@code null} for none
     */
    void show(@NotNull CursorContext context, @Nullable OrderType orderType);
}
