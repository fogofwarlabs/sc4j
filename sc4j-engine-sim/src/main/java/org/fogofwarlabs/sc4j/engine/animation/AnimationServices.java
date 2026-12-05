package org.fogofwarlabs.sc4j.engine.animation;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds the effect services of one game's animation system, each under the service interface the instructions look it up by
 * ({@link AnimationContext#require}). It is immutable; a lookup compares the registered interfaces by identity and allocates nothing.
 * {@snippet :
 * AnimationServices services = new AnimationServices.Builder()
 *         .add(SoundEffects.class, new StandardSoundEffects())
 *         .add(TorchEffects.class, new MyTorchEffects())
 *         .build();
 *}
 */
public final class AnimationServices {
    /**
     * Builds {@link AnimationServices} instances.
     */
    public static final class Builder {
        private final @NotNull List<@NotNull Class<? extends AnimationService>> types;
        private final @NotNull List<@NotNull AnimationService> services;

        /**
         * Creates a {@link Builder} instance without services.
         */
        public Builder() {
            this.types    = new ArrayList<>();
            this.services = new ArrayList<>();
        }

        /**
         * Adds a service under its interface.
         *
         * @param <S>     the service interface
         * @param type    the service interface the instructions look the service up by
         * @param service the service of the game
         * @return this instance for chaining
         * @throws IllegalArgumentException if a service of the interface is already added
         */
        public <S extends AnimationService> @NotNull Builder add(@NotNull Class<S> type, @NotNull S service) {
            if (this.types.contains(type)) {
                throw Exceptions.newIllegalArgumentException("The animation service {0} is added twice.", type.getName());
            }

            this.types.add(type);
            this.services.add(service);

            return this;
        }


        /**
         * Builds an {@link AnimationServices} instance of the added services.
         *
         * @return the built {@link AnimationServices} instance
         */
        public @NotNull AnimationServices build() {
            return new AnimationServices(this.types.toArray(new Class<?>[0]), this.services.toArray(new AnimationService[0]));
        }
    }

    private final @NotNull Class<?> @NotNull [] types;
    private final @NotNull AnimationService @NotNull [] services;

    private AnimationServices(@NotNull Class<?> @NotNull [] types, @NotNull AnimationService @NotNull [] services) {
        this.types    = types;
        this.services = services;
    }

    /**
     * Finds the service of an interface.
     *
     * @param <S>  the service interface
     * @param type the service interface
     * @return the service, or {@code null} if none is added under the interface
     */
    public <S extends AnimationService> @Nullable S find(@NotNull Class<S> type) {
        for (int index = 0; index < this.types.length; index++) {
            if (this.types[index] == type) {
                return type.cast(this.services[index]);
            }
        }

        return null;
    }

    /**
     * Returns the service of an interface.
     *
     * @param <S>  the service interface
     * @param type the service interface
     * @return the service
     * @throws IllegalStateException if no service is added under the interface
     */
    public <S extends AnimationService> @NotNull S require(@NotNull Class<S> type) {
        S service = this.find(type);

        if (service == null) {
            throw Exceptions.newIllegalStateException("The game has no animation service {0}.", type.getName());
        }

        return service;
    }


    /**
     * Attaches every service to its game ({@link AnimationService#attach}), in the order they were added. The animation system calls this once,
     * when it is attached.
     *
     * @param game the game
     */
    public void attach(@NotNull Game game) {
        for (AnimationService service : this.services) {
            service.attach(game);
        }
    }
}
