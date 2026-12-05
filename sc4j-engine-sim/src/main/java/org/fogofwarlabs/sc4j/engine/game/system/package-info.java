/**
 * Defines the game systems: the replaceable parts of the simulation and how a game finds them.
 * <p>
 * A mod registers a factory per {@link org.fogofwarlabs.sc4j.engine.game.system.SystemKey} in a
 * {@link org.fogofwarlabs.sc4j.engine.game.system.SystemRegistry}; registering a key again replaces the factory at its position, which is how a mod
 * replaces an engine default system as a whole. When a game is created, every factory creates its system once, in registration order, and the systems
 * are attached in the same order ({@link org.fogofwarlabs.sc4j.engine.game.system.SystemSet}). A system resolves the other systems and the columns it
 * needs in {@link org.fogofwarlabs.sc4j.engine.game.system.GameSystem#attach} and keeps them in fields; nothing looks a system up per tick.
 * <p>
 * A system declares the per-entity state it keeps as columns of the entity kinds
 * ({@link org.fogofwarlabs.sc4j.engine.game.system.GameSystem#declareColumns}, {@link org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar}),
 * which the game creates in its pools before the systems are attached.
 * <p>
 * The replaceable engine systems have their interfaces and keys in their own packages ({@code engine.movement}, {@code engine.path},
 * {@code engine.collision}, {@code engine.spatial}, {@code engine.visibility}, {@code engine.animation.system}, {@code engine.combat},
 * {@code engine.economy}, {@code engine.production}, {@code engine.rules.requirement}, {@code engine.order}). Every system, engine default or the
 * mod's own, is reached by its key ({@link org.fogofwarlabs.sc4j.engine.game.Game#getSystem},
 * {@link org.fogofwarlabs.sc4j.engine.game.Game#findSystem}); a lookup is one array read. The game definition registers a default for every engine
 * system other systems use and a mod leaves out ({@link org.fogofwarlabs.sc4j.engine.game.system.SystemRegistry#useDefault}), mostly null objects
 * such as a visibility under which every player sees everything, so a system gets the systems it uses in its attach and checks no presence. Smaller
 * differences inside a system are hooks ({@code engine.hook}).
 */
package org.fogofwarlabs.sc4j.engine.game.system;
