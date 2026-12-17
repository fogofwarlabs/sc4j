/**
 * Defines the frame-time profile of a loop: the {@link org.fogofwarlabs.sc4j.engine.profile.Profile} with its named
 * {@link org.fogofwarlabs.sc4j.engine.profile.ProfileSection}s, {@link org.fogofwarlabs.sc4j.engine.profile.ProfileCounter}s and
 * {@link org.fogofwarlabs.sc4j.engine.profile.ProfileSource}s, and the {@link org.fogofwarlabs.sc4j.engine.profile.ProfileReport} it makes of
 * each report interval and of each session. The {@link org.fogofwarlabs.sc4j.engine.profile.PacerProfile} measures the ticks of a
 * {@link org.fogofwarlabs.sc4j.engine.session.SimulationPacer}; the {@link org.fogofwarlabs.sc4j.engine.profile.TimelineProfileSource} and the
 * {@link org.fogofwarlabs.sc4j.engine.profile.SessionProfileSource} read the costs of a timeline and the statistics of a network session.
 * <p>
 * A profile only reads the clock and the measured totals; nothing it measures feeds back into a game.
 */
package org.fogofwarlabs.sc4j.engine.profile;
