package org.fogofwarlabs.sc4j.engine.animation;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.animation.system.AnimationSystem;
import org.fogofwarlabs.sc4j.engine.animation.system.StandardAnimationSystem;
import org.fogofwarlabs.sc4j.engine.animation.system.UnitVisualBinding;
import org.fogofwarlabs.sc4j.engine.animation.system.VisualState;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.VisualProperties;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.tick.PhaseSchedule;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Builds an engine-only game whose units play one animation program: the program is the {@link AnimationKind#IDLE} animation of one set, two
 * visuals name the set, a unit type shows the first visual, and the standard animation system binds the units with the given services and call
 * stack capacity, or as a given builder configures it, and runs as the only tick phase, in the running ticks or in the ticks of a given
 * schedule.
 */
public final class AnimationScenario {
    /**
     * The seed of the game.
     */
    public static final long SEED = 0x5eed_0e4aL;

    private static final int UNIT_LIMIT = 4;

    /**
     * Runs the animation system in the ticks of a schedule.
     */
    private static final class ScheduledPhase implements TickPhase {
        private final @NotNull StandardAnimationSystem system;
        private final @NotNull PhaseSchedule schedule;

        private ScheduledPhase(@NotNull StandardAnimationSystem system, @NotNull PhaseSchedule schedule) {
            this.system   = system;
            this.schedule = schedule;
        }

        @Override
        public @NotNull PhaseSchedule getSchedule() {
            return this.schedule;
        }

        @Override
        public void run(@NotNull Game game) {
            this.system.run(game);
        }
    }

    /**
     * Creates a program of the instructions without labels.
     *
     * @param instructions the instructions
     * @return the created program
     */
    public static @NotNull AnimationProgram createProgram(@NotNull List<@NotNull AnimationInstruction> instructions) {
        return new AnimationProgram(ContentId.of("test", "figure"), instructions, List.of());
    }


    private final @NotNull AnimationProgram program;
    private final @NotNull AnimationSet set;
    private final @NotNull VisualType visualType;
    private final @NotNull VisualType otherVisualType;
    private final @NotNull UnitType unitType;

    private final @NotNull Game game;

    /**
     * Creates an {@link AnimationScenario} instance with a game of one human player and no units.
     *
     * @param program           the program the units play
     * @param services          the animation services of the game
     * @param callStackCapacity the call stack capacity of the animation system
     */
    public AnimationScenario(@NotNull AnimationProgram program, @NotNull AnimationServices services, int callStackCapacity) {
        this(program, new StandardAnimationSystem.Builder().addBinding(new UnitVisualBinding())
                                                           .setServices(services)
                                                           .setCallStackCapacity(callStackCapacity));
    }

    /**
     * Creates an {@link AnimationScenario} instance with a game of one human player and no units, animated by the system the builder builds.
     *
     * @param program    the program the units play
     * @param animations the builder of the animation system, with its bindings, services, interpreter and call stack capacity
     */
    public AnimationScenario(@NotNull AnimationProgram program, @NotNull StandardAnimationSystem.Builder animations) {
        this(program, animations, PhaseSchedule.RUNNING);
    }

    /**
     * Creates an {@link AnimationScenario} instance with a game of one human player and no units, animated by the system the builder builds in
     * the ticks of a schedule.
     *
     * @param program    the program the units play
     * @param animations the builder of the animation system, with its bindings, services, interpreter and call stack capacity
     * @param schedule   the ticks the animation system runs in
     */
    public AnimationScenario(@NotNull AnimationProgram program, @NotNull StandardAnimationSystem.Builder animations, @NotNull PhaseSchedule schedule) {
        this.program         = program;
        this.set             = new AnimationSet.Builder(ContentId.of("test", "figure")).setAnimation(AnimationKind.IDLE, program, 0).build();
        this.visualType      = new VisualType(ContentId.of("test", "figure"));
        this.otherVisualType = new VisualType(ContentId.of("test", "other-figure"));
        this.unitType        = new UnitType(ContentId.of("test", "figure"));

        StandardAnimationSystem system = animations.build();
        GameDefinition.Builder builder = new GameDefinition.Builder().setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                                                                     .useSystem(AnimationSystem.KEY, context -> system)
                                                                     .addTickPhase(new ScheduledPhase(system, schedule));
        ContentRegistry content = builder.getContent();
        TypeDefinition<VisualType> visual = new TypeDefinition.Builder<>(VisualType.KIND).set(VisualProperties.ANIMATION_SET, this.set).build();

        content.setAnimations(new AnimationLibrary(List.of(), List.of(program), List.of(this.set)));
        content.register(this.visualType, visual);
        content.register(this.otherVisualType, visual);
        content.register(this.unitType, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.VISUAL, this.visualType).build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", new byte[0])).addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                                                                                       .setSeed(SEED)
                                                                                       .build();

        this.game = Game.create(builder.build(), setup);
    }

    /**
     * @return the program the units play
     */
    public @NotNull AnimationProgram getProgram() {
        return this.program;
    }

    /**
     * @return the animation set whose idle animation is the program
     */
    public @NotNull AnimationSet getSet() {
        return this.set;
    }

    /**
     * @return the visual of the unit type
     */
    public @NotNull VisualType getVisualType() {
        return this.visualType;
    }

    /**
     * @return the second visual that names the set
     */
    public @NotNull VisualType getOtherVisualType() {
        return this.otherVisualType;
    }

    /**
     * @return the game
     */
    public @NotNull Game getGame() {
        return this.game;
    }

    /**
     * @return the visual state of the units
     * @throws IllegalStateException if the animation system has no unit visuals
     */
    public @NotNull VisualState getState() {
        VisualState state = this.game.getSystem(AnimationSystem.KEY).findVisuals(Unit.KIND);

        if (state == null) {
            throw Exceptions.newIllegalStateException("The animation system has no unit visuals.");
        }

        return state;
    }


    /**
     * Spawns a complete unit of the unit type for the player at a position.
     *
     * @param x the x coordinate of the position
     * @param y the y coordinate of the position
     * @return the unit
     * @throws IllegalStateException if the unit pool is full
     */
    public @NotNull Unit spawnUnit(int x, int y) {
        Unit unit = this.game.getUnitLifecycle().spawn(this.game.getPlayer(0), this.unitType, x, y);

        if (unit == null) {
            throw Exceptions.newIllegalStateException("The unit pool is full.");
        }

        this.game.getUnitLifecycle().complete(unit);

        return unit;
    }
}
