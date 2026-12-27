package org.fogofwarlabs.sc4j.example.rules;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.BooleanColumn;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitOwnerChangedEvent;
import org.fogofwarlabs.sc4j.engine.production.ProductionAdvancingEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Pauses the production queues of the example's producers: a paused producer's queue neither starts nor advances its front entry, because the
 * system cancels its {@link ProductionAdvancingEvent}. A producer is not paused when it enters the game or changes its owner
 * ({@link UnitOwnerChangedEvent}).
 * <p>
 * Determinism contract: the pause of each unit is in a unit column, which the unit pool mixes into the state hash; the system draws no random
 * value and allocates nothing after it is attached.
 */
public final class ProductionPause implements GameSystem {
    /**
     * The key of the production pause system.
     */
    public static final @NotNull SystemKey<ProductionPause> KEY = SystemKey.of("example.production-pause", ProductionPause.class);

    /**
     * The unit column of the pauses: whether the unit's production queue is paused.
     */
    private static final @NotNull ColumnKey<BooleanColumn> PAUSED = ColumnKey.ofBoolean("example.production-paused", false,
                                                                                        ColumnReset.ON_ALLOCATE);

    private static <T> @NotNull T requireAttached(@Nullable T value) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The production pause is not attached.");
        }

        return value;
    }

    private @Nullable BooleanColumn paused;

    /**
     * Creates a {@link ProductionPause} instance that is not attached.
     */
    public ProductionPause() {
        this.paused = null;
    }

    /**
     * Checks whether a producer's queue is paused.
     *
     * @param producer the producer
     * @return {@code true} if the queue is paused, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    public boolean isPaused(@NotNull Unit producer) {
        return requireAttached(this.paused).get(producer.getIndex());
    }

    /**
     * Pauses or resumes a producer's queue.
     *
     * @param producer the producer
     * @param paused   whether the queue is paused
     * @throws IllegalStateException if the system is not attached
     */
    public void setPaused(@NotNull Unit producer, boolean paused) {
        requireAttached(this.paused).set(producer.getIndex(), paused);
    }


    /**
     * Declares the unit column of the pauses.
     *
     * @param registrar receives the columns
     */
    @Override
    public void declareColumns(@NotNull ColumnRegistrar registrar) {
        registrar.addColumn(Unit.KIND, PAUSED);
    }

    /**
     * Attaches the system to its game and listens to the production advances and the owner changes.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
        this.paused = game.getPool(Unit.KIND).getColumn(PAUSED);

        game.getEvents().addListener(ProductionAdvancingEvent.TYPE, this::onProductionAdvancing);
        game.getEvents().addListener(UnitOwnerChangedEvent.TYPE, this::onUnitOwnerChanged);
    }

    /**
     * Holds the queue of a paused producer.
     *
     * @param event the event
     */
    private void onProductionAdvancing(@NotNull ProductionAdvancingEvent event) {
        if (this.isPaused(event.getProducer())) {
            event.setCancelled(true);
        }
    }

    /**
     * Resumes the queue of a unit that changed its owner.
     *
     * @param event the event
     */
    private void onUnitOwnerChanged(@NotNull UnitOwnerChangedEvent event) {
        this.setPaused(event.getUnit(), false);
    }
}
