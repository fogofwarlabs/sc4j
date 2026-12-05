package org.fogofwarlabs.sc4j.engine.computer;

import org.jetbrains.annotations.NotNull;

/**
 * Creates one strategy of a computer player when its {@link StandardComputerController} is created, such as {@code StandardArmyStrategy::new}.
 *
 * @param <S> the strategy type
 */
@FunctionalInterface
public interface ComputerStrategyFactory<S extends ComputerStrategy> {
    /**
     * Creates the strategy of a computer player.
     *
     * @param context what the computer player knows and acts through, with every system of the game created
     * @return the created strategy
     */
    @NotNull S create(@NotNull ComputerContext context);
}
