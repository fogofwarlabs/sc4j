package org.fogofwarlabs.sc4j.engine.client.world.sprite;

import org.fogofwarlabs.sc4j.engine.client.projection.WorldProjection;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.visibility.Sighting;
import org.fogofwarlabs.sc4j.engine.visibility.SightingMemory;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Sorts the units and dying units of a game view ({@link GameView#getUnits()}, {@link GameView#getDyingUnits()}) into the draw order of a
 * projection: increasing depth ({@link WorldProjection#getDepth}), equal depths in view order with the units before the dying units. It sorts the
 * sightings of a {@link SightingMemory} the same way by their seen positions, equal depths in memory order. The lists and arrays are reused, so a
 * sort allocates nothing once they have grown to the unit count.
 */
public final class UnitDrawOrder {
    private final @NotNull List<@NotNull Unit> drawn;
    private final @NotNull List<@NotNull Unit> sorted;
    private final @NotNull List<@NotNull Sighting> sortedSightings;

    private float @NotNull [] depths;
    private int @NotNull [] order;

    /**
     * Creates a {@link UnitDrawOrder} instance.
     */
    public UnitDrawOrder() {
        this.drawn           = new ArrayList<>();
        this.sorted          = new ArrayList<>();
        this.sortedSightings = new ArrayList<>();

        this.depths = new float[0];
        this.order  = new int[0];
    }

    /**
     * Sorts the units and the dying units of a game view into the draw order of a projection.
     *
     * @param view       the game view
     * @param projection the projection of the world view
     * @return the units and the dying units in draw order, a list owned by this instance and valid until the next sort
     */
    public @NotNull List<@NotNull Unit> sort(@NotNull GameView view, @NotNull WorldProjection projection) {
        List<Unit> units = this.drawn;
        List<Unit> gameUnits = view.getUnits();

        units.clear();

        for (int index = 0; index < gameUnits.size(); index++) {
            units.add(gameUnits.get(index));
        }

        List<Unit> dyingUnits = view.getDyingUnits();

        for (int index = 0; index < dyingUnits.size(); index++) {
            units.add(dyingUnits.get(index));
        }

        int count = units.size();

        this.ensureCapacity(count);

        for (int index = 0; index < count; index++) {
            UnitView unitView = view.getUnitView(units.get(index));

            this.depths[index] = projection.getDepth(unitView.getX(), unitView.getY());
            this.order[index]  = index;
        }

        this.sortOrder(count);
        this.sorted.clear();

        for (int index = 0; index < count; index++) {
            this.sorted.add(units.get(this.order[index]));
        }

        return this.sorted;
    }

    /**
     * Sorts the sightings of a memory into the draw order of a projection by their seen positions.
     *
     * @param memory     the memory
     * @param projection the projection of the world view
     * @return the sightings in draw order, a list owned by this instance and valid until the next sort of sightings
     */
    public @NotNull List<@NotNull Sighting> sort(@NotNull SightingMemory memory, @NotNull WorldProjection projection) {
        List<Sighting> sightings = memory.getSightings();
        int count = sightings.size();

        this.ensureCapacity(count);

        for (int index = 0; index < count; index++) {
            Sighting sighting = sightings.get(index);

            this.depths[index] = projection.getDepth(sighting.getX(), sighting.getY());
            this.order[index]  = index;
        }

        this.sortOrder(count);
        this.sortedSightings.clear();

        for (int index = 0; index < count; index++) {
            this.sortedSightings.add(sightings.get(this.order[index]));
        }

        return this.sortedSightings;
    }

    private void ensureCapacity(int count) {
        if (this.depths.length < count) {
            this.depths = Arrays.copyOf(this.depths, count);
            this.order  = Arrays.copyOf(this.order, count);
        }
    }

    /**
     * Sorts the first indices of the order by increasing depth, equal depths in index order.
     */
    private void sortOrder(int count) {
        for (int index = 1; index < count; index++) {
            int current = this.order[index];
            int position = index - 1;

            while (position >= 0 && this.depths[this.order[position]] > this.depths[current]) {
                this.order[position + 1] = this.order[position];
                position--;
            }

            this.order[position + 1] = current;
        }
    }
}
