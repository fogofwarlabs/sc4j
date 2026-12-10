package org.fogofwarlabs.sc4j.engine.client.game;

import org.fogofwarlabs.sc4j.engine.client.cursor.CursorContext;
import org.jetbrains.annotations.NotNull;

/**
 * Finds the cursor context of a game screen's pointer, which chooses the cursor picture.
 * <p>
 * The engine default is {@link StandardCursorResolver}; a game sets its own through {@link GameScreen#setCursorResolver}.
 */
@FunctionalInterface
public interface CursorResolver {
    /**
     * Finds the cursor context of the pointer.
     *
     * @return the cursor context
     */
    @NotNull CursorContext findContext();
}
