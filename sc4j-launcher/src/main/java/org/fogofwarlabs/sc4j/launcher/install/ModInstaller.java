package org.fogofwarlabs.sc4j.launcher.install;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseClient;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseException;
import org.fogofwarlabs.sc4j.catalog.mods.ModRelease;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.PermissionsFile;
import org.fogofwarlabs.sc4j.launcher.catalog.ModCatalog;
import org.fogofwarlabs.sc4j.launcher.catalog.ModCodeChecker;
import org.fogofwarlabs.sc4j.launcher.catalog.ModEntry;
import org.fogofwarlabs.sc4j.launcher.catalog.ModStatus;
import org.fogofwarlabs.sc4j.launcher.update.PackageSwap;
import org.fogofwarlabs.sc4j.launcher.update.UpdateFolder;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleConsumer;

/**
 * Installs, updates and removes mods from the releases of GitHub repositories. A mod release carries the mod jar {@code <id>.jar} and its
 * checksum file {@code <id>.jar.sha256}.
 * <p>
 * A downloaded jar waits in the update folder ({@link UpdateFolder#getModsDirectory()}) until it is checked: its checksum must match and the
 * launcher's checks ({@link ModCatalog#checkNewJar}) must pass: a valid manifest and images, a supported engine version, an id that no other
 * jar of {@code mods/} declares, apart from the jar it replaces, and code that is open to mods. A jar whose id one installed jar declares
 * replaces that jar, including with the installed or an older release. A refused jar never joins {@code mods/}.
 * <p>
 * The repository and release of each installed mod are recorded in {@code userdata/mod-sources.json} ({@link ModSourcesFile}) for
 * {@link #findUpdates} and {@link #findReleaseState}. Removing a mod removes its record.
 * <p>
 * What the user allowed a mod for always ({@link PermissionsFile}) goes when the mod is removed or replaced by a jar of another repository.
 */
public final class ModInstaller {
    private static final @NotNull String JAR_EXTENSION = ".jar";
    private static final long MAXIMUM_JAR_SIZE = 1024L * 1024 * 1024;

    private final @NotNull InstallLayout install;
    private final @NotNull ReleaseClient client;
    private final @NotNull ModCodeChecker codeChecker;

    private final @NotNull ModSourcesFile sourcesFile;
    private final @NotNull PermissionsFile permissionsFile;
    private final @NotNull Path downloadDirectory;

    /**
     * Creates a {@link ModInstaller} instance.
     *
     * @param install         the install
     * @param client          the client that reads the releases
     * @param codeChecker     the checker of the code of a downloaded mod
     * @param permissionsFile what the user allowed the mods for always
     */
    public ModInstaller(@NotNull InstallLayout install, @NotNull ReleaseClient client, @NotNull ModCodeChecker codeChecker,
                        @NotNull PermissionsFile permissionsFile) {
        this.install     = install;
        this.client      = client;
        this.codeChecker = codeChecker;

        this.sourcesFile       = new ModSourcesFile(install.getLauncherFiles().getModSourcesFile());
        this.permissionsFile   = permissionsFile;
        this.downloadDirectory = UpdateFolder.of(install).getModsDirectory();
    }

    /**
     * @return the record of the mods installed from releases
     */
    public @NotNull ModSourcesFile getSourcesFile() {
        return this.sourcesFile;
    }

    /**
     * @return the reader of the releases
     */
    public @NotNull ReleaseClient getClient() {
        return this.client;
    }

    /**
     * Downloads the jar of a mod release into the update folder, kept only if its checksum matches, and checks its code, so that
     * {@link #install} has the result.
     *
     * @param release  the mod release
     * @param catalog  the mods of the install, for the id check and the mods it requires
     * @param replaced the installed mod the jar is to replace, or {@code null} for the installed jar of the same id, if there is one
     * @param progress receives the share downloaded, from {@code 0} to {@code 1}, on the downloading thread
     * @return the downloaded jar, still outside {@code mods/}
     * @throws IOException if the jar cannot be downloaded, does not match its checksum or cannot be written
     */
    public @NotNull Path download(@NotNull ModRelease release, @NotNull ModCatalog catalog, @Nullable ModEntry replaced,
                                  @NotNull DoubleConsumer progress) throws IOException {
        Path target = this.downloadDirectory.resolve(release.getJarFile().getName());

        this.client.download(release.getJarFile(), release.getChecksumFile(), target, MAXIMUM_JAR_SIZE, progress);
        this.check(target, catalog, replaced);

        return target;
    }

    /**
     * Installs a downloaded jar if it passes the launcher's checks, as {@code mods/<id>.jar} or in place of the jar it replaces, and records
     * its repository and release. Without a replaced mod, the one installed jar that declares the downloaded jar's id is replaced. A refused
     * jar is deleted. The mod keeps what it is allowed for always only if the replaced jar came from the same repository.
     *
     * @param release    the release the jar was downloaded from
     * @param downloaded the downloaded jar ({@link #download})
     * @param catalog    the mods of the install, for the id check
     * @param replaced   the installed mod the jar replaces, or {@code null} to replace the installed jar of the same id, if there is one
     * @return the installed jar, or the reasons it was refused
     * @throws IOException if the jar cannot be moved into {@code mods/}, a jar of that name exists already, or a record cannot be written
     */
    public @NotNull ModInstallResult install(@NotNull ModRelease release, @NotNull Path downloaded, @NotNull ModCatalog catalog,
                                             @Nullable ModEntry replaced) throws IOException {
        ModEntry checked = this.check(downloaded, catalog, replaced);
        ModManifest manifest = checked.findManifest();
        ModEntry target = replaced == null && manifest != null ? findInstalled(catalog, manifest.getId()) : replaced;

        if (checked.getStatus() == ModStatus.ERROR || manifest == null) {
            Files.deleteIfExists(downloaded);

            return new ModInstallResult(null, checked.getIssues());
        }

        Path modsDirectory = this.install.getModsDirectory();
        Path targetJar = target != null ? target.getJar() : modsDirectory.resolve(manifest.getId() + JAR_EXTENSION);
        String jarName = String.valueOf(targetJar.getFileName());
        ModSource previous = this.findSource(jarName);

        // Removed before the jar takes its place: a failure in between only makes the mod ask again.
        if (previous == null || !previous.getRepository().toString().equals(release.getRepository().toString())) {
            this.permissionsFile.removeMod(manifest.getId());
        }

        if (target != null && target.findManifest() != null && !target.findManifest().getId().equals(manifest.getId())) {
            this.permissionsFile.removeMod(target.findManifest().getId());
        }

        Files.createDirectories(modsDirectory);

        if (target != null) {
            Files.move(downloaded, targetJar, StandardCopyOption.REPLACE_EXISTING);
        } else {
            Files.move(downloaded, targetJar);
        }

        this.record(jarName, new ModSource(jarName, release.getRepository(), release.getTag()));

        return new ModInstallResult(jarName, List.of());
    }

    /**
     * Checks a downloaded jar against the installed ones. The result of the code check is kept until the jar changes.
     */
    private @NotNull ModEntry check(@NotNull Path downloaded, @NotNull ModCatalog catalog, @Nullable ModEntry replaced) {
        ModEntry checked = catalog.checkNewJar(downloaded, replaced == null ? null : replaced.getJarName(), this.codeChecker);
        ModManifest manifest = checked.findManifest();
        ModEntry installed = replaced == null && manifest != null ? findInstalled(catalog, manifest.getId()) : null;

        return installed == null ? checked : catalog.checkNewJar(downloaded, installed.getJarName(), this.codeChecker);
    }

    /**
     * Finds the record of an installed jar.
     *
     * @param jarName the jar file name, such as {@code my-mod.jar}
     * @return the repository and release the jar was installed from, or {@code null} if the jar has no record
     * @throws IOException if the record cannot be read
     */
    public @Nullable ModSource findSource(@NotNull String jarName) throws IOException {
        for (ModSource source : this.sourcesFile.read()) {
            if (source.getJarName().equals(jarName)) {
                return source;
            }
        }

        return null;
    }

    /**
     * Finds the state of an installed mod against the releases of its repository ({@link ModReleaseState#decide}) from its record, the known
     * newer release and whether the install ships it ({@link PackageSwap#readPackageMods}).
     *
     * @param entry      the installed mod, with a valid manifest
     * @param newerKnown whether a newer release of the mod is known ({@link #findUpdates})
     * @return the state of the mod
     * @throws IOException              if the record or the list of the jars the install ships cannot be read
     * @throws IllegalArgumentException if the mod has no valid manifest
     */
    public @NotNull ModReleaseState findReleaseState(@NotNull ModEntry entry, boolean newerKnown) throws IOException {
        ModManifest manifest = entry.findManifest();

        if (manifest == null) {
            throw Exceptions.newIllegalArgumentException("The mod {0} has no valid manifest.", entry.getJar());
        }

        ModSource source = this.findSource(entry.getJarName());
        List<String> shippedJars = PackageSwap.readPackageMods(this.install.getRoot());

        return ModReleaseState.decide(manifest.getVersion(), source == null ? null : source.getRelease(), newerKnown,
                                      shippedJars != null && shippedJars.contains(entry.getJarName()));
    }

    /**
     * Finds the one installed jar that declares a mod id.
     *
     * @param catalog the mods of the install
     * @param modId   the mod id
     * @return the jar, or {@code null} if no jar or more than one declares the id
     */
    private static @Nullable ModEntry findInstalled(@NotNull ModCatalog catalog, @NotNull String modId) {
        ModEntry found = null;

        for (ModEntry entry : catalog.getEntries()) {
            ModManifest manifest = entry.findManifest();

            if (manifest != null && manifest.getId().equals(modId)) {
                if (found != null) {
                    return null;
                }

                found = entry;
            }
        }

        return found;
    }

    /**
     * Removes a mod: deletes its jar, what it is allowed for always and its record. Its settings, storage and logs in {@code userdata/} stay.
     *
     * @param entry the mod
     * @throws IOException if the jar cannot be deleted, such as while the mod runs, or if a record cannot be written
     */
    public void remove(@NotNull ModEntry entry) throws IOException {
        ModManifest manifest = entry.findManifest();

        Files.deleteIfExists(entry.getJar());

        if (manifest != null) {
            this.permissionsFile.removeMod(manifest.getId());
        }

        this.record(entry.getJarName(), null);
    }

    /**
     * Finds the installed mods with a newer release: each recorded mod that is installed is checked against the latest release of its
     * repository. A newer release has a higher version or, if a tag is not a version, any other tag. A repository that cannot be read is
     * skipped.
     *
     * @param catalog the mods of the install
     * @return the newer release of each such mod by its jar file name
     * @throws IOException if the record cannot be read
     */
    public @NotNull Map<@NotNull String, @NotNull ModRelease> findUpdates(@NotNull ModCatalog catalog) throws IOException {
        Map<String, ModRelease> updates = new LinkedHashMap<>();

        for (ModSource source : this.sourcesFile.read()) {
            if (catalog.findByJarName(source.getJarName()) == null) {
                continue;
            }

            ModRelease latest;

            try {
                latest = ModRelease.find(this.client, source.getRepository(), source.getJarName());
            } catch (ReleaseException exception) {
                continue;
            }

            SemanticVersion latestVersion = SemanticVersion.parseTag(latest.getTag());
            SemanticVersion installedVersion = SemanticVersion.parseTag(source.getRelease());
            boolean newer = latestVersion != null && installedVersion != null ? latestVersion.isNewerThan(installedVersion)
                                                                              : !latest.getTag().equals(source.getRelease());

            if (newer) {
                updates.put(source.getJarName(), latest);
            }
        }

        return updates;
    }

    private void record(@NotNull String jarName, @Nullable ModSource source) throws IOException {
        List<ModSource> sources = new ArrayList<>();
        boolean changed = source != null;

        for (ModSource recorded : this.sourcesFile.read()) {
            if (recorded.getJarName().equals(jarName)) {
                changed = true;
            } else {
                sources.add(recorded);
            }
        }

        if (source != null) {
            sources.add(source);
        }

        if (changed) {
            this.sourcesFile.write(sources);
        }
    }
}
