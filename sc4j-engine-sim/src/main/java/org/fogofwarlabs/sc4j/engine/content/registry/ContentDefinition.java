package org.fogofwarlabs.sc4j.engine.content.registry;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.animation.AnimationLibrary;
import org.fogofwarlabs.sc4j.engine.animation.AnimationProgram;
import org.fogofwarlabs.sc4j.engine.animation.AnimationSet;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.rules.ContentRules;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Holds the frozen content of a mod: every kind with its properties and per-player properties, its types in registration order and their
 * definitions, the animation library and the rule set. Every game creates its per-game tables from it; the definition never changes.
 * <p>
 * The definition owns the indices of its identities. It resolves the registry of each kind ({@link TypeResolver}), the kinds, programs and
 * sets of the animation library included.
 */
public final class ContentDefinition implements ContentSchema {
    /**
     * The index of a kind the content does not have.
     */
    @ApiStatus.Internal
    public static final int NO_KIND = -1;

    /**
     * Returns the registry of the animation library for one of its kinds.
     *
     * @param <T>        the identity type
     * @param animations the animation library
     * @param kind       the kind
     * @return the registry, or {@code null} if the kind is not a kind of the animation library
     */
    @SuppressWarnings("unchecked")
    static <T extends ContentType> @Nullable TypeRegistry<T> findLibraryTypes(@NotNull AnimationLibrary animations, @NotNull ContentKind<T> kind) {
        TypeRegistry<?> types = null;

        if (kind == AnimationKind.KIND) {
            types = animations.getKinds();
        } else if (kind == AnimationProgram.KIND) {
            types = animations.getPrograms();
        } else if (kind == AnimationSet.KIND) {
            types = animations.getSets();
        }

        // The library registry of a kind holds the identities of the kind.
        return (TypeRegistry<T>) types;
    }

    /**
     * Finds the entry of a kind.
     *
     * @param <T>     the identity type
     * @param entries the entries
     * @param kind    the kind
     * @return the entry, or {@code null} if no entry holds the kind
     */
    @SuppressWarnings("unchecked")
    static <T extends ContentType> @Nullable KindEntry<T> findEntry(@NotNull List<@NotNull KindEntry<?>> entries, @NotNull ContentKind<T> kind) {
        for (KindEntry<?> entry : entries) {
            if (entry.getKind() == kind) {
                // The entry of a kind holds identities of the kind.
                return (KindEntry<T>) entry;
            }
        }

        return null;
    }


    private final @NotNull List<@NotNull KindEntry<?>> kinds;
    private final @NotNull List<@NotNull ContentKind<?>> kindList;
    private final int @NotNull [] kindIndexes;

    private final @NotNull ContentRules rules;
    private final @NotNull AnimationLibrary animations;

    /**
     * Creates a {@link ContentDefinition} instance over frozen kinds.
     *
     * @param kinds      the frozen kinds in registration order
     * @param rules      the rule set
     * @param animations the animation library
     */
    ContentDefinition(@NotNull List<@NotNull KindEntry<?>> kinds, @NotNull ContentRules rules, @NotNull AnimationLibrary animations) {
        List<ContentKind<?>> kindList = new ArrayList<>(kinds.size());
        int lookupLength = 0;

        for (KindEntry<?> entry : kinds) {
            kindList.add(entry.getKind());
            lookupLength = Math.max(lookupLength, entry.getKind().getLookupPosition() + 1);
        }

        this.kinds       = kinds;
        this.kindList    = List.copyOf(kindList);
        this.kindIndexes = new int[lookupLength];

        this.rules      = rules;
        this.animations = animations;

        Arrays.fill(this.kindIndexes, NO_KIND);

        for (int index = 0; index < kinds.size(); index++) {
            this.kindIndexes[kinds.get(index).getKind().getLookupPosition()] = index;
        }
    }

    /**
     * @return the registered kinds in registration order, the engine kinds first; the order of the per-game tables
     */
    @Override
    public @NotNull List<@NotNull ContentKind<?>> getKinds() {
        return this.kindList;
    }

    /**
     * Finds the position of a kind in {@link #getKinds()} with one array read.
     *
     * @param kind the kind
     * @return the position, or {@link #NO_KIND} if the kind is not registered
     */
    @ApiStatus.Internal
    public int findKindIndex(@NotNull ContentKind<?> kind) {
        int position = kind.getLookupPosition();

        return position < this.kindIndexes.length ? this.kindIndexes[position] : NO_KIND;
    }

    /**
     * Returns the properties of the types of a kind.
     *
     * @param kind the kind
     * @return the properties in registration order, the engine properties first
     * @throws IllegalArgumentException if the kind is not registered
     */
    @Override
    public @NotNull List<@NotNull TypeProperty<?>> getProperties(@NotNull ContentKind<?> kind) {
        return this.requireEntry(kind).getProperties();
    }

    /**
     * Returns the per-player properties of the types of a kind.
     *
     * @param kind the kind
     * @return the properties in registration order, the engine properties first
     * @throws IllegalArgumentException if the kind is not registered
     */
    @Override
    public @NotNull List<@NotNull TypeProperty<?>> getPlayerProperties(@NotNull ContentKind<?> kind) {
        return this.requireEntry(kind).getPlayerProperties();
    }

    /**
     * Returns the registry of a kind, a kind of the animation library included.
     *
     * @param <T>  the identity type
     * @param kind the kind, such as {@link UnitType#KIND}
     * @return the registry
     * @throws IllegalArgumentException if the content has no registry of the kind
     */
    @Override
    public <T extends ContentType> @NotNull TypeRegistry<T> getTypes(@NotNull ContentKind<T> kind) {
        TypeRegistry<T> library = findLibraryTypes(this.animations, kind);

        return library != null ? library : this.requireEntry(kind).getTypes();
    }

    /**
     * Returns the definition of a type.
     *
     * @param <T>  the identity type
     * @param type the type
     * @return the definition
     * @throws IllegalArgumentException if the kind of the type or the type is not registered
     */
    @SuppressWarnings("unchecked")
    public <T extends ContentType> @NotNull TypeDefinition<T> getDefinition(@NotNull T type) {
        // The kind of an identity holds identities of the identity's class.
        ContentKind<T> kind = (ContentKind<T>) type.getKind();
        KindEntry<T> entry = this.requireEntry(kind);

        return entry.getDefinitions().get(entry.getTypes().requireIndex(type));
    }

    /**
     * Returns the definition of the type at an index.
     *
     * @param <T>   the identity type
     * @param kind  the kind
     * @param index the registration-order index
     * @return the definition
     * @throws IllegalArgumentException  if the kind is not registered
     * @throws IndexOutOfBoundsException if no type of the kind has the index
     */
    public <T extends ContentType> @NotNull TypeDefinition<T> getDefinition(@NotNull ContentKind<T> kind, int index) {
        KindEntry<T> entry = this.requireEntry(kind);

        // Rejects an index without a registered type.
        entry.getTypes().get(index);

        return entry.getDefinitions().get(index);
    }

    /**
     * Returns the property whose definition values every player starts at for a per-player property.
     *
     * @param <V>            the value type
     * @param kind           the kind
     * @param playerProperty the per-player property
     * @return the property of the types, or {@code null} if every player starts at the default of the per-player property
     * @throws IllegalArgumentException if the kind is not registered
     */
    @SuppressWarnings("unchecked")
    public <V> @Nullable TypeProperty<V> findInitialValues(@NotNull ContentKind<?> kind, @NotNull TypeProperty<V> playerProperty) {
        // The registry accepts only a property of the per-player property's value type as its initial values.
        return (TypeProperty<V>) this.requireEntry(kind).findInitialValues(playerProperty);
    }

    /**
     * @return the animation library: the sets the visual types name, with their kinds and programs
     */
    public @NotNull AnimationLibrary getAnimations() {
        return this.animations;
    }

    /**
     * @return the rule set: the modifiers of each stat and the damage layers of each unit type
     */
    public @NotNull ContentRules getRules() {
        return this.rules;
    }

    @SuppressWarnings("unchecked")
    private <T extends ContentType> @NotNull KindEntry<T> requireEntry(@NotNull ContentKind<T> kind) {
        int index = this.findKindIndex(kind);

        if (index == NO_KIND) {
            throw Exceptions.newIllegalArgumentException("The content has no kind {0}.", kind);
        }

        // The entry of a kind holds identities of the kind.
        return (KindEntry<T>) this.kinds.get(index);
    }
}
