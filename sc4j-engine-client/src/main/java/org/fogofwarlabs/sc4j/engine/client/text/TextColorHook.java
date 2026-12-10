package org.fogofwarlabs.sc4j.engine.client.text;

import org.jetbrains.annotations.NotNull;

/**
 * Turns the colour codes of a text into pen colours. A colour code is a character that is not drawn and changes the colour of the following
 * characters.
 * <p>
 * While a font draws a line it keeps the current colour and the previous colour. After each code the current colour becomes the previous one.
 */
public interface TextColorHook {
    /**
     * The hook of text without colour codes.
     */
    @NotNull TextColorHook NONE = new TextColorHook() {
        /**
         * @param codePoint the character
         * @return {@code false} always
         */
        @Override
        public boolean isColorCode(int codePoint) {
            return false;
        }

        /**
         * Finds the pen colour after a colour code.
         *
         * @param codePoint     the colour code, one {@link #isColorCode} accepts
         * @param lineColor     the packed {@code 0xRRGGBBAA} colour the line started in
         * @param currentColor  the packed colour of the pen before the code
         * @param previousColor the packed colour of the pen before the last code, the line's colour before the first code
         * @return the current colour, unchanged
         */
        @Override
        public int getColor(int codePoint, int lineColor, int currentColor, int previousColor) {
            return currentColor;
        }
    };

    /**
     * @param codePoint the character
     * @return {@code true} if the character is a colour code, {@code false} otherwise
     */
    boolean isColorCode(int codePoint);

    /**
     * Finds the pen colour after a colour code.
     *
     * @param codePoint     the colour code, one {@link #isColorCode} accepts
     * @param lineColor     the packed {@code 0xRRGGBBAA} colour the line started in
     * @param currentColor  the packed colour of the pen before the code
     * @param previousColor the packed colour of the pen before the last code, the line's colour before the first code
     * @return the packed colour of the following characters
     */
    int getColor(int codePoint, int lineColor, int currentColor, int previousColor);
}
