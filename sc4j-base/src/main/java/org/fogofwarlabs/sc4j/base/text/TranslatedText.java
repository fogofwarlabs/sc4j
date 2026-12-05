package org.fogofwarlabs.sc4j.base.text;

import org.jetbrains.annotations.NotNull;

/**
 * Names a text shown to the player by its translation key, the key of the text in a {@link TextCatalog}; the value that holds it, often an
 * enum constant, stays free of any language.
 */
public interface TranslatedText {
    /**
     * @return the key of the text in its catalog
     */
    @NotNull String getTranslationKey();
}
