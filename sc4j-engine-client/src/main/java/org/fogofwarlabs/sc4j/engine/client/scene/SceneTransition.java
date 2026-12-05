package org.fogofwarlabs.sc4j.engine.client.scene;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Runs between two scenes of a {@link SceneSwitcher}: while it runs, the outgoing scene stays current (updated and drawn) and
 * the transition draws over it; when it completes, the switcher switches to the incoming scene. A transition object runs once.
 * <p>
 * While a scene covers the outgoing scene ({@link SceneSwitcher#cover}), the transition runs on but is not drawn, and the switch at its
 * end replaces the covered scene.
 *
 * @param <S> the type of the surface the scenes draw on
 */
public interface SceneTransition<S> {
    /**
     * Starts the transition at the supplied time; called once, on the first frame the switcher applies it.
     *
     * @param time the client time in milliseconds
     */
    void start(long time);

    /**
     * Advances the transition.
     *
     * @param time the client time in milliseconds
     * @return {@code true} if the transition is complete and the switcher switches scenes, {@code false} otherwise
     */
    boolean update(long time);

    /**
     * Draws the transition over the scenes.
     *
     * @param surface the surface
     * @throws IOException if a resource the transition draws cannot be read
     */
    void draw(@NotNull S surface) throws IOException;
}
