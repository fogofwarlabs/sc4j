package org.fogofwarlabs.sc4j.engine.app.scene;

import org.jetbrains.annotations.NotNull;

/**
 * Names a sound the engine's scenes ask the look to play ({@link ClientLook#play}): an open key, compared by identity. The engine sounds are
 * the constants of this class; a game adds its own ({@link #of}). A look that has no sound of a key plays nothing.
 */
public final class ClientSound {
    /**
     * A button of a menu, a popup or the HUD runs.
     */
    public static final @NotNull ClientSound CLICK = new ClientSound("click");
    /**
     * The pointer moves onto an enabled button of a menu or a popup.
     */
    public static final @NotNull ClientSound HOVER = new ClientSound("hover");
    /**
     * A popup opens.
     */
    public static final @NotNull ClientSound OPEN = new ClientSound("open");
    /**
     * The game's rules refuse what the player tried, or a producer of the player starts waiting.
     */
    public static final @NotNull ClientSound REFUSAL = new ClientSound("refusal");
    /**
     * The player selects units whose first is not a building.
     */
    public static final @NotNull ClientSound SELECT = new ClientSound("select");
    /**
     * The player selects units whose first is a building that holds no resources.
     */
    public static final @NotNull ClientSound SELECT_STRUCTURE = new ClientSound("select-structure");
    /**
     * A unit of the player is ready.
     */
    public static final @NotNull ClientSound UNIT_READY = new ClientSound("unit-ready");
    /**
     * A building of the player is built.
     */
    public static final @NotNull ClientSound CONSTRUCTION_DONE = new ClientSound("construction-done");
    /**
     * A unit of the player is under attack.
     */
    public static final @NotNull ClientSound UNDER_ATTACK = new ClientSound("under-attack");

    /**
     * Creates a {@link ClientSound} instance of a game: a new key, distinct from every other sound, even one of the same name.
     *
     * @param name the name, for diagnostics
     * @return the created {@link ClientSound} instance
     */
    public static @NotNull ClientSound of(@NotNull String name) {
        return new ClientSound(name);
    }


    private final @NotNull String name;

    private ClientSound(@NotNull String name) {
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
