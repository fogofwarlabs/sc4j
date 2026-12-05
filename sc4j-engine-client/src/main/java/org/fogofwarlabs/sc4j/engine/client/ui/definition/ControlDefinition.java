package org.fogofwarlabs.sc4j.engine.client.ui.definition;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.ui.TextAlignment;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Describes one control of a dialog: its id and name, its {@link ControlKind}, bounds relative to its parent, text and alignment, the values of
 * its typed properties (kept in their given order) and its child controls. A definition holds only properties its kind declares
 * ({@link ControlKind#declares}). A dialog format creates definitions with a {@link Builder}; the {@link DialogBuilder} turns them into widgets.
 */
public final class ControlDefinition {
    /**
     * Builds {@link ControlDefinition} instances.
     */
    public static final class Builder {
        private final @NotNull ControlKind kind;

        private int id;
        private @Nullable String name;

        private int x;
        private int y;
        private int width;
        private int height;

        private @Nullable String text;
        private @NotNull TextAlignment textAlignment;

        private final @NotNull Map<@NotNull ControlProperty<?>, @NotNull Object> properties;

        private final @NotNull List<@NotNull ControlDefinition> children;

        private Builder(@NotNull ControlKind kind) {
            this.kind = kind;

            this.id   = Widget.NO_ID;
            this.name = null;

            this.x      = 0;
            this.y      = 0;
            this.width  = 0;
            this.height = 0;

            this.text          = null;
            this.textAlignment = TextAlignment.LEFT;

            this.properties = new LinkedHashMap<>();

            this.children = new ArrayList<>();
        }

        /**
         * Sets the control id, unique in its dialog.
         *
         * @param id the id, or {@link Widget#NO_ID}
         * @return this instance for chaining
         */
        public @NotNull Builder setId(int id) {
            this.id = id;

            return this;
        }

        /**
         * Sets the control name, unique in its dialog.
         *
         * @param name the name, or {@code null} for none
         * @return this instance for chaining
         */
        public @NotNull Builder setName(@Nullable String name) {
            this.name = name;

            return this;
        }

        /**
         * Sets the bounds relative to the parent.
         *
         * @param x      the left edge, in pixels
         * @param y      the top edge, in pixels
         * @param width  the width in pixels, at least {@code 0}
         * @param height the height in pixels, at least {@code 0}
         * @return this instance for chaining
         */
        public @NotNull Builder setBounds(int x, int y, int width, int height) {
            this.x      = x;
            this.y      = y;
            this.width  = width;
            this.height = height;

            return this;
        }

        /**
         * Sets the text.
         *
         * @param text the text, or {@code null} for none
         * @return this instance for chaining
         */
        public @NotNull Builder setText(@Nullable String text) {
            this.text = text;

            return this;
        }

        /**
         * Sets the horizontal alignment of the text.
         *
         * @param textAlignment the alignment
         * @return this instance for chaining
         */
        public @NotNull Builder setTextAlignment(@NotNull TextAlignment textAlignment) {
            this.textAlignment = textAlignment;

            return this;
        }

        /**
         * Sets the value of a property, after the properties set before; a value set again keeps its place.
         *
         * @param <T>      the value type
         * @param property the property, one the kind declares
         * @param value    the value
         * @return this instance for chaining
         * @throws IllegalArgumentException if the kind does not declare the property
         */
        public <T> @NotNull Builder set(@NotNull ControlProperty<T> property, @NotNull T value) {
            if (!this.kind.declares(property)) {
                throw Exceptions.newIllegalArgumentException("The control kind {0} has no property {1}.", this.kind, property);
            }

            this.properties.put(property, value);

            return this;
        }

        /**
         * Adds a child control after the children added before.
         *
         * @param child the child
         * @return this instance for chaining
         */
        public @NotNull Builder addChild(@NotNull ControlDefinition child) {
            this.children.add(child);

            return this;
        }

        /**
         * Builds a {@link ControlDefinition} instance of the set values.
         *
         * @return the built {@link ControlDefinition} instance
         * @throws IllegalArgumentException if a size is negative
         */
        public @NotNull ControlDefinition build() {
            return new ControlDefinition(this);
        }
    }

    /**
     * Creates a {@link Builder} instance of a control of a kind: without id, name and text, at the origin with no size, left aligned, without
     * properties and children.
     *
     * @param kind the control kind
     * @return the created {@link Builder} instance
     */
    public static @NotNull Builder builder(@NotNull ControlKind kind) {
        return new Builder(kind);
    }


    private final @NotNull ControlKind kind;

    private final int id;
    private final @Nullable String name;

    private final int x;
    private final int y;
    private final int width;
    private final int height;

    private final @Nullable String text;
    private final @NotNull TextAlignment textAlignment;

    private final @NotNull Map<@NotNull ControlProperty<?>, @NotNull Object> properties;

    private final @NotNull List<@NotNull ControlDefinition> children;

    private ControlDefinition(@NotNull Builder builder) {
        if (builder.width < 0 || builder.height < 0) {
            throw Exceptions.newIllegalArgumentException("A control has no negative size: {0}x{1}", builder.width, builder.height);
        }

        this.kind = builder.kind;

        this.id   = builder.id;
        this.name = builder.name;

        this.x      = builder.x;
        this.y      = builder.y;
        this.width  = builder.width;
        this.height = builder.height;

        this.text          = builder.text;
        this.textAlignment = builder.textAlignment;

        this.properties = Collections.unmodifiableMap(new LinkedHashMap<>(builder.properties));

        this.children = List.copyOf(builder.children);
    }

    /**
     * @return the control kind
     */
    public @NotNull ControlKind getKind() {
        return this.kind;
    }

    /**
     * @return the control id, unique in its dialog, or {@link Widget#NO_ID}
     */
    public int getId() {
        return this.id;
    }

    /**
     * @return the control name, unique in its dialog, or {@code null} for a control without name
     */
    public @Nullable String getName() {
        return this.name;
    }

    /**
     * @return the left edge relative to the parent, in pixels
     */
    public int getX() {
        return this.x;
    }

    /**
     * @return the top edge relative to the parent, in pixels
     */
    public int getY() {
        return this.y;
    }

    /**
     * @return the width in pixels
     */
    public int getWidth() {
        return this.width;
    }

    /**
     * @return the height in pixels
     */
    public int getHeight() {
        return this.height;
    }

    /**
     * @return the text, or {@code null} if the control has none
     */
    public @Nullable String getText() {
        return this.text;
    }

    /**
     * @return the horizontal alignment of the text
     */
    public @NotNull TextAlignment getTextAlignment() {
        return this.textAlignment;
    }

    /**
     * @return the properties the definition sets, in their given order, unmodifiable
     */
    public @NotNull Set<@NotNull ControlProperty<?>> getProperties() {
        return this.properties.keySet();
    }

    /**
     * @return the child controls in drawing order, unmodifiable
     */
    public @NotNull List<@NotNull ControlDefinition> getChildren() {
        return this.children;
    }


    /**
     * Finds the value of a property.
     *
     * @param <T>      the value type
     * @param property the property
     * @return the value, or {@code null} if the definition does not set it
     */
    public <T> @Nullable T find(@NotNull ControlProperty<T> property) {
        Object value = this.properties.get(property);

        return value != null ? property.getType().cast(value) : null;
    }

    /**
     * Returns the value of a property, or a fallback when the definition does not set it.
     *
     * @param <T>      the value type
     * @param property the property
     * @param fallback the value of a property the definition does not set
     * @return the value
     */
    public <T> @NotNull T get(@NotNull ControlProperty<T> property, @NotNull T fallback) {
        T value = this.find(property);

        return value != null ? value : fallback;
    }

    /**
     * Creates a {@link Builder} instance holding the values of this definition, for a format that changes a definition, for example an overlay
     * of a game's dialog.
     *
     * @return the created {@link Builder} instance
     */
    public @NotNull Builder toBuilder() {
        Builder builder = builder(this.kind).setId(this.id).setName(this.name).setBounds(this.x, this.y, this.width, this.height)
                                            .setText(this.text).setTextAlignment(this.textAlignment);

        builder.properties.putAll(this.properties);
        builder.children.addAll(this.children);

        return builder;
    }
}
