package org.fogofwarlabs.sc4j.engine.content.type;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * Names one kind of content, such as the unit types or the factions: an open key a mod declares once, as a constant, and registers in the
 * content registry together with the properties of its types. The engine kinds are the {@code KIND} constants of the engine identity classes
 * ({@link UnitType#KIND} and the others); a mod declares its own kinds the same way. Kinds compare by identity.
 * <p>
 * The name is the section name of the kind in data files ({@code "units"}); the factory creates the identity of a content id a data file
 * declares. A kind without factory, such as the animation programs, has identities only the mod's code creates.
 *
 * @param <T> the identity type
 */
public final class ContentKind<T extends ContentType> {
    /**
     * The pattern of a kind name: letters, digits, {@code _}, {@code -} and {@code .}.
     */
    private static final @NotNull Pattern NAME_PATTERN = Pattern.compile("[A-Za-z0-9_.-]+");

    private static @NotNull String requireName(@NotNull String name) {
        if (!NAME_PATTERN.matcher(name).matches()) {
            throw Exceptions.newIllegalArgumentException("Invalid content kind name: {0}", name);
        }

        return name;
    }


    private final @NotNull String name;
    private final @Nullable Function<@NotNull ContentId, @NotNull T> factory;

    /**
     * Creates a {@link ContentKind} instance whose identities data files may declare.
     *
     * @param name    the section name in data files and the name in diagnostics
     * @param factory creates the identity of a declared content id
     * @throws IllegalArgumentException if the name is not a valid kind name
     */
    public ContentKind(@NotNull String name, @NotNull Function<@NotNull ContentId, @NotNull T> factory) {
        this.name    = requireName(name);
        this.factory = factory;
    }

    /**
     * Creates a {@link ContentKind} instance whose identities only code creates.
     *
     * @param name the name in diagnostics
     * @throws IllegalArgumentException if the name is not a valid kind name
     */
    public ContentKind(@NotNull String name) {
        this.name    = requireName(name);
        this.factory = null;
    }

    /**
     * @return the section name in data files and the name in diagnostics
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return {@code true} if data files may declare identities of this kind, {@code false} otherwise
     */
    public boolean isDeclarable() {
        return this.factory != null;
    }


    /**
     * Creates the identity of a content id a data file declares.
     *
     * @param id the content id
     * @return the created identity
     * @throws IllegalStateException if data files may not declare identities of this kind
     */
    public @NotNull T create(@NotNull ContentId id) {
        Function<ContentId, T> creator = this.factory;

        if (creator == null) {
            throw Exceptions.newIllegalStateException("Data files cannot declare {0}.", this.name);
        }

        return creator.apply(id);
    }

    /**
     * @return the kind name, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
