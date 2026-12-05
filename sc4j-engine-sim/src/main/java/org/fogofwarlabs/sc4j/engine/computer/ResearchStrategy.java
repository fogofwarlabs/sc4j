package org.fogofwarlabs.sc4j.engine.computer;

/**
 * Decides the research of a computer player: which techs and upgrade levels are researched and where. The engine default is
 * {@link StandardResearchStrategy}; the controller runs it after the build strategy.
 */
@FunctionalInterface
public interface ResearchStrategy extends ComputerStrategy {
}
