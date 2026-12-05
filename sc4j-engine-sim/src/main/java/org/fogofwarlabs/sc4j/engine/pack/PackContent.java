package org.fogofwarlabs.sc4j.engine.pack;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.animation.AnimationLibrary;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.rules.requirement.declarative.DeclarativeRequirements;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Holds the content definitions of a standard pack ({@link PackContentReader#read}): the types the content file declares, kind by kind in
 * the order of the schema it was read with, each with its definition and named by its content id in the pack's namespace, the declarative
 * requirements of the unit types and the animation library of the file's animation kinds and sets. The types are new identities, not yet
 * registered; {@link #register} registers them with their definitions, and the library, in a content registry.
 */
public final class PackContent {
    /**
     * Holds the types of one kind the content file declares, in file order, with their definitions.
     *
     * @param <T> the identity type
     */
    static final class KindContent<T extends ContentType> {
        private final @NotNull ContentKind<T> kind;
        private final @NotNull List<@NotNull T> types;
        private final @NotNull List<@NotNull TypeDefinition<T>> definitions;

        /**
         * Creates a {@link KindContent} instance.
         *
         * @param kind        the kind
         * @param types       the types in file order
         * @param definitions the definitions, at the positions of their types
         */
        KindContent(@NotNull ContentKind<T> kind, @NotNull List<@NotNull T> types, @NotNull List<@NotNull TypeDefinition<T>> definitions) {
            this.kind        = kind;
            this.types       = List.copyOf(types);
            this.definitions = List.copyOf(definitions);
        }

        /**
         * Registers the types with their definitions.
         *
         * @param content the content registry
         */
        void register(@NotNull ContentRegistry content) {
            for (int index = 0; index < this.types.size(); index++) {
                content.register(this.types.get(index), this.definitions.get(index));
            }
        }
    }

    private final @NotNull String namespace;

    private final @NotNull List<@NotNull KindContent<?>> kinds;
    private final @NotNull DeclarativeRequirements requirements;
    private final @Nullable AnimationLibrary animations;

    /**
     * Creates a {@link PackContent} instance.
     *
     * @param namespace    the namespace of the pack, the namespace of the declared types
     * @param kinds        the types of each kind, in schema order
     * @param requirements the declarative requirements of the unit types
     * @param animations   the animation library of the file, or {@code null} if the file declares no animation kinds and sets
     */
    PackContent(@NotNull String namespace, @NotNull List<@NotNull KindContent<?>> kinds, @NotNull DeclarativeRequirements requirements,
                @Nullable AnimationLibrary animations) {
        this.namespace = namespace;

        this.kinds        = List.copyOf(kinds);
        this.requirements = requirements;
        this.animations   = animations;
    }

    /**
     * @return the content namespace of the pack: every type the content file declares has a content id in it
     */
    public @NotNull String getNamespace() {
        return this.namespace;
    }

    /**
     * Returns the types of a kind the content file declares.
     *
     * @param <T>  the identity type
     * @param kind the kind
     * @return the types in file order, empty if the file declares none
     */
    @SuppressWarnings("unchecked")
    public <T extends ContentType> @NotNull List<@NotNull T> getTypes(@NotNull ContentKind<T> kind) {
        for (KindContent<?> content : this.kinds) {
            if (content.kind == kind) {
                // The content of a kind holds identities of the kind.
                return (List<T>) content.types;
            }
        }

        return List.of();
    }

    /**
     * Returns the definition of a type the content file declares.
     *
     * @param <T>  the identity type
     * @param type the type
     * @return the definition
     * @throws IllegalArgumentException if the content file does not declare the type
     */
    @SuppressWarnings("unchecked")
    public <T extends ContentType> @NotNull TypeDefinition<T> getDefinition(@NotNull T type) {
        for (KindContent<?> content : this.kinds) {
            int index = content.types.indexOf(type);

            if (index >= 0) {
                // The content of a kind holds definitions of the kind's identities.
                return (TypeDefinition<T>) content.definitions.get(index);
            }
        }

        throw Exceptions.newIllegalArgumentException("The pack content has no {0}.", type);
    }

    /**
     * @return the declarative requirements of the pack content
     */
    public @NotNull DeclarativeRequirements getRequirements() {
        return this.requirements;
    }

    /**
     * @return the animation library of the content file: its animation kinds and sets with their programs, or {@code null} if the file declares no animation kinds and sets
     */
    public @Nullable AnimationLibrary getAnimations() {
        return this.animations;
    }


    /**
     * Returns a type the content file declares.
     *
     * @param <T>  the identity type
     * @param kind the kind
     * @param id   the content id
     * @return the type
     * @throws IllegalArgumentException if the content file declares no type of the kind with the id
     */
    public <T extends ContentType> @NotNull T require(@NotNull ContentKind<T> kind, @NotNull ContentId id) {
        for (T type : this.getTypes(kind)) {
            if (type.getId().equals(id)) {
                return type;
            }
        }

        throw Exceptions.newIllegalArgumentException("The pack content has no {0} {1}.", kind, id);
    }

    /**
     * Registers the content in a content registry: the animation library of the file, if it declares one, as the library of the content, then
     * every type with its definition, kind by kind in schema order and within a kind in file order. A mod calls it once, while it registers its
     * content.
     *
     * @param content the content registry of the mod's games
     * @throws IllegalArgumentException if a kind is not registered or a type is already registered
     * @throws IllegalStateException    if the registry is closed
     */
    public void register(@NotNull ContentRegistry content) {
        if (this.animations != null) {
            content.setAnimations(this.animations);
        }

        for (KindContent<?> kind : this.kinds) {
            kind.register(content);
        }
    }
}
