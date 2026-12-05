package org.fogofwarlabs.sc4j.engine.map;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.table.ContentSettings;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainGrid;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds what a game needs to know about its map: its name, its grid topology (square or isometric, the tile grid of its terrain), its terrain, the
 * start location of each map player slot, the neutral slots, the preplaced units, the content settings that replace initial values of the game's
 * tables, and typed extensions ({@link MapDataKey}) for the data of the map's format or of a mod beyond this model, such as triggers, locations or
 * the tile codes the client draws.
 * <p>
 * A loaded map is shared by every game of it, so it does not change after it is built: building it seals its terrain. A game reads it through
 * {@link org.fogofwarlabs.sc4j.engine.game.Game#getMap()} and its systems take the topology from it and the terrain from the game's own copy
 * ({@link org.fogofwarlabs.sc4j.engine.game.Game#getTerrain()}).
 */
public final class MapModel {
    /**
     * Builds {@link MapModel} instances.
     */
    public static final class Builder {
        private final @NotNull String name;
        private final @NotNull TerrainGrid terrain;

        private final @NotNull List<@NotNull StartLocation> startLocations;
        private final @NotNull List<@NotNull Integer> neutralSlots;

        private final @NotNull List<@NotNull PreplacedUnit> preplacedUnits;

        private @NotNull ContentSettings contentSettings;

        private final @NotNull List<@NotNull MapDataKey<?>> dataKeys;
        private final @NotNull List<@NotNull Object> dataValues;

        /**
         * Creates a {@link Builder} instance of a map without start locations, neutral slots, preplaced units, content settings and extensions.
         *
         * @param name    the map name
         * @param terrain the terrain, whose tile grid is the map's topology
         */
        public Builder(@NotNull String name, @NotNull TerrainGrid terrain) {
            this.name    = name;
            this.terrain = terrain;

            this.startLocations = new ArrayList<>();
            this.neutralSlots   = new ArrayList<>();

            this.preplacedUnits = new ArrayList<>();

            this.contentSettings = ContentSettings.EMPTY;

            this.dataKeys   = new ArrayList<>();
            this.dataValues = new ArrayList<>();
        }

        /**
         * Appends a start location.
         *
         * @param startLocation the start location
         * @return this instance for chaining
         */
        public @NotNull Builder addStartLocation(@NotNull StartLocation startLocation) {
            this.startLocations.add(startLocation);

            return this;
        }

        /**
         * Appends a neutral slot: a map player slot that belongs to the map rather than to a player, such as the owner of the resource
         * containers. A game setup gives it a neutral player.
         *
         * @param slotIndex the map player slot, at least {@code 0}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the slot is negative or already a neutral slot
         */
        public @NotNull Builder addNeutralSlot(int slotIndex) {
            if (slotIndex < 0 || this.neutralSlots.contains(slotIndex)) {
                throw Exceptions.newIllegalArgumentException("Invalid or repeated neutral slot: {0}", slotIndex);
            }

            this.neutralSlots.add(slotIndex);

            return this;
        }

        /**
         * Appends a preplaced unit; the units are placed in the order they were added.
         *
         * @param unit the preplaced unit
         * @return this instance for chaining
         */
        public @NotNull Builder addPreplacedUnit(@NotNull PreplacedUnit unit) {
            this.preplacedUnits.add(unit);

            return this;
        }

        /**
         * Sets the values that replace initial values of the game's tables.
         *
         * @param contentSettings the content settings
         * @return this instance for chaining
         */
        public @NotNull Builder setContentSettings(@NotNull ContentSettings contentSettings) {
            this.contentSettings = contentSettings;

            return this;
        }

        /**
         * Sets the data of an extension, replacing a previous value.
         *
         * @param <T>   the type of the data
         * @param key   the key of the extension
         * @param value the data
         * @return this instance for chaining
         */
        public <T> @NotNull Builder set(@NotNull MapDataKey<T> key, @NotNull T value) {
            int index = this.dataKeys.indexOf(key);

            if (index >= 0) {
                this.dataValues.set(index, value);
            } else {
                this.dataKeys.add(key);
                this.dataValues.add(value);
            }

            return this;
        }

        /**
         * Builds a {@link MapModel} instance of the values set so far and seals its terrain ({@link TerrainGrid#seal()}).
         *
         * @return the built {@link MapModel} instance
         */
        public @NotNull MapModel build() {
            this.terrain.seal();

            return new MapModel(this);
        }
    }

    private final @NotNull String name;
    private final @NotNull TerrainGrid terrain;

    private final @NotNull List<@NotNull StartLocation> startLocations;
    private final @NotNull List<@NotNull Integer> neutralSlots;

    private final @NotNull List<@NotNull PreplacedUnit> preplacedUnits;

    private final @NotNull ContentSettings contentSettings;

    private final @NotNull List<@NotNull MapDataKey<?>> dataKeys;
    private final @NotNull List<@NotNull Object> dataValues;

    private MapModel(@NotNull Builder builder) {
        this.name    = builder.name;
        this.terrain = builder.terrain;

        this.startLocations = List.copyOf(builder.startLocations);
        this.neutralSlots   = List.copyOf(builder.neutralSlots);

        this.preplacedUnits = List.copyOf(builder.preplacedUnits);

        this.contentSettings = builder.contentSettings;

        this.dataKeys   = List.copyOf(builder.dataKeys);
        this.dataValues = List.copyOf(builder.dataValues);
    }

    /**
     * @return the map name
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the grid topology of the map: the tile grid of its terrain
     */
    public @NotNull GridTopology getTopology() {
        return this.terrain.getTileGrid();
    }

    /**
     * @return the terrain
     */
    public @NotNull TerrainGrid getTerrain() {
        return this.terrain;
    }

    /**
     * @return the start locations in map order, unmodifiable
     */
    public @NotNull List<@NotNull StartLocation> getStartLocations() {
        return this.startLocations;
    }

    /**
     * @return the neutral slots in map order, unmodifiable: the map player slots that belong to the map rather than to a player, which a game setup gives neutral players
     */
    public @NotNull List<@NotNull Integer> getNeutralSlots() {
        return this.neutralSlots;
    }

    /**
     * @return the preplaced units in map order, unmodifiable
     */
    public @NotNull List<@NotNull PreplacedUnit> getPreplacedUnits() {
        return this.preplacedUnits;
    }

    /**
     * @return the values that replace initial values of the game's tables before the first tick
     */
    public @NotNull ContentSettings getContentSettings() {
        return this.contentSettings;
    }


    /**
     * Finds the start location of a map player slot.
     *
     * @param slotIndex the map player slot
     * @return the first start location of the slot in map order, or {@code null} if the slot has none
     */
    public @Nullable StartLocation findStartLocation(int slotIndex) {
        for (StartLocation location : this.startLocations) {
            if (location.getSlotIndex() == slotIndex) {
                return location;
            }
        }

        return null;
    }

    /**
     * Finds the data of an extension.
     *
     * @param <T> the type of the data
     * @param key the key of the extension
     * @return the data, or {@code null} if the map has none of the key
     */
    public <T> @Nullable T find(@NotNull MapDataKey<T> key) {
        int index = this.dataKeys.indexOf(key);

        return index >= 0 ? key.getType().cast(this.dataValues.get(index)) : null;
    }

    /**
     * Returns the data of an extension.
     *
     * @param <T> the type of the data
     * @param key the key of the extension
     * @return the data
     * @throws IllegalStateException if the map has no data of the key
     */
    public <T> @NotNull T get(@NotNull MapDataKey<T> key) {
        T value = this.find(key);

        if (value == null) {
            throw Exceptions.newIllegalStateException("The map {0} has no data {1}.", this.name, key);
        }

        return value;
    }
}
