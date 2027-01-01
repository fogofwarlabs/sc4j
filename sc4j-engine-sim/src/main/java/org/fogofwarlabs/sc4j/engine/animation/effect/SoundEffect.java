package org.fogofwarlabs.sc4j.engine.animation.effect;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.SoundType;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds one sound a tick raised, as a {@link SoundEffectListener} hands it to the {@link SoundPlayer}: its source entity or none, its sound
 * type, its world position and the values the game took in that tick ({@link SoundEffects#findValues}).
 * <p>
 * The position and the values are those of the sound's tick; the source entity may have been freed and its slot reused since.
 */
public final class SoundEffect {
    private final @Nullable Entity source;
    private final @NotNull SoundType sound;

    private final int x;
    private final int y;

    private final @Nullable Object values;

    /**
     * Creates a {@link SoundEffect} instance.
     *
     * @param source the entity whose animation made the sound, or {@code null} for a sound without a source
     * @param sound  the sound type
     * @param x      the world x of the sound in world units, {@code 0} for a source without position
     * @param y      the world y of the sound in world units, {@code 0} for a source without position
     * @param values the values the game took when it raised the sound, or {@code null} for none
     */
    public SoundEffect(@Nullable Entity source, @NotNull SoundType sound, int x, int y, @Nullable Object values) {
        this.source = source;
        this.sound  = sound;

        this.x = x;
        this.y = y;

        this.values = values;
    }

    /**
     * @return the entity whose animation made the sound, or {@code null} for a sound without a source
     */
    public @Nullable Entity findSource() {
        return this.source;
    }

    /**
     * @return the sound type
     */
    public @NotNull SoundType getSound() {
        return this.sound;
    }

    /**
     * @return the world x of the sound in world units, {@code 0} for a source without position
     */
    public int getX() {
        return this.x;
    }

    /**
     * @return the world y of the sound in world units, {@code 0} for a source without position
     */
    public int getY() {
        return this.y;
    }

    /**
     * Finds the values of the sound as a type.
     *
     * @param <V>  the values type
     * @param type the values type
     * @return the values, or {@code null} if the sound has none or they are not of the type
     */
    public <V> @Nullable V findValues(@NotNull Class<V> type) {
        return type.isInstance(this.values) ? type.cast(this.values) : null;
    }

    /**
     * Returns the values of the sound as a type.
     *
     * @param <V>  the values type
     * @param type the values type
     * @return the values
     * @throws IllegalStateException if the sound has no values of the type
     */
    public <V> @NotNull V requireValues(@NotNull Class<V> type) {
        V found = this.findValues(type);

        if (found == null) {
            throw Exceptions.newIllegalStateException("The sound {0} has no values of the type {1}.", this.sound, type.getName());
        }

        return found;
    }


    /**
     * @return the sound type, the source if it has one and the position, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        String origin = this.source != null ? " of " + this.source : " without source";

        return "SoundEffect[" + this.sound + origin + " at " + this.x + ", " + this.y + "]";
    }
}
