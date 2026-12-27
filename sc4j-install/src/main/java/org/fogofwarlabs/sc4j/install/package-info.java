/**
 * Resolves the folders of an SC4J install ({@link org.fogofwarlabs.sc4j.install.InstallLayout}): its programs, the mod jars and the user
 * data. The user files have a layout per owner: a mod ({@link org.fogofwarlabs.sc4j.install.ModFiles}), the launcher
 * ({@link org.fogofwarlabs.sc4j.install.LauncherFiles}), Beacon.Link ({@link org.fogofwarlabs.sc4j.install.BeaconLinkFiles}) and
 * translation ({@link org.fogofwarlabs.sc4j.install.TranslationFiles}). The development install of the source tree is found by
 * {@link org.fogofwarlabs.sc4j.install.DevelopmentInstall}. The platforms of the user packages and the operating system checks are
 * {@link org.fogofwarlabs.sc4j.install.PackagePlatform}.
 */
package org.fogofwarlabs.sc4j.install;
