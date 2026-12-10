/**
 * Defines the state hash: one {@code 64}-bit value over the simulation state, compared between runs to detect a desynchronization.
 * <p>
 * {@link org.fogofwarlabs.sc4j.engine.state.StateHash} is the mixing function and {@link org.fogofwarlabs.sc4j.engine.state.StateHashContributor}
 * is implemented by every part of the simulation state. The game fixes the order of the contributions; each contributor mixes its values in a
 * fixed order of its own.
 */
package org.fogofwarlabs.sc4j.engine.state;
