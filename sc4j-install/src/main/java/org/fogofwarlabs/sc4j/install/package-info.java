/**
 * Resolves the folders of an SC4J install ({@link org.fogofwarlabs.sc4j.install.InstallLayout}): its programs, the mod jars and the user
 * data, with a layout per owner of user files: a mod ({@link org.fogofwarlabs.sc4j.install.ModFiles}), the launcher
 * ({@link org.fogofwarlabs.sc4j.install.LauncherFiles}), Beacon.Link ({@link org.fogofwarlabs.sc4j.install.BeaconLinkFiles}) and
 * translation ({@link org.fogofwarlabs.sc4j.install.TranslationFiles}), and the development install of the source tree
 * ({@link org.fogofwarlabs.sc4j.install.DevelopmentInstall}). The launcher, the runtime and the mods share it.
 */
package org.fogofwarlabs.sc4j.install;
