package org.fogofwarlabs.sc4j.engine.computer;

/**
 * Decides the army of a computer player: which fighting units are trained and when and where they attack. The engine default is
 * {@link StandardArmyStrategy}; the controller runs it last in every decision.
 */
@FunctionalInterface
public interface ArmyStrategy extends ComputerStrategy {
}
