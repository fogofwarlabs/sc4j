package org.fogofwarlabs.sc4j.engine.map;

import org.jetbrains.annotations.NotNull;

/**
 * Identifies one typed extension of a map ({@link MapModel#find}): data of the map's format or of a mod beyond the engine map model, such as
 * the triggers and locations of the engine map format or a mod's own map settings. A key is compared by identity; the format or mod that
 * defines the data keeps it as a constant.
 * {@snippet :
 * public static final MapDataKey<StandardMapData> KEY = MapDataKey.of("sc4j:map-data", StandardMapData.class);
 *}
 *
 * @param <T> the type of the data
 */
public final class MapDataKey<T> {
    /**
     * Creates a {@link MapDataKey} instance.
     *
     * @param <T>  the type of the data
     * @param name the name of the data, for diagnostics
     * @param type the type of the data
     * @return the created {@link MapDataKey} instance
     */
    public static <T> @NotNull MapDataKey<T> of(@NotNull String name, @NotNull Class<T> type) {
        return new MapDataKey<>(name, type);
    }

    private final @NotNull String name;
    private final @NotNull Class<T> type;

    private MapDataKey(@NotNull String name, @NotNull Class<T> type) {
        this.name = name;
        this.type = type;
    }

    /**
     * @return the name of the data, for diagnostics
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the type of the data
     */
    public @NotNull Class<T> getType() {
        return this.type;
    }


    /**
     * @return the name of the data
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
