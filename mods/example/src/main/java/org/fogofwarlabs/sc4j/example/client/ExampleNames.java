package org.fogofwarlabs.sc4j.example.client;

import org.fogofwarlabs.sc4j.base.text.TextCatalog;
import org.fogofwarlabs.sc4j.engine.client.view.ContentNames;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.example.content.ExampleContent;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.MissingResourceException;

/**
 * Holds the shown names of the example's content in one language: the names of the catalog {@value #CATALOG_NAME} by content name, read once
 * for the types the default client shows ({@link ExampleContent#getShownTypes()}). Any other type is shown by its content name.
 */
public final class ExampleNames implements ContentNames {
    /**
     * The base name of the catalog of the names, {@code example/texts/names.properties} and its translations.
     */
    public static final @NotNull String CATALOG_NAME = "example.texts.names";

    private static final @NotNull TextCatalog CATALOG = new TextCatalog(CATALOG_NAME, ExampleNames.class.getClassLoader());

    private final @NotNull Map<@NotNull ContentType, @NotNull String> names;

    /**
     * Creates an {@link ExampleNames} instance with the names of a language.
     *
     * @param content the example's content
     * @param locale  the locale of the names
     * @throws MissingResourceException if the catalog lacks the name of a shown type
     */
    public ExampleNames(@NotNull ExampleContent content, @NotNull Locale locale) {
        this.names = new HashMap<>();

        for (ContentType type : content.getShownTypes()) {
            this.names.put(type, CATALOG.get(type.getId().getName(), locale));
        }
    }

    /**
     * Returns the shown name of a content type.
     *
     * @param type the content type
     * @return the name of the catalog, or the content name for a type the default client does not show
     */
    @Override
    public @NotNull String getName(@NotNull ContentType type) {
        String name = this.names.get(type);

        return name != null ? name : type.getId().getName();
    }
}
