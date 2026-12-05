package org.fogofwarlabs.sc4j.engine.content.registry;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.animation.AnimationLibrary;
import org.fogofwarlabs.sc4j.engine.content.definition.*;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.rules.ContentRules;
import org.fogofwarlabs.sc4j.engine.rules.combat.DamageLayer;
import org.fogofwarlabs.sc4j.engine.rules.modifier.StatModifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Receives the content a mod registers for its games: the content kinds and the properties of their types, the types with their definitions,
 * the animation library and the rules (stat modifiers and damage layers). A mod reaches it through {@code ModRegistration.getContent()};
 * {@link #build()} freezes every registry, builds the rule set and closes the registration.
 * <p>
 * Every content starts with the engine kinds ({@link UnitType#KIND}, {@link WeaponType#KIND}, {@link MotionProfile#KIND},
 * {@link VisualType#KIND}, {@link UpgradeType#KIND}, {@link TechType#KIND}, {@link OrderType#KIND},
 * {@link SoundType#KIND}, {@link Faction#KIND}, {@link ResourceKind#KIND}, {@link DamageKind#KIND}, {@link Stat#KIND}, {@link UnitTag#KIND},
 * {@link MovementLayer#KIND}, {@link CapacityKind#KIND}, in this order), their engine properties ({@link UnitProperties} and the other property
 * declarations of {@code content.definition}), the engine per-player properties ({@link PlayerProperties}) and the engine types: the stats
 * ({@link Stat#getEngineStats()}), the unit tags ({@link UnitTag#getEngineTags()}) and the movement layers
 * ({@link MovementLayer#getEngineLayers()}, the air without pathing and collision). A mod adds its own kinds after them and its own properties
 * to any kind, then registers its types; it registers each kind in a fixed order, so the registration-order indices are the same on every
 * machine.
 */
public final class ContentRegistry implements ContentSchema {
    private final @NotNull List<@NotNull KindEntry<?>> kinds;
    private final @NotNull ContentRules.Builder rules;
    private @NotNull AnimationLibrary animations;

    private @Nullable ContentDefinition definition;

    /**
     * Creates a {@link ContentRegistry} instance, open for registrations, with the engine kinds, properties and stats registered and an empty
     * animation library.
     */
    public ContentRegistry() {
        this.kinds      = new ArrayList<>();
        this.rules      = new ContentRules.Builder();
        this.animations = AnimationLibrary.EMPTY;

        this.definition = null;

        this.addEngineKind(UnitType.KIND, UnitProperties.getProperties());
        this.addEngineKind(WeaponType.KIND, WeaponProperties.getProperties());
        this.addEngineKind(MotionProfile.KIND, MotionProperties.getProperties());
        this.addEngineKind(VisualType.KIND, VisualProperties.getProperties());
        this.addEngineKind(UpgradeType.KIND, UpgradeProperties.getProperties());
        this.addEngineKind(TechType.KIND, TechProperties.getProperties());
        this.addEngineKind(OrderType.KIND, OrderProperties.getProperties());
        this.addEngineKind(SoundType.KIND, List.of());
        this.addEngineKind(Faction.KIND, FactionProperties.getProperties());
        this.addEngineKind(ResourceKind.KIND, ResourceKindProperties.getProperties());
        this.addEngineKind(DamageKind.KIND, List.of());
        this.addEngineKind(Stat.KIND, List.of());
        this.addEngineKind(UnitTag.KIND, List.of());
        this.addEngineKind(MovementLayer.KIND, MovementLayerProperties.getProperties());
        this.addEngineKind(CapacityKind.KIND, CapacityKindProperties.getProperties());

        this.addPlayerProperty(UnitType.KIND, PlayerProperties.UNIT_AVAILABLE);
        this.addPlayerProperty(UnitType.KIND, PlayerProperties.UNIT_COUNT);
        this.addPlayerProperty(UnitType.KIND, PlayerProperties.COMPLETED_UNIT_COUNT);
        this.addPlayerProperty(UpgradeType.KIND, PlayerProperties.UPGRADE_LEVEL);
        this.addPlayerProperty(UpgradeType.KIND, PlayerProperties.MAXIMUM_UPGRADE_LEVEL, UpgradeProperties.MAXIMUM_LEVEL);
        this.addPlayerProperty(TechType.KIND, PlayerProperties.TECH_RESEARCHED);
        this.addPlayerProperty(TechType.KIND, PlayerProperties.TECH_AVAILABLE);

        for (Stat<?> stat : Stat.getEngineStats()) {
            this.register(stat);
        }

        for (UnitTag tag : UnitTag.getEngineTags()) {
            this.register(tag);
        }

        this.register(MovementLayer.GROUND);
        this.register(MovementLayer.AIR, new TypeDefinition.Builder<>(MovementLayer.KIND).set(MovementLayerProperties.PATHING, false)
                                                                                         .set(MovementLayerProperties.COLLISION, false)
                                                                                         .build());
    }

    /**
     * @return the registered kinds in registration order, the engine kinds first; the order of the per-game tables
     */
    @Override
    public @NotNull List<@NotNull ContentKind<?>> getKinds() {
        List<ContentKind<?>> registered = new ArrayList<>(this.kinds.size());

        for (KindEntry<?> entry : this.kinds) {
            registered.add(entry.getKind());
        }

        return List.copyOf(registered);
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
        return List.copyOf(this.requireEntry(kind).getProperties());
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
        return List.copyOf(this.requireEntry(kind).getPlayerProperties());
    }

    /**
     * Returns the registry of a kind: the types registered so far, or the kinds, programs and sets of the current animation library.
     *
     * @param <T>  the identity type
     * @param kind the kind
     * @return the registry
     * @throws IllegalArgumentException if the kind is not registered
     */
    @Override
    public <T extends ContentType> @NotNull TypeRegistry<T> getTypes(@NotNull ContentKind<T> kind) {
        TypeRegistry<T> library = ContentDefinition.findLibraryTypes(this.animations, kind);

        return library != null ? library : this.requireEntry(kind).getTypes();
    }


    /**
     * Adds a content kind after the kinds registered before it, without properties and types.
     *
     * @param kind the kind
     * @throws IllegalArgumentException if the kind, or another kind of the same name, is already registered
     * @throws IllegalStateException    if the registration is closed
     */
    public void addKind(@NotNull ContentKind<?> kind) {
        this.requireOpen();

        if (this.findKind(kind.getName()) != null || ContentDefinition.findLibraryTypes(this.animations, kind) != null) {
            throw Exceptions.newIllegalArgumentException("The content kind {0} is already registered.", kind);
        }

        this.kinds.add(new KindEntry<>(kind));
    }

    /**
     * Adds a property to the types of a kind, after the properties registered before it; its column follows theirs in the per-game table.
     *
     * @param kind     the kind
     * @param property the property
     * @throws IllegalArgumentException if the kind is not registered, or the property, or another property of the same name, is already registered for the kind
     * @throws IllegalStateException    if the registration is closed
     */
    public void addProperty(@NotNull ContentKind<?> kind, @NotNull TypeProperty<?> property) {
        this.requireOpen();

        KindEntry<?> entry = this.requireEntry(kind);

        if (this.findProperty(kind, property.getName()) != null) {
            throw Exceptions.newIllegalArgumentException("The {0} already have a property {1}.", kind, property);
        }

        entry.addProperty(property);
    }

    /**
     * Adds a per-player property to the types of a kind; every player starts at the property default.
     *
     * @param kind     the kind
     * @param property the per-player property
     * @throws IllegalArgumentException if the kind is not registered, or the property, or another per-player property of the same name, is already registered for the kind
     * @throws IllegalStateException    if the registration is closed
     */
    public void addPlayerProperty(@NotNull ContentKind<?> kind, @NotNull TypeProperty<?> property) {
        this.addPlayerPropertyEntry(kind, property, null);
    }

    /**
     * Adds a per-player property to the types of a kind; every player starts at the definition value of a property of the type, such as the
     * maximum upgrade level of a player at the maximum level of the upgrade type.
     *
     * @param <V>           the value type
     * @param kind          the kind
     * @param property      the per-player property
     * @param initialValues the property of the types whose definition values every player starts at
     * @throws IllegalArgumentException if the kind is not registered, the initial values are not a property of the kind, or the property, or another per-player property of the same name, is already registered for the kind
     * @throws IllegalStateException    if the registration is closed
     */
    public <V> void addPlayerProperty(@NotNull ContentKind<?> kind, @NotNull TypeProperty<V> property, @NotNull TypeProperty<V> initialValues) {
        this.addPlayerPropertyEntry(kind, property, initialValues);
    }

    private void addPlayerPropertyEntry(@NotNull ContentKind<?> kind, @NotNull TypeProperty<?> property, @Nullable TypeProperty<?> initialValues) {
        this.requireOpen();

        KindEntry<?> entry = this.requireEntry(kind);

        if (this.findPlayerProperty(kind, property.getName()) != null) {
            throw Exceptions.newIllegalArgumentException("The {0} already have a per-player property {1}.", kind, property);
        }

        if (initialValues != null && !entry.getProperties().contains(initialValues)) {
            throw Exceptions.newIllegalArgumentException("The {0} have no property {1}.", kind, initialValues);
        }

        entry.addPlayerProperty(property, initialValues);
    }

    /**
     * Registers a type of a registered kind at the next index of its kind, with every property at its default.
     *
     * @param <T>  the identity type
     * @param type the type
     * @return the registered type, for constant declarations
     * @throws IllegalArgumentException if the kind of the type is not registered, or the type or another one of its content id is already registered
     * @throws IllegalStateException    if the registration is closed
     */
    public <T extends ContentType> @NotNull T register(@NotNull T type) {
        return this.register(type, new TypeDefinition.Builder<>(getKindOf(type)).build());
    }

    /**
     * Registers a type of a registered kind at the next index of its kind, with its definition.
     *
     * @param <T>        the identity type
     * @param type       the type
     * @param definition the definition; every property it sets must be registered for the kind when the content is built
     * @return the registered type, for constant declarations
     * @throws IllegalArgumentException if the kind of the type is not registered or is not the kind of the definition, or the type or another one of its content id is already registered
     * @throws IllegalStateException    if the registration is closed
     */
    public <T extends ContentType> @NotNull T register(@NotNull T type, @NotNull TypeDefinition<T> definition) {
        this.requireOpen();

        ContentKind<T> kind = getKindOf(type);

        if (definition.getKind() != kind) {
            throw Exceptions.newIllegalArgumentException("The definition of {0} belongs to the {1}, not to the {2}.",
                                                         type, definition.getKind(), kind);
        }

        KindEntry<T> entry = this.requireEntry(kind);

        entry.getTypes().register(type);
        entry.getDefinitions().add(definition);

        return type;
    }

    /**
     * Sets the animation library of the content: the animation sets the visual types name, with the kinds and programs they use. The content
     * starts with an empty library, which holds the engine animation kinds.
     *
     * @param animations the animation library
     * @throws IllegalStateException if the registration is closed
     */
    public void setAnimations(@NotNull AnimationLibrary animations) {
        this.requireOpen();

        this.animations = animations;
    }

    /**
     * Adds a modifier to a stat; the modifiers of a stat are applied in the order they are added.
     *
     * @param <S>      the subject identity type
     * @param stat     the stat
     * @param modifier the modifier
     * @throws IllegalArgumentException if the stat is not registered
     * @throws IllegalStateException    if the registration is closed
     */
    public <S extends ContentType> void addModifier(@NotNull Stat<S> stat, @NotNull StatModifier<S> modifier) {
        this.requireOpen();

        if (!this.getTypes(Stat.KIND).contains(stat)) {
            throw Exceptions.newIllegalArgumentException("The stat {0} is not registered.", stat);
        }

        this.rules.addModifier(stat, modifier);
    }

    /**
     * Adds a damage layer at the end of the chain of a unit type; the unit type must be registered when the content is built.
     *
     * @param type  the unit type
     * @param layer the damage layer
     * @throws IllegalStateException if the registration is closed
     */
    public void addDamageLayer(@NotNull UnitType type, @NotNull DamageLayer layer) {
        this.requireOpen();

        this.rules.addDamageLayer(type, layer);
    }

    /**
     * Freezes every registry and builds the {@link ContentDefinition} instance; the first call closes the registration and later calls return the
     * same instance.
     *
     * @return the built {@link ContentDefinition} instance
     * @throws IllegalArgumentException if a definition sets a property that is not registered for its kind, or a damage layer names a unit type that is not registered
     */
    public @NotNull ContentDefinition build() {
        ContentDefinition built = this.definition;

        if (built != null) {
            return built;
        }

        for (KindEntry<?> entry : this.kinds) {
            for (TypeDefinition<?> typeDefinition : entry.getDefinitions()) {
                for (TypeProperty<?> property : typeDefinition.getProperties()) {
                    if (!entry.getProperties().contains(property)) {
                        throw Exceptions.newIllegalArgumentException("The property {0} is not registered for the {1}.", property, entry.getKind());
                    }
                }
            }
        }

        List<KindEntry<?>> frozen = new ArrayList<>(this.kinds.size());

        for (KindEntry<?> entry : this.kinds) {
            frozen.add(entry.freeze());
        }

        built = new ContentDefinition(List.copyOf(frozen), this.rules.build(this), this.animations);

        this.definition = built;

        return built;
    }

    @SuppressWarnings("unchecked")
    private static <T extends ContentType> @NotNull ContentKind<T> getKindOf(@NotNull T type) {
        // The kind of an identity holds identities of the identity's class.
        return (ContentKind<T>) type.getKind();
    }

    private <T extends ContentType> @NotNull KindEntry<T> requireEntry(@NotNull ContentKind<T> kind) {
        KindEntry<T> entry = ContentDefinition.findEntry(this.kinds, kind);

        if (entry == null) {
            throw Exceptions.newIllegalArgumentException("The content kind {0} is not registered.", kind);
        }

        return entry;
    }

    private void addEngineKind(@NotNull ContentKind<?> kind, @NotNull List<@NotNull TypeProperty<?>> properties) {
        this.addKind(kind);

        for (TypeProperty<?> property : properties) {
            this.addProperty(kind, property);
        }
    }

    private void requireOpen() {
        if (this.definition != null) {
            throw Exceptions.newIllegalStateException("The content is built; the registration is closed.");
        }
    }
}
