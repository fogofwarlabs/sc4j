package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickEffects;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Passes each producer whose front entry started to wait ({@link ProductionSystem#getWaitStarts()}) to a handler through the tick effect journal
 * of a simulation. Each wait is an effect keyed by its tick and its producer; a tick that runs again after a rollback passes no wait twice.
 * {@snippet :
 * simulation.addTickListener(new ProductionWaitListener(simulation.getEffects(), handler));
 *}
 * <p>
 * The handler receives the waits at the journal's play step ({@link TickEffects#play()}); a producer freed before the play step is skipped. The
 * waits of a setup tick are submitted with the tick {@link TickEffects#SETUP_TICK}. A wait the handler received is not cancelled when a
 * rollback removes it from its tick.
 * <p>
 * The listener keeps the waits of the production system of the last game it saw.
 */
public final class ProductionWaitListener implements TickListener {
    /**
     * The kind of the effects in the journal.
     */
    private static final @NotNull String EFFECT_KIND = "production.wait-started";

    /**
     * Receives a producer whose front entry started to wait.
     */
    @FunctionalInterface
    public interface Handler {
        /**
         * Called once for each producer whose front entry started to wait, at the journal's play step, while the producer is still alive in
         * its slot.
         *
         * @param producer the producer
         * @param verdict  the verdict the entry waits on, such as the capacity its owner lacks
         */
        void onWaitStarted(@NotNull Unit producer, @NotNull ActionVerdict verdict);
    }

    private final @NotNull TickEffects journal;
    private final @NotNull Handler handler;

    private @Nullable Game game;
    private @Nullable ProductionWaits waits;

    /**
     * Creates a {@link ProductionWaitListener} instance.
     *
     * @param journal the tick effect journal of the simulation
     * @param handler receives the producers whose front entry started to wait
     */
    public ProductionWaitListener(@NotNull TickEffects journal, @NotNull Handler handler) {
        this.journal = journal;
        this.handler = handler;

        this.game  = null;
        this.waits = null;
    }


    /**
     * Called after a setup tick ran, before the first tick ({@link Simulation#setupTick}). A setup tick never runs again; its effects are
     * submitted with the tick {@link TickEffects#SETUP_TICK}.
     * <p>
     * Submits every wait that started in the setup tick to the journal and drops them.
     *
     * @param game the game in its state after the setup tick
     */
    @Override
    public void onSetupTick(@NotNull Game game) {
        this.submitWaits(game, TickEffects.SETUP_TICK);
    }

    /**
     * Called after a tick ran, for the first time or again after a restore.
     * <p>
     * Submits every wait that started in the tick to the journal and drops them. A wait reaches the handler only while the reference to its
     * producer still resolves to it.
     *
     * @param game the game in its state after the tick
     * @param tick the tick, {@code 0} for the first
     */
    @Override
    public void onTick(@NotNull Game game, int tick) {
        this.submitWaits(game, tick);
    }

    /**
     * Called after the game is restored to its state before a tick, which runs next. The systems have rebuilt their local state.
     * <p>
     * Drops the waits of the run the restore discarded.
     *
     * @param game the game in its restored state
     * @param tick the tick that runs next
     */
    @Override
    public void onRestore(@NotNull Game game, int tick) {
        this.findWaitsOf(game).clear();
    }

    /**
     * Submits every wait the game holds to the journal with a tick and drops them.
     *
     * @param game the game
     * @param tick the tick of the waits, {@link TickEffects#SETUP_TICK} for the waits of a setup tick
     */
    private void submitWaits(@NotNull Game game, int tick) {
        ProductionWaits gameWaits = this.findWaitsOf(game);
        EntityPool<Unit> units = game.getPool(Unit.KIND);

        for (int index = 0; index < gameWaits.getCount(); index++) {
            Unit producer = gameWaits.getProducer(index);
            ActionVerdict verdict = gameWaits.getVerdict(index);
            long reference = units.encodeRef(producer);

            this.journal.submit(tick, producer, EFFECT_KIND, () -> {
                if (units.resolveEncoded(reference) == producer) {
                    this.handler.onWaitStarted(producer, verdict);
                }
            });
        }

        gameWaits.clear();
    }

    private @NotNull ProductionWaits findWaitsOf(@NotNull Game game) {
        ProductionWaits gameWaits = this.waits;

        if (this.game != game || gameWaits == null) {
            gameWaits = game.getSystem(ProductionSystem.KEY).getWaitStarts();

            this.game  = game;
            this.waits = gameWaits;
        }

        return gameWaits;
    }
}
