package org.fogofwarlabs.sc4j.engine.computer;

/**
 * Decides the economy of a computer player: which workers gather where and how many workers are trained. The engine default is
 * {@link StandardEconomyStrategy}; the controller runs it first in every decision.
 */
@FunctionalInterface
public interface EconomyStrategy extends ComputerStrategy {
}
