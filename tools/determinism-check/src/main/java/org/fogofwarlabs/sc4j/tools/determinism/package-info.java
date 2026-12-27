/**
 * Holds the determinism check of the build: runtime JVMs play the same games of a mod jar locally, over the loopback address, as replays,
 * over Beacon.Link and with rollback, and their state hashes, outcomes and replays must be equal
 * ({@link org.fogofwarlabs.sc4j.tools.determinism.DeterminismCheck}).
 */
package org.fogofwarlabs.sc4j.tools.determinism;
