package org.fogofwarlabs.sc4j.launcher.ui;

import javafx.css.PseudoClass;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.stage.Screen;
import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.system.PlatformFonts;
import org.fogofwarlabs.sc4j.launcher.i18n.UiLanguage;
import org.jetbrains.annotations.NotNull;

import java.io.ByteArrayInputStream;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/**
 * Loads the launcher theme: the stylesheet {@code theme/sc4j-launcher.css} next to this class, the font fallback, Korean
 * and Chinese font stylesheets, and the branding images. The theme uses no game assets. Whether a font is installed is whether the
 * operating system's font folders hold its file ({@link PlatformFonts}).
 * <p>
 * Sizes are JavaFX logical units; on a scaled display one unit covers several screen pixels. Raster images are decoded at their logical size
 * times an image scale ({@link #getImageScale}) and shown at their logical size.
 */
public final class ThemeUtils {
    /**
     * The SC4J logo.
     */
    public static final @NotNull String SC4J_LOGO = "theme/images/sc4j-logo-512.png";
    /**
     * The Fog of War Labs logo, the publisher mark.
     */
    public static final @NotNull String FOG_OF_WAR_LABS_LOGO = "theme/images/fogofwarlabs-logo-512.png";

    /**
     * The validation failure state of a form control, styled as {@code :invalid}.
     */
    public static final @NotNull PseudoClass INVALID = PseudoClass.getPseudoClass("invalid");

    private static final @NotNull String STYLESHEET = "theme/sc4j-launcher.css";
    private static final @NotNull String PORTABLE_STYLESHEET = "theme/sc4j-launcher-portable.css";
    private static final @NotNull String KOREAN_STYLESHEET = "theme/sc4j-launcher-ko.css";
    private static final @NotNull String CHINESE_STYLESHEET = "theme/sc4j-launcher-zh.css";

    /**
     * The font files of the families the stylesheet names (Segoe UI, Segoe UI Semibold, Cascadia Mono); when one is missing the portable
     * stylesheet replaces all of them.
     */
    private static final @NotNull List<@NotNull String> THEME_FONT_FILES = List.of("segoeui.ttf", "seguisb.ttf", "CascadiaMono.ttf");
    /**
     * The font files of the families of the Korean and Chinese stylesheets (Malgun Gothic, Microsoft YaHei).
     */
    private static final @NotNull String KOREAN_FONT_FILE = "malgun.ttf";
    private static final @NotNull String CHINESE_FONT_FILE = "msyh.ttc";
    private static final @NotNull PlatformFonts SYSTEM_FONTS = PlatformFonts.ofSystem();

    /**
     * Returns the image scale for the current screens: the largest output scale of any screen.
     *
     * @return the screen pixels per logical unit, at least {@code 1}
     */
    public static double getImageScale() {
        double scale = 1;

        for (Screen screen : Screen.getScreens()) {
            scale = Math.max(scale, Math.max(screen.getOutputScaleX(), screen.getOutputScaleY()));
        }

        return scale;
    }

    /**
     * Applies the theme to a scene: the stylesheet, the portable font stylesheet when a theme font is missing, and the
     * Korean or Chinese font stylesheet for a Korean or Chinese UI when its font is installed.
     *
     * @param scene    the scene
     * @param language the UI language
     */
    public static void apply(@NotNull Scene scene, @NotNull UiLanguage language) {
        scene.getStylesheets().setAll(getStylesheets(language));
        ChamferUtils.install(scene);
    }

    private static @NotNull List<@NotNull String> getStylesheets(@NotNull UiLanguage language) {
        List<String> stylesheets = new ArrayList<>();

        stylesheets.add(getResource(STYLESHEET).toExternalForm());

        if (!THEME_FONT_FILES.stream().allMatch(file -> SYSTEM_FONTS.findFont(List.of(file)) != null)) {
            stylesheets.add(getResource(PORTABLE_STYLESHEET).toExternalForm());
        }

        if (language == UiLanguage.KOREAN && SYSTEM_FONTS.findFont(List.of(KOREAN_FONT_FILE)) != null) {
            stylesheets.add(getResource(KOREAN_STYLESHEET).toExternalForm());
        }

        if (language == UiLanguage.CHINESE && SYSTEM_FONTS.findFont(List.of(CHINESE_FONT_FILE)) != null) {
            stylesheets.add(getResource(CHINESE_STYLESHEET).toExternalForm());
        }

        return stylesheets;
    }

    /**
     * Loads a square theme image, resampled once to the target size times the image scale; an image view shows it at the target size.
     *
     * @param path       the image path relative to this class, such as {@link #SC4J_LOGO}
     * @param size       the target width and height in logical units
     * @param imageScale the screen pixels per logical unit ({@link #getImageScale})
     * @return the loaded image
     * @throws IllegalStateException if the image resource is missing
     */
    public static @NotNull Image loadImage(@NotNull String path, double size, double imageScale) {
        return new Image(getResource(path).toExternalForm(), size * imageScale, size * imageScale, true, true);
    }

    /**
     * Decodes a mod image (a PNG file of the mod jar), resampled once to fit a box times the image scale; an image view shows it fitted to
     * the box.
     *
     * @param contents   the PNG contents
     * @param width      the box width in logical units, or {@code 0} for the width of the image file
     * @param height     the box height in logical units, or {@code 0} for the height of the image file
     * @param imageScale the screen pixels per logical unit ({@link #getImageScale})
     * @return the decoded image; an image that cannot be decoded reports {@link Image#isError()}
     */
    public static @NotNull Image decodeImage(byte @NotNull [] contents, double width, double height, double imageScale) {
        return new Image(new ByteArrayInputStream(contents), width * imageScale, height * imageScale, true, true);
    }

    private static @NotNull URL getResource(@NotNull String path) {
        URL url = ThemeUtils.class.getResource(path);

        if (url == null) {
            throw Exceptions.newIllegalStateException("Missing theme resource: {0}", path);
        }

        return url;
    }


    private ThemeUtils() {
    }
}
