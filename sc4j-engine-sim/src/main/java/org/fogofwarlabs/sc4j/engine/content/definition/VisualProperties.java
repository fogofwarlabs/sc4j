package org.fogofwarlabs.sc4j.engine.content.definition;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.animation.AnimationSet;
import org.fogofwarlabs.sc4j.engine.content.property.*;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.List;

/**
 * Declares the engine properties of the visual types ({@link VisualType#KIND}), which every content registers in the order of
 * {@link #getProperties()}. A data file names each property by its name; a mod adds its own properties to the kind through the content registry.
 */
public final class VisualProperties {
    /**
     * The resource id of the sprite sheet of the visual, a constant; empty by default, which names the sheet of the visual's own name.
     */
    public static final @NotNull ConstantProperty<String> SPRITE_SHEET = new ConstantProperty<>("spriteSheet", "", VisualProperties::readSpriteSheet);
    /**
     * The number of facing rows of the sprite sheet; {@code 1} by default, a sheet without facings.
     */
    public static final @NotNull IntProperty FACINGS = new IntProperty("facings", 1);
    /**
     * The set of the content's animation library that plays the frames of the visual; none by default.
     */
    public static final @NotNull ReferenceProperty<AnimationSet> ANIMATION_SET = new ReferenceProperty<>("animationSet", AnimationSet.KIND);

    private static final @NotNull List<@NotNull TypeProperty<?>> PROPERTIES = List.of(SPRITE_SHEET, FACINGS, ANIMATION_SET);

    /**
     * @return the engine properties of the kind in registration order
     */
    public static @NotNull List<@NotNull TypeProperty<?>> getProperties() {
        return PROPERTIES;
    }

    /**
     * Returns the resource key of the sprite sheet of a visual type: the id its {@link #SPRITE_SHEET} value names, or the name of its content
     * id for an empty value.
     *
     * @param type        the visual type
     * @param spriteSheet the {@link #SPRITE_SHEET} value of the type
     * @return the resource key of the sprite sheet
     */
    public static @NotNull ResourceKey getSpriteSheetKey(@NotNull VisualType type, @NotNull String spriteSheet) {
        return ResourceKey.of(spriteSheet.isEmpty() ? type.getId().getName() : spriteSheet);
    }

    private static @NotNull String readSpriteSheet(@NotNull Object value, @NotNull String location, @NotNull PropertyReadContext context) throws IOException {
        String name = JsonObjectReader.toText(value, location);

        try {
            ResourceKey.of(name);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "{0}: invalid sprite sheet id {1}.", location, name);
        }

        return name;
    }

    private VisualProperties() {
    }
}
