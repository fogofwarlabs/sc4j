package org.fogofwarlabs.sc4j.engine.client.scene;

import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Defines one screen of a client, such as a menu, a lobby or the game view. A {@link SceneSwitcher} opens it each time it switches to it, updates and
 * draws it every frame while it is current, and closes it when it is left unless it is the retained scene ({@link SceneSwitcher#setRetainedScene}). A
 * covered scene ({@link SceneSwitcher#cover}) stays open but is neither updated nor drawn.
 *
 * @param <C> the type of the client's shared services a scene opens with
 * @param <S> the type of the surface a scene draws on
 */
public interface Scene<C, S> {
    /**
     * Prepares what the scene shows before a loading scene switches to it or while one covers it ({@link SceneSwitcher#cover}): queues the
     * {@link LoadingTask}s of what the scene still has to load, which the loading scene advances every frame and hands over to the scene once they
     * finished. The scene's next {@link #open} uses what its tasks loaded, and loads it itself when the scene was not prepared. A covered scene
     * stays open and uses it from its next {@link #update}; it is prepared again each time its tasks finished until it queues none. A
     * {@link SceneSwitcher} does not call it. The default queues none.
     *
     * @param loading the loading service of the loading scene
     */
    default void prepare(@NotNull LoadingService loading) {
    }

    /**
     * Opens the scene and loads what it shows. A switcher calls it before the next {@link #update} each time it switches to the scene or covers a
     * scene with it, also when the scene is already open.
     *
     * @param context the client's shared services
     * @throws IOException if a resource of the scene cannot be read
     */
    void open(@NotNull C context) throws IOException;

    /**
     * Updates the scene at the supplied time.
     *
     * @param time the client time in milliseconds
     */
    void update(long time);

    /**
     * Draws the scene.
     *
     * @param surface the surface
     * @throws IOException if a resource the scene draws cannot be read
     */
    void draw(@NotNull S surface) throws IOException;

    /**
     * Handles an input event while the scene is current and no layer over it took the event ({@link SceneSwitcher#handleInput}). A covered scene
     * gets only the events the covering scene hands on. The default returns {@code false}.
     *
     * @param event the event
     * @return {@code true} if the scene used the event, {@code false} otherwise
     */
    default boolean handleInput(@NotNull InputEvent event) {
        return false;
    }

    /**
     * Closes the scene and releases what it holds. A switcher closes a scene it opened when the scene is left or the switcher closes, and the
     * retained scene only when the switcher closes, also if it never opened it. It closes no other scene it never opened.
     */
    void close();
}
