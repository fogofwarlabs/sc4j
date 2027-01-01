package org.fogofwarlabs.sc4j.engine.game.tick;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.system.SystemRegistry;
import org.fogofwarlabs.sc4j.engine.game.system.SystemSet;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds the ordered phases of one game's ticks, fixed when the game is created. The phases of each tick kind (advancing, paused, setup) and their
 * schedules are resolved into arrays then; a tick skips a phase whose period is not due ({@link PhaseSchedule#isDue}).
 */
public final class TickPhaseList {
    /**
     * Builds {@link TickPhaseList} instances: the phase order a mod registers, with phases that are objects and phases that are game systems.
     */
    public static final class Builder {
        /**
         * Names a phase of a game system: the system's key and the selector of its phase.
         *
         * @param <S> the system type
         */
        private static final class SystemPhase<S extends GameSystem> {
            private final @NotNull SystemKey<S> key;
            private final @NotNull TickPhaseSelector<? super S> selector;

            private SystemPhase(@NotNull SystemKey<S> key, @NotNull TickPhaseSelector<? super S> selector) {
                this.key      = key;
                this.selector = selector;
            }

            private @NotNull TickPhase resolve(@NotNull SystemSet systems) {
                return this.selector.selectPhase(systems.get(this.key));
            }
        }

        private final @NotNull List<@Nullable TickPhase> phases;
        private final @NotNull List<@Nullable SystemPhase<?>> systemPhases;
        private final @NotNull List<@Nullable SystemKey<?>> afterAnchors;

        /**
         * Creates a {@link Builder} instance without phases.
         */
        public Builder() {
            this.phases       = new ArrayList<>();
            this.systemPhases = new ArrayList<>();
            this.afterAnchors = new ArrayList<>();
        }

        /**
         * Creates a {@link Builder} instance with the phases of another builder.
         *
         * @param other the builder to copy
         */
        public Builder(@NotNull Builder other) {
            this.phases       = new ArrayList<>(other.phases);
            this.systemPhases = new ArrayList<>(other.systemPhases);
            this.afterAnchors = new ArrayList<>(other.afterAnchors);
        }

        /**
         * @return the number of listed phases
         */
        public int getCount() {
            return this.phases.size();
        }


        /**
         * Appends a phase object, shared by every game of the definition.
         *
         * @param phase the phase
         * @return this instance for chaining
         */
        public @NotNull Builder add(@NotNull TickPhase phase) {
            this.phases.add(phase);
            this.systemPhases.add(null);
            this.afterAnchors.add(null);

            return this;
        }

        /**
         * Appends a game system that is also a phase; each game runs its own instance of the system. The game checks when it is created that the
         * system registered under the key is a {@link TickPhase}.
         *
         * @param <S> the system type
         * @param key the key of the system
         * @return this instance for chaining
         */
        public <S extends GameSystem> @NotNull Builder add(@NotNull SystemKey<S> key) {
            return this.add(key, Builder::requirePhase);
        }

        /**
         * Appends a phase of a game system; each game runs the phase its own instance of the system selects.
         *
         * @param <S>      the system type
         * @param key      the key of the system
         * @param selector selects the phase of the system
         * @return this instance for chaining
         */
        public <S extends GameSystem> @NotNull Builder add(@NotNull SystemKey<S> key, @NotNull TickPhaseSelector<? super S> selector) {
            this.phases.add(null);
            this.systemPhases.add(new SystemPhase<>(key, selector));
            this.afterAnchors.add(null);

            return this;
        }

        /**
         * Returns a system as its own phase.
         *
         * @throws IllegalStateException if the system is no tick phase
         */
        private static @NotNull TickPhase requirePhase(@NotNull GameSystem system) {
            if (!(system instanceof TickPhase phase)) {
                throw Exceptions.newIllegalStateException("The system {0} is listed as a tick phase but is none.", system);
            }

            return phase;
        }

        /**
         * Inserts a phase object, shared by every game of the definition, directly before the first listed phase of a game system.
         *
         * @param anchor the key of the system the phase runs before
         * @param phase  the phase
         * @return this instance for chaining
         * @throws IllegalArgumentException if no phase of the anchor system is listed
         */
        public @NotNull Builder addBefore(@NotNull SystemKey<?> anchor, @NotNull TickPhase phase) {
            this.insertBefore(this.findFirstIndex(anchor), phase, null);

            return this;
        }

        /**
         * Inserts a game system that is also a phase directly before the first listed phase of another game system; each game runs its own
         * instance of the system. The game checks when it is created that the system registered under the key is a {@link TickPhase}.
         *
         * @param <S>    the system type
         * @param anchor the key of the system the phase runs before
         * @param key    the key of the system
         * @return this instance for chaining
         * @throws IllegalArgumentException if no phase of the anchor system is listed
         */
        public <S extends GameSystem> @NotNull Builder addBefore(@NotNull SystemKey<?> anchor, @NotNull SystemKey<S> key) {
            return this.addBefore(anchor, key, Builder::requirePhase);
        }

        /**
         * Inserts a phase of a game system directly before the first listed phase of another game system; each game runs the phase its own
         * instance of the system selects.
         *
         * @param <S>      the system type
         * @param anchor   the key of the system the phase runs before
         * @param key      the key of the system
         * @param selector selects the phase of the system
         * @return this instance for chaining
         * @throws IllegalArgumentException if no phase of the anchor system is listed
         */
        public <S extends GameSystem> @NotNull Builder addBefore(@NotNull SystemKey<?> anchor,
                                                                 @NotNull SystemKey<S> key, @NotNull TickPhaseSelector<? super S> selector) {
            this.insertBefore(this.findFirstIndex(anchor), null, new SystemPhase<>(key, selector));

            return this;
        }

        /**
         * Inserts a phase object, shared by every game of the definition, after the last listed phase of a game system and the phases inserted
         * after that system before.
         *
         * @param anchor the key of the system the phase runs after
         * @param phase  the phase
         * @return this instance for chaining
         * @throws IllegalArgumentException if no phase of the anchor system is listed
         */
        public @NotNull Builder addAfter(@NotNull SystemKey<?> anchor, @NotNull TickPhase phase) {
            this.insert(this.findAfterIndex(anchor), phase, null, anchor);

            return this;
        }

        /**
         * Inserts a game system that is also a phase after the last listed phase of another game system and the phases inserted after that system
         * before; each game runs its own instance of the system. The game checks when it is created that the system registered under the key is
         * a {@link TickPhase}.
         *
         * @param <S>    the system type
         * @param anchor the key of the system the phase runs after
         * @param key    the key of the system
         * @return this instance for chaining
         * @throws IllegalArgumentException if no phase of the anchor system is listed
         */
        public <S extends GameSystem> @NotNull Builder addAfter(@NotNull SystemKey<?> anchor, @NotNull SystemKey<S> key) {
            return this.addAfter(anchor, key, Builder::requirePhase);
        }

        /**
         * Inserts a phase of a game system after the last listed phase of another game system and the phases inserted after that system before;
         * each game runs the phase its own instance of the system selects.
         *
         * @param <S>      the system type
         * @param anchor   the key of the system the phase runs after
         * @param key      the key of the system
         * @param selector selects the phase of the system
         * @return this instance for chaining
         * @throws IllegalArgumentException if no phase of the anchor system is listed
         */
        public <S extends GameSystem> @NotNull Builder addAfter(@NotNull SystemKey<?> anchor,
                                                                @NotNull SystemKey<S> key, @NotNull TickPhaseSelector<? super S> selector) {
            this.insert(this.findAfterIndex(anchor), null, new SystemPhase<>(key, selector), anchor);

            return this;
        }

        /**
         * Inserts a phase before a listed phase; the inserted phase joins the phases inserted after the same system as the listed phase.
         */
        private void insertBefore(int index, @Nullable TickPhase phase, @Nullable SystemPhase<?> systemPhase) {
            this.insert(index, phase, systemPhase, this.afterAnchors.get(index));
        }

        private void insert(int index, @Nullable TickPhase phase, @Nullable SystemPhase<?> systemPhase, @Nullable SystemKey<?> afterAnchor) {
            this.phases.add(index, phase);
            this.systemPhases.add(index, systemPhase);
            this.afterAnchors.add(index, afterAnchor);
        }

        /**
         * Finds the position of the first listed phase of a game system.
         *
         * @throws IllegalArgumentException if no phase of the system is listed
         */
        private int findFirstIndex(@NotNull SystemKey<?> anchor) {
            for (int index = 0; index < this.systemPhases.size(); index++) {
                SystemPhase<?> systemPhase = this.systemPhases.get(index);

                if (systemPhase != null && systemPhase.key == anchor) {
                    return index;
                }
            }

            throw Exceptions.newIllegalArgumentException("No tick phase of the system {0} is listed.", anchor);
        }

        /**
         * Finds the position after the last listed phase of a game system and the phases inserted after the system, or after one of those phases,
         * before.
         *
         * @throws IllegalArgumentException if no phase of the system is listed
         */
        private int findAfterIndex(@NotNull SystemKey<?> anchor) {
            for (int index = this.systemPhases.size() - 1; index >= 0; index--) {
                SystemPhase<?> systemPhase = this.systemPhases.get(index);

                if (systemPhase != null && systemPhase.key == anchor) {
                    List<SystemKey<?>> groupKeys = new ArrayList<>();
                    int afterIndex = index + 1;

                    groupKeys.add(anchor);

                    while (afterIndex < this.afterAnchors.size() && groupKeys.contains(this.afterAnchors.get(afterIndex))) {
                        SystemPhase<?> groupPhase = this.systemPhases.get(afterIndex);

                        if (groupPhase != null) {
                            groupKeys.add(groupPhase.key);
                        }

                        afterIndex++;
                    }

                    return afterIndex;
                }
            }

            throw Exceptions.newIllegalArgumentException("No tick phase of the system {0} is listed.", anchor);
        }

        /**
         * Removes every listed phase.
         *
         * @return this instance for chaining
         */
        public @NotNull Builder clear() {
            this.phases.clear();
            this.systemPhases.clear();
            this.afterAnchors.clear();

            return this;
        }

        /**
         * Checks that every system phase is registered or has a default.
         *
         * @param systems the system registrations
         * @throws IllegalStateException if a system phase is not registered and its key has no default
         */
        public void checkSystems(@NotNull SystemRegistry systems) {
            for (SystemPhase<?> systemPhase : this.systemPhases) {
                if (systemPhase != null && !systemPhase.key.hasDefault() && !systems.contains(systemPhase.key)) {
                    throw Exceptions.newIllegalStateException("The tick phase system {0} is not registered.", systemPhase.key);
                }
            }
        }

        /**
         * Builds a {@link TickPhaseList} instance for one game: system phases resolve to the game's systems.
         *
         * @param systems the systems of the game
         * @return the built {@link TickPhaseList} instance
         * @throws IllegalArgumentException if a system phase is not registered
         * @throws IllegalStateException    if a listed phase is missing or a system listed as its own phase is no {@link TickPhase}
         */
        public @NotNull TickPhaseList build(@NotNull SystemSet systems) {
            TickPhase[] resolved = new TickPhase[this.phases.size()];

            for (int index = 0; index < resolved.length; index++) {
                TickPhase phase = this.phases.get(index);
                SystemPhase<?> systemPhase = this.systemPhases.get(index);

                if (phase == null && systemPhase != null) {
                    phase = systemPhase.resolve(systems);
                }

                if (phase == null) {
                    throw Exceptions.newIllegalStateException("The tick phase at position {0} is missing.", index);
                }

                resolved[index] = phase;
            }

            return new TickPhaseList(resolved);
        }
    }

    /**
     * Runs the phases of one tick kind whose schedule is due at the game's game time, in list order.
     */
    private static void runPhases(@NotNull TickPhase @NotNull [] phases, @NotNull PhaseSchedule @NotNull [] schedules, @NotNull Game game) {
        int gameTime = game.getClock().getGameTime();

        for (int index = 0; index < phases.length; index++) {
            if (schedules[index].isDue(gameTime)) {
                phases[index].run(game);
            }
        }
    }

    private static @NotNull PhaseSchedule @NotNull [] collectSchedules(@NotNull List<@NotNull TickPhase> phases) {
        PhaseSchedule[] schedules = new PhaseSchedule[phases.size()];

        for (int index = 0; index < schedules.length; index++) {
            schedules[index] = phases.get(index).getSchedule();
        }

        return schedules;
    }

    private final @NotNull TickPhase @NotNull [] phases;
    private final @NotNull PhaseSchedule @NotNull [] schedules;

    private final @NotNull TickPhase @NotNull [] pausedPhases;
    private final @NotNull PhaseSchedule @NotNull [] pausedSchedules;

    private final @NotNull TickPhase @NotNull [] setupPhases;
    private final @NotNull PhaseSchedule @NotNull [] setupSchedules;

    private TickPhaseList(@NotNull TickPhase @NotNull [] phases) {
        List<TickPhase> paused = new ArrayList<>();
        List<TickPhase> setup = new ArrayList<>();

        for (TickPhase phase : phases) {
            PhaseSchedule schedule = phase.getSchedule();

            if (schedule.isRunWhilePaused()) {
                paused.add(phase);
            }

            if (schedule.isRunInSetup()) {
                setup.add(phase);
            }
        }

        this.phases    = phases;
        this.schedules = collectSchedules(List.of(phases));

        this.pausedPhases    = paused.toArray(new TickPhase[0]);
        this.pausedSchedules = collectSchedules(paused);

        this.setupPhases    = setup.toArray(new TickPhase[0]);
        this.setupSchedules = collectSchedules(setup);
    }

    /**
     * @return the number of phases
     */
    public int getCount() {
        return this.phases.length;
    }

    /**
     * Returns one phase.
     *
     * @param index the position in run order
     * @return the phase
     */
    public @NotNull TickPhase get(int index) {
        return this.phases[index];
    }


    /**
     * Runs every phase of a tick that advances the game whose schedule is due at the game time, in list order.
     *
     * @param game the game
     */
    void runRunning(@NotNull Game game) {
        runPhases(this.phases, this.schedules, game);
    }

    /**
     * Runs the phases of a paused tick whose schedule is due at the game time, in list order.
     *
     * @param game the game
     */
    void runPaused(@NotNull Game game) {
        runPhases(this.pausedPhases, this.pausedSchedules, game);
    }

    /**
     * Runs the phases of a setup tick whose schedule is due at the game time, in list order.
     *
     * @param game the game
     */
    void runSetup(@NotNull Game game) {
        runPhases(this.setupPhases, this.setupSchedules, game);
    }
}
