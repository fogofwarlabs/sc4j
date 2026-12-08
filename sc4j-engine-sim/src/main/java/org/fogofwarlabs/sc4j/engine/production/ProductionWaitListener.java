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
 * Tells the presentation of each producer whose front entry started to wait ({@link ProductionSystem#getWaitStarts()}) through the tick effect
 * journal of a simulation: each wait is an effect keyed by its tick and its producer, so a tick that a rollback runs again tells no wait twice. A
 * client adds it to the simulation that runs its game instead of scanning the producers every frame.
 * {@snippet :
 * simulation.addTickListener(new ProductionWaitListener(simulation.getEffects(), handler));
 *}
 * <p>
 * The handler hears the waits at the journal's play step, which the client calls after its ticks ({@link TickEffects#play()}). By then later
 * ticks may have run: a producer freed before the play step, whose slot another unit may have taken, is not told. The waits of a setup tick are
 * submitted with the tick {@link TickEffects#SETUP_TICK} and told at the next play step, for a listener added before the setup ticks. A wait
 * the handler heard stays told when a rollback removes it from its tick: the listener cancels nothing.
 * <p>
 * The listener finds the production system of a game once and keeps it while the game stays the same.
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
         * Called once for each producer whose front entry started to wait, when the journal plays the effect at its play step, while the
         * producer is still the unit that started to wait.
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
     * Called after a setup tick ran, before the first tick ({@link Simulation#setupTick}). A setup tick runs once and never again: the effects
     * it raised are final, and a listener submits them with the tick {@link TickEffects#SETUP_TICK}.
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
     * Submits every wait that started in the tick to the journal and drops them. Each wait keeps a reference to its producer and tells the
     * handler only while the reference still resolves to the producer.
     *
     * @param game the game in its state after the tick
     * @param tick the tick, {@code 0} for the first
     */
    @Override
    public void onTick(@NotNull Game game, int tick) {
        this.submitWaits(game, tick);
    }

    /**
     * Called after the game was restored to its state before a tick, which runs next: state derived from the later ticks is stale.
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
