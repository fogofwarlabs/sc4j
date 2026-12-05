/**
 * Reads what is published for SC4J: the check whether the latest SC4J release is newer than a running version
 * ({@link org.fogofwarlabs.sc4j.catalog.ReleaseCheck}), with release tags read as
 * {@link org.fogofwarlabs.sc4j.base.version.SemanticVersion}, and the status of a run that reads it once on its own thread
 * ({@link org.fogofwarlabs.sc4j.catalog.ReleaseStatus}) through a {@link org.fogofwarlabs.sc4j.catalog.ReleaseReader}: the releases of a
 * repository, or the launcher's own look, which the launcher hands its runs over its link
 * ({@link org.fogofwarlabs.sc4j.catalog.ReleaseCodecUtils}). The GitHub release reader is in {@link org.fogofwarlabs.sc4j.catalog.github},
 * the mod catalog in {@link org.fogofwarlabs.sc4j.catalog.mods}.
 */
package org.fogofwarlabs.sc4j.catalog;
