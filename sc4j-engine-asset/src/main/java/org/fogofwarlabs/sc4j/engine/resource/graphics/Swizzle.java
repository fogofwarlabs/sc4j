package org.fogofwarlabs.sc4j.engine.resource.graphics;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Maps the stored channels of a layer to the channels its role reads: each of red, green, blue and alpha reads a stored channel or a
 * constant. A device applies the mapping when it samples the layer. Swizzles are equal when they map every channel the same way.
 */
public final class Swizzle {
    /**
     * Reads every channel from itself.
     */
    public static final @NotNull Swizzle IDENTITY = new Swizzle(Channel.RED, Channel.GREEN, Channel.BLUE, Channel.ALPHA);

    /**
     * Creates a {@link Swizzle} instance.
     *
     * @param red   the source of the red channel
     * @param green the source of the green channel
     * @param blue  the source of the blue channel
     * @param alpha the source of the alpha channel
     * @return the created {@link Swizzle} instance
     */
    public static @NotNull Swizzle of(@NotNull Channel red, @NotNull Channel green, @NotNull Channel blue, @NotNull Channel alpha) {
        return new Swizzle(red, green, blue, alpha);
    }

    /**
     * Creates a {@link Swizzle} instance that reads every channel from one source, such as a mask stored in the alpha channel.
     *
     * @param channel the source of every channel
     * @return the created {@link Swizzle} instance
     */
    public static @NotNull Swizzle broadcast(@NotNull Channel channel) {
        return new Swizzle(channel, channel, channel, channel);
    }


    private final @NotNull Channel red;
    private final @NotNull Channel green;
    private final @NotNull Channel blue;
    private final @NotNull Channel alpha;

    private Swizzle(@NotNull Channel red, @NotNull Channel green, @NotNull Channel blue, @NotNull Channel alpha) {
        this.red   = red;
        this.green = green;
        this.blue  = blue;
        this.alpha = alpha;
    }

    /**
     * Returns where a channel reads from.
     *
     * @param target the channel, {@link Channel#RED}, {@link Channel#GREEN}, {@link Channel#BLUE} or {@link Channel#ALPHA}
     * @return the stored channel or the constant the channel reads
     * @throws IllegalArgumentException if the channel is a constant
     */
    public @NotNull Channel getSource(@NotNull Channel target) {
        return switch (target) {
            case RED -> this.red;
            case GREEN -> this.green;
            case BLUE -> this.blue;
            case ALPHA -> this.alpha;
            case ZERO, ONE -> throw Exceptions.newIllegalArgumentException("A constant reads no channel: {0}", target);
        };
    }


    /**
     * Indicates whether some other object is "equal to" this one.
     *
     * @param other the reference object with which to compare
     * @return {@code true} if this object is the same as the other argument, {@code false} otherwise
     * @implSpec Two swizzles are equal when they map every channel the same way.
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof Swizzle swizzle &&
               this.red == swizzle.red && this.green == swizzle.green && this.blue == swizzle.blue && this.alpha == swizzle.alpha;
    }

    /**
     * Returns a hash code value for the object.
     *
     * @return a hash code value for this object
     * @implSpec Returns the hash code of the four sources, consistent with {@link #equals(Object)}.
     */
    @Override
    public int hashCode() {
        return Objects.hash(this.red, this.green, this.blue, this.alpha);
    }

    /**
     * {@return a string representation of the object}
     *
     * @implSpec Returns the sources of red, green, blue and alpha in order.
     */
    @Override
    public @NotNull String toString() {
        return this.red + ", " + this.green + ", " + this.blue + ", " + this.alpha;
    }
}
