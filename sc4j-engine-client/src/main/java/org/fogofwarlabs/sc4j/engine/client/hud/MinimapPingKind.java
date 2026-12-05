package org.fogofwarlabs.sc4j.engine.client.hud;

import org.jetbrains.annotations.NotNull;

/**
 * Names what a minimap ping marks, which chooses how the ping shows: an open key, compared by identity. The engine's own kind is {@link #ALERT};
 * a game adds its own ({@link #of}), for example an ally's signal or a finished building, each with the colour the engine {@link Minimap} draws
 * it in. A minimap display of the game's own ({@link MinimapDisplay}) shows each kind its own way, for example in a picture it keeps for the kind.
 */
public final class MinimapPingKind {
    /**
     * The colour of {@link #ALERT} pings, packed {@code 0xRRGGBBAA}.
     */
    public static final int ALERT_COLOR = 0xFFD040FF;
    /**
     * A place that asks for the player's attention, for example where a unit of the local player is attacked: the engine's own kind.
     */
    public static final @NotNull MinimapPingKind ALERT = new MinimapPingKind("alert", ALERT_COLOR);

    /**
     * Creates a {@link MinimapPingKind} instance of a game: a new key, distinct from every other kind, even one of the same name.
     *
     * @param name  the name, for diagnostics
     * @param color the packed colour {@code 0xRRGGBBAA} the engine minimap draws pings of the kind in
     * @return the created {@link MinimapPingKind} instance
     */
    public static @NotNull MinimapPingKind of(@NotNull String name, int color) {
        return new MinimapPingKind(name, color);
    }


    private final @NotNull String name;
    private final int color;

    private MinimapPingKind(@NotNull String name, int color) {
        this.name  = name;
        this.color = color;
    }

    /**
     * @return the name, for diagnostics
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the packed colour {@code 0xRRGGBBAA} the engine minimap draws pings of the kind in
     */
    public int getColor() {
        return this.color;
    }

    /**
     * @return the name, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
