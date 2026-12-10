package org.fogofwarlabs.sc4j.engine.client.hud;

import org.jetbrains.annotations.NotNull;

/**
 * Names what a minimap ping marks: an open key, compared by identity. The engine's own kind is {@link #ALERT}; a game adds its own with
 * {@link #of}, each with the colour the engine {@link Minimap} draws it in.
 */
public final class MinimapPingKind {
    /**
     * The colour of {@link #ALERT} pings, packed {@code 0xRRGGBBAA}.
     */
    public static final int ALERT_COLOR = 0xFFD040FF;
    /**
     * A place that asks for the player's attention, such as an attacked unit of the local player.
     */
    public static final @NotNull MinimapPingKind ALERT = new MinimapPingKind("alert", ALERT_COLOR);

    /**
     * Creates a {@link MinimapPingKind} instance distinct from every other kind, even one of the same name.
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
