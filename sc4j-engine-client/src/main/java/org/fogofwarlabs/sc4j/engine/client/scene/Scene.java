package org.fogofwarlabs.sc4j.engine.client.scene;

import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * One screen of a client: a menu, a lobby, a score screen or the game view. A {@link SceneSwitcher} opens it each time it switches to it,
 * updates and draws it every frame while it is current, and closes it when it is left unless it is the retained scene
 * ({@link SceneSwitcher#setRetainedScene}), which stays open. A scene that another scene covers for a while ({@link SceneSwitcher#cover}), for
 * example a loading screen, stays open, and the switcher neither updates nor draws it until it is current again. Popups and dialogs over it
 * are layers of the client's {@link org.fogofwarlabs.sc4j.engine.client.ui.UiLayerStack}.
 *
 * @param <C> the type of the context a scene opens with: the client's shared services
 * @param <S> the type of the surface a scene draws on
 */
public interface Scene<C, S> {
    /**
     * Opens the scene: loads what it shows. Called each time a switcher switches to the scene or covers a scene with it, before its next
     * {@link #update}, also while the scene is open: the retained scene that comes back or the current scene switched to again.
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
     * Handles an input event the scene's switcher hands to it ({@link SceneSwitcher#handleInput}) while it is the current scene and no layer
     * over it took the event. A scene that another scene covers ({@link SceneSwitcher#cover}) gets only the events the covering scene hands on.
     * The default ignores it.
     *
     * @param event the event
     * @return {@code true} if the scene used the event, {@code false} otherwise
     */
    default boolean handleInput(@NotNull InputEvent event) {
        return false;
    }

    /**
     * Closes the scene: releases what it holds. A switcher closes a scene it opened when the scene is left or the switcher closes, and the
     * retained scene ({@link SceneSwitcher#setRetainedScene}) only when the switcher closes, also if it never opened it. It closes no other
     * scene it never opened, such as a requested scene it never switched to or a scene that failed to open.
     */
    void close();
}
