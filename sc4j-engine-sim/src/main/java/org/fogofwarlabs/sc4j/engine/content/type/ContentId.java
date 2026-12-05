package org.fogofwarlabs.sc4j.engine.content.type;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Names one content element across data files, maps, saves and diagnostics: a namespace, usually the id of the mod that declares the element,
 * and a name inside it, written {@code namespace:name} (for example {@code demo:tiller}).
 * <p>
 * A namespace holds lower-case ASCII letters, digits, {@code _}, {@code -} and {@code .}; a name holds the same characters and {@code /}.
 * Both are at least one character long. Ids compare by value; the simulation never orders anything by them. The hash code is a fixed
 * function of the text, the same on every machine, so a state hash may mix it ({@link ContentType#hashOf}).
 */
public final class ContentId {
    /**
     * The character between the namespace and the name.
     */
    public static final char SEPARATOR = ':';
    /**
     * The namespace of the content the engine declares itself, such as the engine stats.
     */
    public static final @NotNull String ENGINE_NAMESPACE = "sc4j";

    /**
     * The multiplier that combines the hash codes of the namespace and the name.
     */
    private static final int HASH_MULTIPLIER = 31;

    /**
     * Creates a {@link ContentId} instance.
     *
     * @param namespace the namespace
     * @param name      the name inside the namespace
     * @return the created {@link ContentId} instance
     * @throws IllegalArgumentException if the namespace or the name is empty or holds a character it may not hold
     */
    public static @NotNull ContentId of(@NotNull String namespace, @NotNull String name) {
        if (!isValidPart(namespace, false)) {
            throw Exceptions.newIllegalArgumentException("Invalid content namespace: {0}", namespace);
        }

        if (!isValidPart(name, true)) {
            throw Exceptions.newIllegalArgumentException("Invalid content name: {0}", name);
        }

        return new ContentId(namespace, name);
    }

    /**
     * Parses a content id written {@code namespace:name}.
     *
     * @param text the written id
     * @return the parsed {@link ContentId} instance
     * @throws IllegalArgumentException if the text has no namespace or a part is invalid
     */
    public static @NotNull ContentId parse(@NotNull String text) {
        int separator = text.indexOf(SEPARATOR);

        if (separator < 0) {
            throw Exceptions.newIllegalArgumentException("The content id {0} has no namespace.", text);
        }

        return of(text.substring(0, separator), text.substring(separator + 1));
    }

    /**
     * Parses a content id written {@code namespace:name}, or a bare {@code name} inside a default namespace, as a data file that declares
     * the elements of one namespace writes its own ids.
     *
     * @param text             the written id
     * @param defaultNamespace the namespace of a bare name
     * @return the parsed {@link ContentId} instance
     * @throws IllegalArgumentException if a part is invalid
     */
    public static @NotNull ContentId parse(@NotNull String text, @NotNull String defaultNamespace) {
        return text.indexOf(SEPARATOR) < 0 ? of(defaultNamespace, text) : parse(text);
    }

    /**
     * Checks whether a text is a valid namespace.
     *
     * @param namespace the text
     * @return {@code true} if the text is a valid namespace, {@code false} otherwise
     */
    public static boolean isValidNamespace(@NotNull String namespace) {
        return isValidPart(namespace, false);
    }

    private static boolean isValidPart(@NotNull String part, boolean name) {
        if (part.isEmpty()) {
            return false;
        }

        for (int index = 0; index < part.length(); index++) {
            char character = part.charAt(index);
            boolean valid = character >= 'a' && character <= 'z' || character >= '0' && character <= '9' ||
                            character == '_' || character == '-' || character == '.' || name && character == '/';

            if (!valid) {
                return false;
            }
        }

        return true;
    }


    private final @NotNull String namespace;
    private final @NotNull String name;
    private final int hash;

    private ContentId(@NotNull String namespace, @NotNull String name) {
        this.namespace = namespace;
        this.name      = name;
        this.hash      = HASH_MULTIPLIER * namespace.hashCode() + name.hashCode();
    }

    /**
     * @return the namespace, usually the id of the declaring mod
     */
    public @NotNull String getNamespace() {
        return this.namespace;
    }

    /**
     * @return the name inside the namespace
     */
    public @NotNull String getName() {
        return this.name;
    }


    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is a content id with the same namespace and name, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof ContentId id && this.namespace.equals(id.namespace) && this.name.equals(id.name);
    }

    /**
     * @return the hash code of the namespace and the name, a fixed function of the text
     */
    @Override
    public int hashCode() {
        return this.hash;
    }

    /**
     * @return the id written {@code namespace:name}
     */
    @Override
    public @NotNull String toString() {
        return this.namespace + SEPARATOR + this.name;
    }
}
