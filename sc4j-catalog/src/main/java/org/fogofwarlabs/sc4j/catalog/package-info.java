/**
 * Reads what is published for SC4J: the check whether the latest SC4J release is newer than a running version
 * ({@link org.fogofwarlabs.sc4j.catalog.ReleaseCheck}), the status of a single read on its own thread
 * ({@link org.fogofwarlabs.sc4j.catalog.ReleaseStatus}) through a {@link org.fogofwarlabs.sc4j.catalog.ReleaseReader}, and the release
 * service messages of the launcher link ({@link org.fogofwarlabs.sc4j.catalog.ReleaseCodecUtils}). Release tags are read as
 * {@link org.fogofwarlabs.sc4j.base.version.SemanticVersion}.
 * <p>
 * The GitHub release reader is in {@link org.fogofwarlabs.sc4j.catalog.github}, the mod catalog in {@link org.fogofwarlabs.sc4j.catalog.mods}.
 */
package org.fogofwarlabs.sc4j.catalog;
