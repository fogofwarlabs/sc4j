package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.projection.SquareProjection;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the layer order of {@link WorldView}, its themes and its place as a layer of another view, and the world to screen mapping of the viewport.
 */
final class WorldViewTest {
    private static final int WIDTH = 640;
    private static final int HEIGHT = 480;
    private static final float CAMERA_X = 96;
    private static final float CAMERA_Y = 64;
    private static final float ZOOM = 2;

    private static final long FRAME_MILLISECONDS = 16;
    private static final int INTERFACE_TICKS = 2;

    /**
     * Keeps a layer's updates as its name with the time and the interface ticks; draws nothing.
     */
    private static final class TimedLayer implements WorldLayer {
        private final @NotNull String name;
        private final @NotNull List<@NotNull String> updates;

        private TimedLayer(@NotNull String name, @NotNull List<@NotNull String> updates) {
            this.name    = name;
            this.updates = updates;
        }

        @Override
        public void update(@NotNull FrameTime time) {
            this.updates.add(this.name + " " + time.getMilliseconds() + " " + time.getInterfaceTicks());
        }

        @Override
        public void draw(@NotNull ViewTransform viewport) {
            // The test draws nothing.
        }
    }

    /**
     * Keeps the themes a layer is given; draws nothing.
     */
    private static final class ThemedLayer implements WorldLayer {
        private final @NotNull List<@NotNull Theme> themes;

        private ThemedLayer(@NotNull List<@NotNull Theme> themes) {
            this.themes = themes;
        }

        @Override
        public void setTheme(@NotNull Theme theme) {
            this.themes.add(theme);
        }

        @Override
        public void draw(@NotNull ViewTransform viewport) {
            // The test draws nothing.
        }
    }

    @Test
    void draw_should_run_the_layers_bottom_first_with_the_frame_viewport() throws IOException {
        List<String> drawn = new ArrayList<>();
        ViewTransform viewport = new ViewTransform(new SquareProjection());
        WorldView view = new WorldView(List.of(frame -> drawn.add("terrain " + frame.getWidth()),
                                               frame -> drawn.add("sprites " + frame.getZoom()),
                                               frame -> drawn.add("fog")));

        viewport.set(WIDTH, HEIGHT, CAMERA_X, CAMERA_Y, ZOOM);

        view.draw(viewport);

        Assertions.assertEquals(List.of("terrain 640", "sprites 2.0", "fog"), drawn);
        Assertions.assertEquals(3, view.getLayers().size());
    }

    @Test
    void update_should_update_the_layers_bottom_first_and_a_layer_without_timed_visuals_not_at_all() {
        List<String> updates = new ArrayList<>();
        List<String> drawn = new ArrayList<>();
        WorldView view = new WorldView(List.of(new TimedLayer("terrain", updates), frame -> drawn.add("sprites"), new TimedLayer("fog", updates)));

        FrameTime time = new FrameTime();

        time.setMilliseconds(FRAME_MILLISECONDS);
        time.setInterfaceTicks(INTERFACE_TICKS);
        view.update(time);

        Assertions.assertEquals(List.of("terrain 16 2", "fog 16 2"), updates);
        Assertions.assertTrue(drawn.isEmpty(), "the update draws nothing");
    }

    @Test
    void a_nested_view_draws_and_takes_the_theme_in_the_place_of_one_layer() throws IOException {
        List<Theme> themes = new ArrayList<>();
        List<String> drawn = new ArrayList<>();
        ViewTransform viewport = new ViewTransform(new SquareProjection());
        WorldView units = new WorldView(List.of(frame -> drawn.add("units"), new ThemedLayer(themes)));
        WorldView view = new WorldView(List.of(frame -> drawn.add("terrain"), units, frame -> drawn.add("fog")));

        viewport.set(WIDTH, HEIGHT, CAMERA_X, CAMERA_Y, ZOOM);

        view.setTheme(Theme.EMPTY);
        view.draw(viewport);

        Assertions.assertEquals(List.of(Theme.EMPTY), themes);
        Assertions.assertEquals(List.of("terrain", "units", "fog"), drawn);
    }

    @Test
    void viewport_maps_world_positions_through_the_camera_and_zoom() {
        ViewTransform viewport = new ViewTransform(new SquareProjection());

        viewport.set(WIDTH, HEIGHT, CAMERA_X, CAMERA_Y, ZOOM);

        Assertions.assertEquals(8, viewport.toScreenX(100));
        Assertions.assertEquals(-16, viewport.toScreenY(56));
        Assertions.assertThrows(IllegalArgumentException.class, () -> viewport.set(0, HEIGHT, 0, 0, 1));
    }
}
