package org.fogofwarlabs.sc4j.engine.client.cursor;

import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Presents the cursor of a pointer: a screen tells it the pointer's {@link CursorContext} and the order type of the waiting targeted action at
 * every update, for example the cursor step of the game screen ({@link org.fogofwarlabs.sc4j.engine.client.game.GameScreen#updateCursor}). The
 * engine default is the {@link CursorController}, which shows the still pictures of a {@link CursorSet} as the platform cursor. A game whose
 * cursor is not a still picture, for example an animated sheet it draws into the frame, implements its own presenter: it keeps the context and
 * the order type it is told and draws their cursor at its own scene time.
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
