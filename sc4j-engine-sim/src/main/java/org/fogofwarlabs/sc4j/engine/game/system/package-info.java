/**
 * Defines the game systems: the replaceable parts of the simulation and how a game finds them.
 * <p>
 * A mod registers a factory per {@link org.fogofwarlabs.sc4j.engine.game.system.SystemKey} in a
 * {@link org.fogofwarlabs.sc4j.engine.game.system.SystemRegistry}; registering a key again replaces the factory at its position. A game creates
 * every system once and attaches them in registration order ({@link org.fogofwarlabs.sc4j.engine.game.system.SystemSet}). A system resolves the
 * systems and columns it needs in {@link org.fogofwarlabs.sc4j.engine.game.system.GameSystem#attach} and declares its per-entity state as
 * columns ({@link org.fogofwarlabs.sc4j.engine.game.system.GameSystem#declareColumns},
 * {@link org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar}).
 * <p>
 * The replaceable engine systems have their interfaces and keys in their own packages. Every system is reached by its key
 * ({@link org.fogofwarlabs.sc4j.engine.game.Game#getSystem}, {@link org.fogofwarlabs.sc4j.engine.game.Game#findSystem}). A key may hold the
 * default ({@link org.fogofwarlabs.sc4j.engine.game.system.SystemKey#hasDefault()}) a game uses when its definition registers no system under the
 * key. Smaller differences inside a system are event listeners ({@link org.fogofwarlabs.sc4j.engine.event.EventBus}).
 */
package org.fogofwarlabs.sc4j.engine.game.system;
