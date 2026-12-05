package org.fogofwarlabs.sc4j.engine.file;

import org.jetbrains.annotations.NotNull;

/**
 * Identifies one typed value of a game's start beyond the engine's ({@link RecordingStart#find}): data the game or its session holds when the
 * game starts and a replay format writes, such as the records of a lobby that the header of a replay file holds. A key is compared by identity;
 * the game that defines the value keeps it as a constant.
 * {@snippet :
 * public static final StartDataKey<LobbyRecords> LOBBY_RECORDS = StartDataKey.of("my-mod:lobby-records", LobbyRecords.class);
 *}
 *
 * @param <T> the type of the value
 */
public final class StartDataKey<T> {
    /**
     * Creates a {@link StartDataKey} instance.
     *
     * @param <T>  the type of the value
     * @param name the name of the value, for diagnostics
     * @param type the type of the value
     * @return the created {@link StartDataKey} instance
     */
    public static <T> @NotNull StartDataKey<T> of(@NotNull String name, @NotNull Class<T> type) {
        return new StartDataKey<>(name, type);
    }


    private final @NotNull String name;
    private final @NotNull Class<T> type;

    private StartDataKey(@NotNull String name, @NotNull Class<T> type) {
        this.name = name;
        this.type = type;
    }

    /**
     * @return the name of the value, for diagnostics
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the type of the value
     */
    public @NotNull Class<T> getType() {
        return this.type;
    }


    /**
     * @return the name of the value
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
