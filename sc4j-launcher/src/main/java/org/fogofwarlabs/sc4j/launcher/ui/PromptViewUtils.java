package org.fogofwarlabs.sc4j.launcher.ui;

import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.launcher.app.PromptRequester;
import org.fogofwarlabs.sc4j.launcher.i18n.LauncherTexts;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/**
 * Builds the parts that the windows for questions of a mod share.
 */
public final class PromptViewUtils {
    private static final @NotNull String ADDRESS_STYLE_CLASS = "link-address";
    private static final @NotNull String PERMISSION_KEY_PREFIX = "permission.";
    private static final @NotNull String NETWORK_DETAIL_KEY = "permission.network.detail";
    private static final @NotNull String ORIGIN_SEPARATOR = " | ";
    private static final @NotNull String ESCAPE_FORMAT = "\\u%04X";
    private static final @NotNull String LONG_ESCAPE_FORMAT = "\\u{%X}";
    // Unicode does not call these spaces, though they are drawn empty: the grapheme joiner, the Khmer inherent vowels, the Hangul fillers and
    // the Braille blank.
    private static final @NotNull String BLANK_LETTERS = "\u034F\u17B4\u17B5\u115F\u1160\u3164\uFFA0\u2800";

    /**
     * Creates the lines that name the mod: the name of its manifest, then its id and the repository or jar it comes from.
     *
     * @param requester the mod that asks
     * @return the created lines
     */
    public static @NotNull VBox createRequester(@NotNull PromptRequester requester) {
        String source = requester.getModId() + ORIGIN_SEPARATOR + escape(requester.getOrigin());

        return LayoutUtils.createColumn(Spacing.XS, LabelUtils.createLabel(escape(requester.getModName()), "text-title"),
                                        LabelUtils.createLabel(source, "text-caption"));
    }

    /**
     * Returns the text that names what a permission allows, such as {@code Read folder}.
     *
     * @param texts      the launcher texts
     * @param permission the permission
     * @return the text
     */
    public static @NotNull String describe(@NotNull LauncherTexts texts, @NotNull Permission permission) {
        return texts.get(PERMISSION_KEY_PREFIX + permission.getKind().name().toLowerCase(Locale.ROOT));
    }

    /**
     * Creates the text under the name of a permission: the whole path, wrapped at any character, or what the network reaches.
     *
     * @param texts      the launcher texts
     * @param permission the permission
     * @return the created text
     */
    public static @NotNull Region createDetail(@NotNull LauncherTexts texts, @NotNull Permission permission) {
        String location = permission.findLocation();

        return location == null ? LabelUtils.createParagraph(texts.get(NETWORK_DETAIL_KEY), "text-caption") : createAddress(location);
    }

    /**
     * Creates a path or web address in full, wrapped at any character.
     *
     * @param address the path or web address
     * @return the created text
     */
    public static @NotNull TextFlow createAddress(@NotNull String address) {
        Text text = new Text(escape(address));
        TextFlow flow = new TextFlow(text);

        text.getStyleClass().add("text-mono");
        flow.getStyleClass().add(ADDRESS_STYLE_CLASS);

        return flow;
    }

    /**
     * Writes every character that shows nothing or that turns the direction of the text as {@code \}{@code uXXXX}, so that a name or path
     * reads as what it is. The plain space stays.
     *
     * @param text the text
     * @return the text to show
     */
    public static @NotNull String escape(@NotNull String text) {
        StringBuilder shown = new StringBuilder(text.length());

        text.codePoints().forEach(codePoint -> {
            if (isHidden(codePoint)) {
                shown.append(String.format(codePoint > Character.MAX_VALUE ? LONG_ESCAPE_FORMAT : ESCAPE_FORMAT, codePoint));
            } else {
                shown.appendCodePoint(codePoint);
            }
        });

        return shown.toString();
    }

    private static boolean isHidden(int codePoint) {
        if (codePoint == ' ') {
            return false;
        }

        return BLANK_LETTERS.indexOf(codePoint) >= 0 || isVariationSelector(codePoint) || switch (Character.getType(codePoint)) {
            case Character.CONTROL, Character.FORMAT, Character.SPACE_SEPARATOR, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR,
                 Character.SURROGATE, Character.PRIVATE_USE, Character.UNASSIGNED -> true;
            default -> false;
        };
    }

    private static boolean isVariationSelector(int codePoint) {
        return codePoint >= 0x180B && codePoint <= 0x180F || codePoint >= 0xFE00 && codePoint <= 0xFE0F ||
               codePoint >= 0xE0100 && codePoint <= 0xE01EF;
    }


    private PromptViewUtils() {
    }
}
