package org.fogofwarlabs.sc4j.engine.event;

import org.fogofwarlabs.sc4j.engine.game.system.SystemContext;
import org.jetbrains.annotations.NotNull;

/**
 * Adds event listeners to a new game ({@link org.fogofwarlabs.sc4j.engine.game.GameDefinition.Builder#addEventListeners}). The game calls the
 * factories in registration order while it is created, after its systems are attached and before its initializers.
 * <p>
 * The factory calls {@link EventBus#addListener} itself and passes a returned {@link Subscription} to a listener object that controls its own
 * registration. A system that listens is taken from the context ({@link SystemContext#require}) and registered by a method reference.
 * <p>
 * Determinism contract: the factory reads only the context, adds the same listeners in the same order for the same setup and map, draws no
 * random value and changes no simulation state.
 */
@FunctionalInterface
public interface EventListenerFactory {
    /**
     * Adds the listeners of a new game.
     *
     * @param context the setup, the map and the attached systems of the game
     * @param events  the event bus of the game, open for registration
     */
    void addListeners(@NotNull SystemContext context, @NotNull EventBus events);
}
