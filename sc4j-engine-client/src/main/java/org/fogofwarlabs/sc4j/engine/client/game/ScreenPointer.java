package org.fogofwarlabs.sc4j.engine.client.game;

/**
 * Gives the pointer position a game screen's parts follow: the camera driver's edge scroll at the parts step
 * ({@link GameScreen#updateParts(long, int)}), the engine cursor resolver ({@link StandardCursorResolver}) and the placement footprint at the
 * layout ({@link GameScreen#layOut}). A negative column is no pointer: the camera driver then scrolls toward no edge and the engine cursor
 * resolver finds the normal cursor. The engine default is the screen's input route, which keeps the position of the last pointer move
 * ({@link ScreenInput}); a game supplies its own ({@link GameScreen.Builder#setPointer}), for example one that reads the system cursor by the
 * game's own focus and window rules, or a fixed pointer.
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
