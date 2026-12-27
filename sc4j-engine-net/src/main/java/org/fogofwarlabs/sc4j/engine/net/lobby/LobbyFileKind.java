package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.jetbrains.annotations.NotNull;

/**
 * Names a kind of file that a lobby's members exchange ({@link MapExchange}): the room's map ({@link #MAP}) or another kind a game adds, such as
 * saved games. Each kind has its own store on each machine ({@link MapExchange#setStore}). The name is part of the transfer key
 * ({@link MapExchange#createKey}), so every machine gives a kind the same name, and two kinds of one exchange have different names. Kinds are
 * compared by identity and kept as constants.
 * {@snippet :
 * public static final LobbyFileKind SAVED_GAME = LobbyFileKind.of("my-mod:saved-game");
 *}
 */
public final class LobbyFileKind {
    /**
     * The kind of the room's map, whose store is the lobby's {@link LobbyMaps}.
     */
    public static final @NotNull LobbyFileKind MAP = of("map");

    /**
     * Creates a {@link LobbyFileKind} instance.
     *
     * @param name the name of the kind, the same on every machine
     * @return the created {@link LobbyFileKind} instance
     */
    public static @NotNull LobbyFileKind of(@NotNull String name) {
        return new LobbyFileKind(name);
    }


    private final @NotNull String name;

    private LobbyFileKind(@NotNull String name) {
        this.name = name;
    }

    /**
     * @return the name of the kind, the same on every machine
     */
    public @NotNull String getName() {
        return this.name;
    }


    /**
     * @return the name of the kind
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
