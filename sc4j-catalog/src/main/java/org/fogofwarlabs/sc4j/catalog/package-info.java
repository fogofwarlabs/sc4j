/**
 * Reads what is published for SC4J: the check whether the latest SC4J release is newer than a running version and the reader of the latest
 * version for a release status ({@link org.fogofwarlabs.sc4j.catalog.ReleaseCheck}), and the release service messages of the launcher link
 * ({@link org.fogofwarlabs.sc4j.catalog.ReleaseCodecUtils}). Release tags are read as {@link org.fogofwarlabs.sc4j.base.version.SemanticVersion}.
 * <p>
 * The GitHub release reader is in {@link org.fogofwarlabs.sc4j.catalog.github}, the mod catalog in {@link org.fogofwarlabs.sc4j.catalog.mods}.
 */
package org.fogofwarlabs.sc4j.catalog;
