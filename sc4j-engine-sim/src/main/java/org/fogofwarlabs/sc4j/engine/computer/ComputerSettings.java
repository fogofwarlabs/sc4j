package org.fogofwarlabs.sc4j.engine.computer;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the settings of the engine default computer player ({@link StandardComputerController}) and its default strategies: the orders it gives,
 * the numbers its decisions follow and whether it sees the whole map.
 */
public final class ComputerSettings {
    /**
     * The number of workers when the mod sets none.
     */
    public static final int DEFAULT_WORKER_TARGET = 10;
    /**
     * The free capacity below which the capacity provider is built when the mod sets none.
     */
    public static final int DEFAULT_CAPACITY_MARGIN = 4;
    /**
     * The number of production buildings when the mod sets none.
     */
    public static final int DEFAULT_PRODUCTION_BUILDING_TARGET = 2;
    /**
     * The size of the first attack wave when the mod sets none.
     */
    public static final int DEFAULT_FIRST_WAVE_SIZE = 6;
    /**
     * The growth of the attack waves when the mod sets none.
     */
    public static final int DEFAULT_WAVE_GROWTH = 2;
    /**
     * The largest attack wave size when the mod sets none.
     */
    public static final int DEFAULT_MAXIMUM_WAVE_SIZE = 16;
    /**
     * The building search radius in tiles when the mod sets none.
     */
    public static final int DEFAULT_BUILD_RADIUS = 12;
    /**
     * The spacing in world units between buildings when the mod sets none.
     */
    public static final int DEFAULT_BUILDING_SPACING = 16;
    /**
     * The distance in world units between buildings and resource containers when the mod sets none.
     */
    public static final int DEFAULT_RESOURCE_CLEARANCE = 96;
    /**
     * The resource search range in world units when the mod sets none.
     */
    public static final int DEFAULT_RESOURCE_SEARCH_RANGE = 640;

    /**
     * Builds {@link ComputerSettings} instances. The defaults: {@value #DEFAULT_WORKER_TARGET} workers, a capacity margin of
     * {@value #DEFAULT_CAPACITY_MARGIN}, {@value #DEFAULT_PRODUCTION_BUILDING_TARGET} production buildings, a first wave of
     * {@value #DEFAULT_FIRST_WAVE_SIZE} fighting units growing by {@value #DEFAULT_WAVE_GROWTH} per wave up to {@value #DEFAULT_MAXIMUM_WAVE_SIZE},
     * a building search radius of {@value #DEFAULT_BUILD_RADIUS} tiles, a spacing of {@value #DEFAULT_BUILDING_SPACING} world units between
     * buildings, a clearance of {@value #DEFAULT_RESOURCE_CLEARANCE} world units from resource containers, a resource search range of
     * {@value #DEFAULT_RESOURCE_SEARCH_RANGE} world units, and a computer player that knows only what its player sees.
     */
    public static final class Builder {
        private final @NotNull OrderType gatherOrder;
        private final @NotNull OrderType attackMoveOrder;

        private int workerTarget;
        private int capacityMargin;
        private int productionBuildingTarget;

        private int firstWaveSize;
        private int waveGrowth;
        private int maximumWaveSize;

        private int buildRadius;
        private int buildingSpacing;
        private int resourceClearance;
        private int resourceSearchRange;

        private boolean omniscient;

        /**
         * Creates a {@link Builder} instance with the default numbers.
         *
         * @param gatherOrder     the order type a worker gets to gather from a resource container
         * @param attackMoveOrder the order type an attack wave gets towards the enemy
         */
        public Builder(@NotNull OrderType gatherOrder, @NotNull OrderType attackMoveOrder) {
            this.gatherOrder     = gatherOrder;
            this.attackMoveOrder = attackMoveOrder;

            this.workerTarget             = DEFAULT_WORKER_TARGET;
            this.capacityMargin           = DEFAULT_CAPACITY_MARGIN;
            this.productionBuildingTarget = DEFAULT_PRODUCTION_BUILDING_TARGET;

            this.firstWaveSize   = DEFAULT_FIRST_WAVE_SIZE;
            this.waveGrowth      = DEFAULT_WAVE_GROWTH;
            this.maximumWaveSize = DEFAULT_MAXIMUM_WAVE_SIZE;

            this.buildRadius         = DEFAULT_BUILD_RADIUS;
            this.buildingSpacing     = DEFAULT_BUILDING_SPACING;
            this.resourceClearance   = DEFAULT_RESOURCE_CLEARANCE;
            this.resourceSearchRange = DEFAULT_RESOURCE_SEARCH_RANGE;

            this.omniscient = false;
        }

        /**
         * Sets the number of workers the computer player trains.
         *
         * @param workerTarget the number of workers, at least {@code 0}
         * @return this instance for chaining
         */
        public @NotNull Builder setWorkerTarget(int workerTarget) {
            this.workerTarget = workerTarget;

            return this;
        }

        /**
         * Sets the free capacity below which the computer player builds its capacity provider.
         *
         * @param capacityMargin the free capacity, at least {@code 0}
         * @return this instance for chaining
         */
        public @NotNull Builder setCapacityMargin(int capacityMargin) {
            this.capacityMargin = capacityMargin;

            return this;
        }

        /**
         * Sets the number of production buildings the computer player builds.
         *
         * @param productionBuildingTarget the number of buildings, at least {@code 0}
         * @return this instance for chaining
         */
        public @NotNull Builder setProductionBuildingTarget(int productionBuildingTarget) {
            this.productionBuildingTarget = productionBuildingTarget;

            return this;
        }

        /**
         * Sets the number of idle fighting units that start the first attack wave.
         *
         * @param firstWaveSize the number of units, at least {@code 1}
         * @return this instance for chaining
         */
        public @NotNull Builder setFirstWaveSize(int firstWaveSize) {
            this.firstWaveSize = firstWaveSize;

            return this;
        }

        /**
         * Sets how many units each attack wave adds to the size of the next.
         *
         * @param waveGrowth the growth, at least {@code 0}
         * @return this instance for chaining
         */
        public @NotNull Builder setWaveGrowth(int waveGrowth) {
            this.waveGrowth = waveGrowth;

            return this;
        }

        /**
         * Sets the largest size of an attack wave.
         *
         * @param maximumWaveSize the number of units, at least the first wave size
         * @return this instance for chaining
         */
        public @NotNull Builder setMaximumWaveSize(int maximumWaveSize) {
            this.maximumWaveSize = maximumWaveSize;

            return this;
        }

        /**
         * Sets the largest distance in tiles from the town hall at which buildings are placed.
         *
         * @param buildRadius the radius, at least {@code 1}
         * @return this instance for chaining
         */
        public @NotNull Builder setBuildRadius(int buildRadius) {
            this.buildRadius = buildRadius;

            return this;
        }

        /**
         * Sets the free space in world units the computer player leaves between the buildings it places.
         *
         * @param buildingSpacing the spacing, at least {@code 0}
         * @return this instance for chaining
         */
        public @NotNull Builder setBuildingSpacing(int buildingSpacing) {
            this.buildingSpacing = buildingSpacing;

            return this;
        }

        /**
         * Sets the distance in world units the computer player keeps buildings away from resource containers.
         *
         * @param resourceClearance the distance, at least {@code 0}
         * @return this instance for chaining
         */
        public @NotNull Builder setResourceClearance(int resourceClearance) {
            this.resourceClearance = resourceClearance;

            return this;
        }

        /**
         * Sets the distance in world units from its town hall within which a worker of the computer player looks for resources.
         *
         * @param resourceSearchRange the range, at least {@code 0}
         * @return this instance for chaining
         */
        public @NotNull Builder setResourceSearchRange(int resourceSearchRange) {
            this.resourceSearchRange = resourceSearchRange;

            return this;
        }

        /**
         * Sets whether the computer player knows every unit of the map, instead of the units its player sees ({@link ComputerContext#isKnown}).
         *
         * @param omniscient {@code true} to know every unit, {@code false} to know what the player sees
         * @return this instance for chaining
         */
        public @NotNull Builder setOmniscient(boolean omniscient) {
            this.omniscient = omniscient;

            return this;
        }

        /**
         * Builds a {@link ComputerSettings} instance with these settings.
         *
         * @return the built {@link ComputerSettings} instance
         * @throws IllegalArgumentException if a number is outside its range
         */
        public @NotNull ComputerSettings build() {
            if (this.firstWaveSize < 1 || this.maximumWaveSize < this.firstWaveSize || this.buildRadius < 1 ||
                this.workerTarget < 0 || this.capacityMargin < 0 || this.productionBuildingTarget < 0 || this.waveGrowth < 0 ||
                this.buildingSpacing < 0 || this.resourceClearance < 0 || this.resourceSearchRange < 0) {
                throw Exceptions.newIllegalArgumentException("A computer player setting is out of its range.");
            }

            return new ComputerSettings(this);
        }
    }

    private final @NotNull OrderType gatherOrder;
    private final @NotNull OrderType attackMoveOrder;

    private final int workerTarget;
    private final int capacityMargin;
    private final int productionBuildingTarget;

    private final int firstWaveSize;
    private final int waveGrowth;
    private final int maximumWaveSize;

    private final int buildRadius;
    private final int buildingSpacing;
    private final int resourceClearance;
    private final int resourceSearchRange;

    private final boolean omniscient;

    private ComputerSettings(@NotNull Builder builder) {
        this.gatherOrder     = builder.gatherOrder;
        this.attackMoveOrder = builder.attackMoveOrder;

        this.workerTarget             = builder.workerTarget;
        this.capacityMargin           = builder.capacityMargin;
        this.productionBuildingTarget = builder.productionBuildingTarget;

        this.firstWaveSize   = builder.firstWaveSize;
        this.waveGrowth      = builder.waveGrowth;
        this.maximumWaveSize = builder.maximumWaveSize;

        this.buildRadius         = builder.buildRadius;
        this.buildingSpacing     = builder.buildingSpacing;
        this.resourceClearance   = builder.resourceClearance;
        this.resourceSearchRange = builder.resourceSearchRange;

        this.omniscient = builder.omniscient;
    }

    /**
     * @return the order type a worker gets to gather from a resource container
     */
    public @NotNull OrderType getGatherOrder() {
        return this.gatherOrder;
    }

    /**
     * @return the order type an attack wave gets towards the enemy
     */
    public @NotNull OrderType getAttackMoveOrder() {
        return this.attackMoveOrder;
    }

    /**
     * @return the number of workers the computer player trains
     */
    public int getWorkerTarget() {
        return this.workerTarget;
    }

    /**
     * @return the free capacity below which the computer player builds its capacity provider
     */
    public int getCapacityMargin() {
        return this.capacityMargin;
    }

    /**
     * @return the number of production buildings the computer player builds
     */
    public int getProductionBuildingTarget() {
        return this.productionBuildingTarget;
    }

    /**
     * @return the number of idle fighting units that start the first attack wave
     */
    public int getFirstWaveSize() {
        return this.firstWaveSize;
    }

    /**
     * @return how many units each attack wave adds to the size of the next
     */
    public int getWaveGrowth() {
        return this.waveGrowth;
    }

    /**
     * @return the largest size of an attack wave
     */
    public int getMaximumWaveSize() {
        return this.maximumWaveSize;
    }

    /**
     * @return the largest distance in tiles from the town hall at which buildings are placed
     */
    public int getBuildRadius() {
        return this.buildRadius;
    }

    /**
     * @return the free space in world units left between placed buildings
     */
    public int getBuildingSpacing() {
        return this.buildingSpacing;
    }

    /**
     * @return the distance in world units buildings keep from resource containers
     */
    public int getResourceClearance() {
        return this.resourceClearance;
    }

    /**
     * @return the distance in world units from the town hall within which workers look for resources
     */
    public int getResourceSearchRange() {
        return this.resourceSearchRange;
    }

    /**
     * @return {@code true} if the computer player knows every unit of the map, {@code false} if it knows the units its player sees
     */
    public boolean isOmniscient() {
        return this.omniscient;
    }
}
