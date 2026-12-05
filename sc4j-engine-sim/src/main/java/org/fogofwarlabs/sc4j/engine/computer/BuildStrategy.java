package org.fogofwarlabs.sc4j.engine.computer;

/**
 * Decides the buildings of a computer player: which buildings are built, where and by which worker. The engine default is
 * {@link StandardBuildStrategy}; the controller runs it after the economy strategy.
 */
@FunctionalInterface
public interface BuildStrategy extends ComputerStrategy {
}
