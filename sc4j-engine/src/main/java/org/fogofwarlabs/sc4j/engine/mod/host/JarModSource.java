package org.fogofwarlabs.sc4j.engine.mod.host;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.identity.ModContentDigestUtils;
import org.fogofwarlabs.sc4j.engine.mod.identity.ModIdentity;
import org.fogofwarlabs.sc4j.manifest.*;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationProblem;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Provides the mod of a mod jar: its manifest is read and validated without loading a class, the entry class is created in the jar's own
 * {@link ModClassLoader}, and the content digest is the jar's ({@link ModContentDigestUtils}).
 * <p>
 * The mods the manifest requires ({@code requires}) are looked up among the jars of the install's mods folder by their manifest ids, each
 * with the requirements of its own: every required mod must be installed once, in a version that satisfies the requirement
 * ({@link ModRequirement#isSatisfiedBy}) and for this engine, and the requirements must not form a cycle. Each required jar gets its own class
 * loader below the mod's, so the mod uses the required mods' classes without bundling them; the required mods' entries are not created. The
 * identity of each required jar (without identity data) becomes identity data of the run, so two runs match only with the same required jars.
 */
public final class JarModSource extends ModSource {
    private static final @NotNull Logger LOGGER = Logger.of(JarModSource.class);
    private static final @NotNull String JAR_EXTENSION = ".jar";

    /**
     * Creates a {@link JarModSource} instance from a mod jar: reads and validates its manifest; every problem is logged.
     *
     * @param jar the mod jar
     * @return the created {@link JarModSource} instance
     * @throws ModException if the jar does not exist, cannot be read or has an invalid manifest
     */
    public static @NotNull JarModSource read(@NotNull Path jar) throws ModException {
        if (!Files.isRegularFile(jar)) {
            throw ModException.create("The mod jar does not exist: {0}", jar);
        }

        try {
            return new JarModSource(ModManifestReader.read(jar));
        } catch (ManifestException exception) {
            logProblems(exception.getResult());

            throw ModException.create("The mod jar {0} has an invalid manifest.", jar);
        }
    }

    private static void logProblems(@NotNull ValidationResult result) {
        for (ValidationProblem problem : result.getProblems()) {
            LOGGER.error("MANIFEST: {0}", problem.describe());
        }
    }

    /**
     * Reads the manifests of the jars of the mods folder by mod id; a jar that cannot be read is skipped, and an id of several jars maps to
     * {@code null}.
     *
     * @param modsDirectory the mods folder
     * @return the mod jars by mod id, empty if the folder does not exist
     * @throws ModException if the folder cannot be listed
     */
    private static @NotNull Map<@NotNull String, @Nullable ModArchive> readInstalledMods(@NotNull Path modsDirectory) throws ModException {
        Map<String, ModArchive> installed = new HashMap<>();

        if (!Files.isDirectory(modsDirectory)) {
            return installed;
        }

        try (DirectoryStream<Path> jars = Files.newDirectoryStream(modsDirectory, "*" + JAR_EXTENSION)) {
            for (Path jar : jars) {
                ModArchive archive;

                try {
                    archive = ModManifestReader.read(jar);
                } catch (ManifestException exception) {
                    LOGGER.debug("REQUIRES: {0} skipped, {1}", jar, exception.getMessage());

                    continue;
                }

                String modId = archive.getManifest().getId();

                installed.put(modId, installed.containsKey(modId) ? null : archive);
            }
        } catch (IOException exception) {
            throw ModException.create(exception, "The mods folder {0} cannot be listed: {1}", modsDirectory, exception.getMessage());
        }

        return installed;
    }

    private static byte @NotNull [] computeDigest(@NotNull ModArchive archive) throws ModException {
        try {
            return ModContentDigestUtils.compute(archive.getPath());
        } catch (IOException exception) {
            throw ModException.create(exception, "The mod jar cannot be read for its identity: {0}", exception.getMessage());
        }
    }


    private final @NotNull ModArchive archive;

    /**
     * Creates a {@link JarModSource} instance.
     *
     * @param archive the mod jar with its validated manifest
     */
    private JarModSource(@NotNull ModArchive archive) {
        this.archive = archive;
    }

    /**
     * @return the validated manifest of the mod
     */
    @Override
    public @NotNull ModManifest getManifest() {
        return this.archive.getManifest();
    }

    /**
     * @return the mod jar
     */
    public @NotNull Path getJar() {
        return this.archive.getPath();
    }


    /**
     * Creates the mod with the class loaders it needs; the mod host closes the result when the run ends.
     * <p>
     * Resolves the required mods in the install's mods folder, creates their class loaders (each below the class loaders of its own
     * requirements) and the mod jar's class loader over them, and creates the entry class.
     *
     * @param options the options of the mod host: the install with the mods a jar requires, and the parent class loader
     * @return the created mod with its class loader
     * @throws ModException if a required mod is missing or unusable, or the entry cannot be created
     */
    @Override
    @NotNull LoadedMod load(@NotNull ModHostOptions options) throws ModException {
        ModLoader loader = new ModLoader(options.getParentClassLoader());
        List<IgnoreException.Callback> releases = new ArrayList<>();
        List<byte[]> requirementData = new ArrayList<>();
        Map<String, ModClassLoader> resolved = new HashMap<>();

        try {
            List<ModClassLoader> requiredLoaders = List.of();

            if (!this.getManifest().getRequirements().isEmpty()) {
                Map<String, ModArchive> installed = readInstalledMods(options.getInstall().getModsDirectory());

                requiredLoaders = this.resolveRequirements(this.getManifest(), installed, loader, resolved, new LinkedHashSet<>(),
                                                           releases, requirementData);
            }

            LoadedMod loaded = loader.load(this.archive, requiredLoaders);

            releases.add(loaded::close);

            return new LoadedMod(loaded.getMod(), loaded.getClassLoader(), requirementData, releases);
        } catch (ModException | RuntimeException | Error exception) {
            IgnoreException.execute(
                    releases.reversed().toArray(IgnoreException.Callback[]::new)
            );

            throw exception;
        }
    }

    /**
     * Creates the class loaders of the mods a manifest requires, in the order of its requirements, each after the class loaders of its own
     * requirements; a mod required twice gets one class loader.
     *
     * @param manifest        the manifest whose requirements are resolved
     * @param installed       the installed mod jars by mod id
     * @param loader          the loader that creates the class loaders
     * @param resolved        the class loaders created so far by mod id
     * @param resolving       the ids of the mods being resolved, for cycle detection
     * @param releases        receives what releases each created class loader
     * @param requirementData receives the identity data of each required jar
     * @return the class loaders of the required mods, in the order of the requirements
     * @throws ModException if a required mod is missing or unusable, or the requirements form a cycle
     */
    private @NotNull List<@NotNull ModClassLoader> resolveRequirements(@NotNull ModManifest manifest, @NotNull Map<String, ModArchive> installed,
                                                                       @NotNull ModLoader loader,
                                                                       @NotNull Map<String, ModClassLoader> resolved, @NotNull Set<String> resolving,
                                                                       @NotNull List<IgnoreException.Callback> releases,
                                                                       @NotNull List<byte[]> requirementData) throws ModException {
        List<ModClassLoader> requiredLoaders = new ArrayList<>(manifest.getRequirements().size());

        resolving.add(manifest.getId());

        for (ModRequirement requirement : manifest.getRequirements()) {
            String requiredId = requirement.getId();
            ModClassLoader known = resolved.get(requiredId);

            if (known != null) {
                requiredLoaders.add(known);

                continue;
            }

            if (resolving.contains(requiredId)) {
                throw ModException.create("The mods {0} require each other.", resolving);
            }

            ModArchive required = this.findRequired(manifest, requirement, installed);
            List<ModClassLoader> layers = this.resolveRequirements(required.getManifest(), installed, loader, resolved, resolving,
                                                                   releases, requirementData);
            ModClassLoader classLoader = loader.createClassLoader(required, layers);

            releases.add(classLoader::close);
            resolved.put(requiredId, classLoader);
            requirementData.add(this.describeRequired(required));
            requiredLoaders.add(classLoader);
            LOGGER.info("REQUIRES: {0} {1} ({2})", requiredId, required.getManifest().getVersion(), required.getPath());
        }

        resolving.remove(manifest.getId());

        return requiredLoaders;
    }

    private @NotNull ModArchive findRequired(@NotNull ModManifest manifest, @NotNull ModRequirement requirement,
                                             @NotNull Map<String, ModArchive> installed) throws ModException {
        String requiredId = requirement.getId();

        if (!installed.containsKey(requiredId)) {
            throw ModException.create("The mod {0} requires {1}, which is not installed.", manifest.getId(), requirement);
        }

        ModArchive required = installed.get(requiredId);

        if (required == null) {
            throw ModException.create("The mod {0} requires {1}, which several jars of the mods folder declare.", manifest.getId(), requiredId);
        }

        ModManifest requiredManifest = required.getManifest();

        if (!requirement.isSatisfiedBy(requiredManifest.getVersion())) {
            throw ModException.create("The mod {0} requires {1}, the installed version is {2}.", manifest.getId(), requirement,
                                      requiredManifest.getVersion());
        }

        if (!requiredManifest.checkEngine(EngineVersion.CURRENT).isValid()) {
            throw ModException.create("The mod {0} requires {1}, which needs engine {2}.", manifest.getId(), requiredId,
                                      requiredManifest.getEngine());
        }

        return required;
    }

    /**
     * Writes the identity of a required jar, without identity data, as identity data of the run.
     *
     * @param required the required mod jar
     * @return the written identity
     * @throws ModException if the jar cannot be read or the identity cannot be written
     */
    private byte @NotNull [] describeRequired(@NotNull ModArchive required) throws ModException {
        ModIdentity identity = ModIdentity.create(EngineVersion.CURRENT, required.getManifest(), computeDigest(required), List.of());
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        try (DataOutputStream output = new DataOutputStream(bytes)) {
            identity.write(output);
        } catch (IOException exception) {
            throw ModException.create(exception, "The identity of {0} cannot be written: {1}", required.getPath(), exception.getMessage());
        }

        return bytes.toByteArray();
    }

    /**
     * Computes the digest of the mod's content for the run's mod identity.
     *
     * @return the SHA-256 digest of the jar's content
     * @throws ModException if the jar cannot be read
     */
    @Override
    byte @NotNull [] computeContentDigest() throws ModException {
        return computeDigest(this.archive);
    }
}
