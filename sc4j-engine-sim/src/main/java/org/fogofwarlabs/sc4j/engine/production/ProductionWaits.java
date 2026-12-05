package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * Holds the producers whose front entry started to wait in the latest tick that had one, each with the verdict it waits on, such as the
 * capacity its owner lacks: output of the tick for the presentation, neither hashed nor snapshotted. A {@link ProductionWaitListener} takes them
 * after every tick through the tick effect journal; the first wait of a later tick drops the waits no listener took.
 * <p>
 * Recording allocates nothing once the arrays hold the largest number of waits of a tick so far.
 */
public final class ProductionWaits {
    /**
     * The waits of a production system that has none.
     */
    public static final @NotNull ProductionWaits NONE = new ProductionWaits();

    private static final int INITIAL_CAPACITY = 4;
    private static final int NO_TICK = -1;

    private int tick;

    private @Nullable Unit @NotNull [] producers;
    private @Nullable ActionVerdict @NotNull [] verdicts;
    private int count;

    /**
     * Creates a {@link ProductionWaits} instance without waits.
     */
    ProductionWaits() {
        this.tick = NO_TICK;

        this.producers = new Unit[INITIAL_CAPACITY];
        this.verdicts  = new ActionVerdict[INITIAL_CAPACITY];
        this.count     = 0;
    }

    /**
     * @return the number of waits held
     */
    public int getCount() {
        return this.count;
    }

    /**
     * Returns the producer of a held wait.
     *
     * @param index the index of the wait, {@code 0} up to {@link #getCount()} minus one
     * @return the producer
     * @throws IndexOutOfBoundsException if no wait has the index
     */
    public @NotNull Unit getProducer(int index) {
        Unit producer = this.producers[this.checkIndex(index)];

        if (producer == null) {
            throw Exceptions.newIllegalStateException("The wait {0} is not held.", index);
        }

        return producer;
    }

    /**
     * Returns the verdict a held wait waits on.
     *
     * @param index the index of the wait, {@code 0} up to {@link #getCount()} minus one
     * @return the verdict, never {@link ActionVerdict#ALLOWED}
     * @throws IndexOutOfBoundsException if no wait has the index
     */
    public @NotNull ActionVerdict getVerdict(int index) {
        ActionVerdict verdict = this.verdicts[this.checkIndex(index)];

        if (verdict == null) {
            throw Exceptions.newIllegalStateException("The wait {0} is not held.", index);
        }

        return verdict;
    }


    /**
     * Records that the front entry of a producer started to wait, after dropping the waits of an earlier tick.
     *
     * @param currentTick the running tick
     * @param producer    the producer
     * @param verdict     the verdict the entry waits on
     */
    void record(int currentTick, @NotNull Unit producer, @NotNull ActionVerdict verdict) {
        if (currentTick != this.tick) {
            this.clear();

            this.tick = currentTick;
        }

        if (this.count == this.producers.length) {
            this.producers = Arrays.copyOf(this.producers, this.count * 2);
            this.verdicts  = Arrays.copyOf(this.verdicts, this.count * 2);
        }

        this.producers[this.count] = producer;
        this.verdicts[this.count]  = verdict;
        this.count++;
    }

    /**
     * Drops every held wait.
     */
    public void clear() {
        Arrays.fill(this.producers, 0, this.count, null);
        Arrays.fill(this.verdicts, 0, this.count, null);

        this.count = 0;
    }

    private int checkIndex(int index) {
        if (index < 0 || index >= this.count) {
            throw Exceptions.newIndexOutOfBoundsException("No wait {0} of {1}.", index, this.count);
        }

        return index;
    }
}
