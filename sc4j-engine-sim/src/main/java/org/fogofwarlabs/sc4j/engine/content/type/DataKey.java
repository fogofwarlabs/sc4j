package org.fogofwarlabs.sc4j.engine.content.type;

import org.jetbrains.annotations.NotNull;

/**
 * Identifies one typed value a mod keeps beside an engine model, such as a part of a map
 * ({@link org.fogofwarlabs.sc4j.engine.map.MapModel#find}) or a value of the start of a game file
 * ({@link org.fogofwarlabs.sc4j.engine.file.GameFileStart#find}). Keys are compared by identity and kept as constants; the name is part of no
 * file.
 * {@snippet :
 * public static final DataKey<StandardMapData> KEY = DataKey.of("sc4j:map-data", StandardMapData.class);
 *}
 *
 * @param <T> the type of the data
 */
public final class DataKey<T> {
    /**
     * Creates a {@link DataKey} instance.
     *
     * @param <T>  the type of the data
     * @param name the name of the data, for diagnostics
     * @param type the type of the data
     * @return the created {@link DataKey} instance
     */
    public static <T> @NotNull DataKey<T> of(@NotNull String name, @NotNull Class<T> type) {
        return new DataKey<>(name, type);
    }


    private final @NotNull String name;
    private final @NotNull Class<T> type;

    private DataKey(@NotNull String name, @NotNull Class<T> type) {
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
