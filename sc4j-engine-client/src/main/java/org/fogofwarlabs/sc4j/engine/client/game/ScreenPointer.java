package org.fogofwarlabs.sc4j.engine.client.game;

/**
 * Gives the pointer position that a game screen's parts follow: the edge scroll, the cursor and the placement footprint.
 * <p>
 * A negative column means no pointer. The engine default is {@link ScreenInput}; a game supplies its own through
 * {@link GameScreen.Builder#setPointer}.
 */
public interface ScreenPointer {
    /**
     * @return the logical column of the pointer, negative without pointer
     */
    float getPointerX();

    /**
     * @return the logical row of the pointer
     */
    float getPointerY();
}
