package org.fogofwarlabs.sc4j.engine.app.scene;

import org.jetbrains.annotations.NotNull;

/**
 * Names the music the engine's scenes ask the look to play ({@link ClientLook#playMusic}): an open key, compared by identity. The engine music
 * is the constants of this class; a mod adds its own ({@link #of}). A look that has no music of a key plays nothing.
 */
public final class ClientMusic {
    /**
     * The main menu shows.
     */
    public static final @NotNull ClientMusic MENU = new ClientMusic("menu");
    /**
     * A game or a replay shows.
     */
    public static final @NotNull ClientMusic GAME = new ClientMusic("game");

    /**
     * Creates a {@link ClientMusic} instance of a mod: a key distinct from every other music, even one of the same name.
     *
     * @param name the name, for diagnostics
     * @return the created {@link ClientMusic} instance
     */
    public static @NotNull ClientMusic of(@NotNull String name) {
        return new ClientMusic(name);
    }


    private final @NotNull String name;

    private ClientMusic(@NotNull String name) {
        this.name = name;
    }

    /**
     * @return the name, for diagnostics
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the name, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
