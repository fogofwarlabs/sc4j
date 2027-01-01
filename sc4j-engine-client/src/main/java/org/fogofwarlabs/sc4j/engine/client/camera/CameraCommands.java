package org.fogofwarlabs.sc4j.engine.client.camera;

import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommand;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Holds the slash commands of a {@link Camera} and its {@link CameraScroll}: {@code /camera}, {@code /zoom}, {@code /edgescroll} and
 * {@code /keyscroll}. {@code /camera} moves the view through a {@link CameraControl}, which may refuse or limit the move. The speed commands
 * apply to a {@link ContinuousScrollRate}; a scroll at another rate only turns on and off.
 */
public final class CameraCommands {
    private static final float PERCENT = 100;
    private static final float HALF = 2;

    private static final @NotNull String RESET = "reset";
    private static final @NotNull String LIMITS = "limits";

    private static final int POSITION_ARGUMENT_COUNT = 2;
    private static final int LIMITS_ARGUMENT_COUNT = 2;

    private static final @NotNull String FIXED_SPEED = "The game sets the scroll speed.";

    private static @NotNull String describeCamera(@NotNull Camera camera) {
        return String.format(Locale.ROOT, "Camera at %.0f,%.0f, showing %.0fx%.0f of %dx%d at %.0f%%.", camera.getX(), camera.getY(),
                             camera.getViewWidth(), camera.getViewHeight(), camera.getMapWidth(), camera.getMapHeight(), camera.getZoom() * PERCENT);
    }

    private static @NotNull String centerCamera(@NotNull Camera camera, @NotNull CameraControl jumpCamera, @NotNull String @NotNull [] arguments) {
        if (arguments.length != POSITION_ARGUMENT_COUNT) {
            return "Use /camera <x> <y> (/help camera).";
        }

        Float x = parse(arguments[0]);
        Float y = parse(arguments[1]);

        if (x == null || y == null) {
            return "Not a number: " + (x == null ? arguments[0] : arguments[1]) + ".";
        }

        float centerX = camera.getShownX() + camera.getShownWidth() / HALF;
        float centerY = camera.getShownY() + camera.getShownHeight() / HALF;
        float moveX = camera.getProjection().toProjectedX(x, y) - centerX;
        float moveY = camera.getProjection().toProjectedY(x, y) - centerY;

        jumpCamera.moveTo(jumpCamera.getX() + moveX, jumpCamera.getY() + moveY);

        return describeCamera(camera);
    }

    private static @NotNull String describeZoom(@NotNull Camera camera) {
        return String.format(Locale.ROOT, "Zoom %.0f%%, limits %.0f%% to %.0f%%.", camera.getZoom() * PERCENT, camera.getMinimumZoom() * PERCENT,
                             camera.getMaximumZoom() * PERCENT);
    }

    private static @NotNull String zoom(@NotNull Camera camera, @NotNull String @NotNull [] arguments) {
        Float percent = arguments.length == 1 ? parse(arguments[0]) : null;

        if (percent == null || !(percent > 0)) {
            return "Not a zoom percent: " + String.join(" ", arguments) + ".";
        }

        return zoom(camera, percent);
    }

    private static @NotNull String zoom(@NotNull Camera camera, float percent) {
        camera.setZoom(percent / PERCENT);

        return describeZoom(camera);
    }

    private static @NotNull String setZoomLimits(@NotNull Camera camera, @NotNull String @NotNull [] arguments) {
        Float minimum = arguments.length == LIMITS_ARGUMENT_COUNT ? parse(arguments[0]) : null;
        Float maximum = arguments.length == LIMITS_ARGUMENT_COUNT ? parse(arguments[1]) : null;

        if (minimum == null || maximum == null || !(minimum > 0) || maximum < minimum) {
            return "Use /zoom limits <minimum> <maximum> with 0 < minimum <= maximum (/help zoom).";
        }

        camera.setZoomLimits(minimum / PERCENT, maximum / PERCENT);

        return describeZoom(camera);
    }

    private static @NotNull String describeEdgeScroll(@NotNull CameraScroll scroll) {
        String state = scroll.isEdgeScrolling() ? ConsoleCommand.ON : ConsoleCommand.OFF;

        if (!(scroll.getRate() instanceof ContinuousScrollRate rate)) {
            return String.format(Locale.ROOT, "Edge scrolling %s within %d px of an edge.", state, scroll.getEdgeWidth());
        }

        return String.format(Locale.ROOT, "Edge scrolling %s, %.0f px/s within %d px of an edge.", state, rate.getEdgeSpeed(), scroll.getEdgeWidth());
    }

    private static @NotNull String setEdgeScrolling(@NotNull CameraScroll scroll, boolean edgeScrolling) {
        scroll.setEdgeScrolling(edgeScrolling);

        return describeEdgeScroll(scroll);
    }

    private static @NotNull String setEdgeSpeed(@NotNull CameraScroll scroll, @NotNull String @NotNull [] arguments) {
        Float speed = arguments.length == 1 ? parse(arguments[0]) : null;

        if (!(scroll.getRate() instanceof ContinuousScrollRate rate)) {
            return FIXED_SPEED;
        }

        if (speed == null || !(speed > 0)) {
            return "Not an edge scroll speed: " + String.join(" ", arguments) + ".";
        }

        rate.setEdgeSpeed(speed);

        return describeEdgeScroll(scroll);
    }

    private static @NotNull String describeKeyScroll(@NotNull CameraScroll scroll) {
        String state = scroll.isKeyScrolling() ? ConsoleCommand.ON : ConsoleCommand.OFF;

        if (!(scroll.getRate() instanceof ContinuousScrollRate rate)) {
            return String.format(Locale.ROOT, "Key scrolling %s.", state);
        }

        return String.format(Locale.ROOT, "Key scrolling %s, %.0f px/s.", state, rate.getKeySpeed());
    }

    private static @NotNull String setKeyScrolling(@NotNull CameraScroll scroll, boolean keyScrolling) {
        scroll.setKeyScrolling(keyScrolling);

        return describeKeyScroll(scroll);
    }

    private static @NotNull String setKeySpeed(@NotNull CameraScroll scroll, @NotNull String @NotNull [] arguments) {
        Float speed = arguments.length == 1 ? parse(arguments[0]) : null;

        if (!(scroll.getRate() instanceof ContinuousScrollRate rate)) {
            return FIXED_SPEED;
        }

        if (speed == null || !(speed > 0)) {
            return "Not a key scroll speed: " + String.join(" ", arguments) + ".";
        }

        rate.setKeySpeed(speed);

        return describeKeyScroll(scroll);
    }

    private static @Nullable Float parse(@NotNull String text) {
        try {
            float value = Float.parseFloat(text);

            return Float.isFinite(value) ? value : null;
        } catch (NumberFormatException exception) {
            return null;
        }
    }


    private final @NotNull Camera camera;
    private final @NotNull CameraControl jumpCamera;
    private final @NotNull CameraScroll scroll;

    /**
     * Creates a {@link CameraCommands} instance.
     *
     * @param camera     the camera the commands show and zoom
     * @param jumpCamera the control that moves the camera to a position, or the camera itself
     * @param scroll     the camera scroll the commands change
     */
    public CameraCommands(@NotNull Camera camera, @NotNull CameraControl jumpCamera, @NotNull CameraScroll scroll) {
        this.camera     = camera;
        this.jumpCamera = jumpCamera;
        this.scroll     = scroll;
    }


    /**
     * Registers the camera commands.
     *
     * @param registry the registry of the client's commands
     */
    public void register(@NotNull ConsoleCommandRegistry registry) {
        Camera camera = this.camera;
        CameraControl jumpCamera = this.jumpCamera;
        CameraScroll scroll = this.scroll;

        registry.register(ConsoleCommand.of("/camera", "[<x> <y>]", "show the camera, or center it on a world position")
                                        .describe("Shows the world position of the camera's top-left corner and the shown area, or centers the " +
                                                  "camera on a world position in pixels as far as the map allows.")
                                        .whenEmpty("show the camera position, the shown area and the zoom", arguments -> describeCamera(camera))
                                        .otherwise("<x> <y>", "center the camera on the world position",
                                                   arguments -> centerCamera(camera, jumpCamera, arguments))
                                        .availability("in a game.")
                                        .example("/camera 1024 768"));
        registry.register(ConsoleCommand.of("/zoom", "[reset|<percent>|limits <minimum> <maximum>]", "zoom the world view")
                                        .describe("Sets the zoom of the world view in percent of the world's own size, limited to the zoom " +
                                                  "limits; the center of the shown area stays.")
                                        .whenEmpty("show the zoom and its limits", arguments -> describeZoom(camera))
                                        .subcommand(RESET, "", "zoom to 100 percent", arguments -> zoom(camera, PERCENT))
                                        .subcommand(LIMITS, "<minimum> <maximum>", "set the zoom limits in percent",
                                                    arguments -> setZoomLimits(camera, arguments))
                                        .otherwise("<percent>", "zoom to the percent", arguments -> zoom(camera, arguments))
                                        .availability("in a game.")
                                        .example("/zoom 150")
                                        .example("/zoom limits 50 300"));
        registry.register(ConsoleCommand.of("/edgescroll", "[on|off|<speed>]", "scroll the camera with the pointer at a screen edge")
                                        .describe("Turns edge scrolling on or off, or sets its speed in screen pixels per second.")
                                        .whenEmpty("show whether edge scrolling is on and its speed", arguments -> describeEdgeScroll(scroll))
                                        .subcommand(ConsoleCommand.ON, "", "turn edge scrolling on", arguments -> setEdgeScrolling(scroll, true))
                                        .subcommand(ConsoleCommand.OFF, "", "turn edge scrolling off", arguments -> setEdgeScrolling(scroll, false))
                                        .otherwise("<speed>", "set the speed in screen pixels per second",
                                                   arguments -> setEdgeSpeed(scroll, arguments))
                                        .availability("in a game.")
                                        .example("/edgescroll 600"));
        registry.register(ConsoleCommand.of("/keyscroll", "[on|off|<speed>]", "scroll the camera with the scroll keys")
                                        .describe("Turns scrolling with the scroll keys on or off, or sets its speed in screen pixels per second.")
                                        .whenEmpty("show whether key scrolling is on and its speed", arguments -> describeKeyScroll(scroll))
                                        .subcommand(ConsoleCommand.ON, "", "turn key scrolling on", arguments -> setKeyScrolling(scroll, true))
                                        .subcommand(ConsoleCommand.OFF, "", "turn key scrolling off", arguments -> setKeyScrolling(scroll, false))
                                        .otherwise("<speed>", "set the speed in screen pixels per second",
                                                   arguments -> setKeySpeed(scroll, arguments))
                                        .availability("in a game.")
                                        .example("/keyscroll 1500"));
    }
}
