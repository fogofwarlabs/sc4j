package org.fogofwarlabs.sc4j.engine.client.game;

import org.fogofwarlabs.sc4j.engine.client.cursor.CursorContext;
import org.jetbrains.annotations.NotNull;

/**
 * Finds the cursor context of a game screen's pointer, which chooses the cursor picture: the engine default is {@link StandardCursorResolver}; a
 * game sets its own ({@link GameScreen#setCursorResolver}), for example one that answers its own contexts ({@link CursorContext#of}) and asks
 * the engine default otherwise.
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
