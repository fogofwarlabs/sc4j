package org.fogofwarlabs.sc4j.engine.mod.host;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.check.ModAccess;
import org.fogofwarlabs.sc4j.check.ModChecker;
import org.fogofwarlabs.sc4j.engine.mod.Mod;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ModTool;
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
 * Provides the mod of a mod jar: its manifest is read and validated without loading a class, its classes and those of the mods it requires
 * are checked ({@link ModChecker}), the mod and its tools are created in the jar's own {@link ModClassLoader}, and the content digest is the jar's
 * ({@link ModContentDigestUtils}). The jar is opened once and stays open until the source is closed.
 * <p>
 * The mods the manifest requires ({@code requires}) are looked up among the jars of the install's mods folder by their manifest ids, each
 * with the requirements of its own: every required mod must be installed once, in a version that satisfies the requirement
 * ({@link ModRequirement#isSatisfiedBy}) and for this engine, and the requirements must not form a cycle. Each required jar gets its own class
 * loader below the mod's, so the mod uses the required mods' classes without bundling them; the required mods' entries are not created. The
 * identity of each required jar (without identity data) becomes identity data of the run, so two runs match only with the same required jars.
 */
public final class JarModSource extends ModSource implements AutoCloseable {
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

        ModJar opened = openJar(jar);

        try {
            return new JarModSource(opened, ModManifestReader.read(opened), computeDigest(opened));
        } catch (ManifestException exception) {
            closeJar(opened);
            logProblems("MANIFEST", exception.getResult());

            throw ModException.create("The mod jar {0} has an invalid manifest.", jar);
        } catch (ModException | RuntimeException | Error exception) {
            closeJar(opened);

            throw exception;
        }
    }

    private static @NotNull ModJar openJar(@NotNull Path jar) throws ModException {
        try {
            return ModJar.open(jar);
        } catch (IOException exception) {
            throw ModException.create(exception, "The mod jar {0} cannot be read: {1}", jar, exception.getMessage());
        }
    }

    private static void closeJar(@NotNull ModJar jar) {
        IgnoreException.execute(
                jar::close
        );
    }

    private static void logProblems(@NotNull String prefix, @NotNull ValidationResult result) {
        for (ValidationProblem problem : result.getProblems()) {
            LOGGER.error("{0}: {1}", prefix, problem.describe());
        }
    }

    /**
     * Checks the classes of a mod and of every mod it requires, each with its own requirements. All problems are logged.
     *
     * @param mod    the resolved mod
     * @param access what mods may name
     * @param parent the class loader that provides the engine
     * @throws ModException if a mod uses what is not open to mods, or a jar cannot be read
     */
    private static void checkCode(@NotNull ResolvedMod mod, @NotNull ModAccess access, @NotNull ClassLoader parent) throws ModException {
        ModChecker checker = ModChecker.create(access, parent);
        List<ResolvedMod> mods = mod.collectRequired();
        List<String> refused = new ArrayList<>();

        mods.add(mod);

        for (ResolvedMod checked : mods) {
            ValidationResult result;

            try {
                result = checker.check(checked.getJar(), checked.collectRequired().stream().map(ResolvedMod::getJar).toList());
            } catch (IOException exception) {
                throw ModException.create(exception, "The mod jar {0} cannot be read: {1}", checked.getJar().getPath(), exception.getMessage());
            }

            if (!result.isValid()) {
                String modId = checked.getArchive().getManifest().getId();

                logProblems("CODE " + modId, result);
                refused.add(modId);
            }
        }

        if (!refused.isEmpty()) {
            throw ModException.create("These mods use what is not open to mods: {0}", String.join(", ", refused));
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

    private static byte @NotNull [] computeDigest(@NotNull ModJar jar) throws ModException {
        try {
            return ModContentDigestUtils.compute(jar);
        } catch (IOException exception) {
            throw ModException.create(exception, "The mod jar cannot be read for its identity: {0}", exception.getMessage());
        }
    }


    private final @NotNull ModJar jar;
    private final @NotNull ModArchive archive;
    private final byte @NotNull [] contentDigest;

    /**
     * Creates a {@link JarModSource} instance.
     *
     * @param jar           the opened mod jar
     * @param archive       its validated manifest
     * @param contentDigest the digest of its content
     */
    private JarModSource(@NotNull ModJar jar, @NotNull ModArchive archive, byte @NotNull [] contentDigest) {
        this.jar           = jar;
        this.archive       = archive;
        this.contentDigest = contentDigest;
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
     * Opens the class loaders of the mod's classes; the mod host closes the result when the run ends. No class of the mod is initialized.
     * <p>
     * Resolves the required mods in the install's mods folder, computes their identities, checks the classes of all of them and of the mod and
     * creates the class loaders.
     *
     * @param options the options of the mod host: the install with the mods a jar requires, and the parent class loader
     * @return the opened classes of the mod
     * @throws ModException if a required mod is missing or unusable, or a mod uses what is not open to mods
     */
    @Override
    @NotNull LoadedMod load(@NotNull ModHostOptions options) throws ModException {
        ClassLoader parent = options.getParentClassLoader();
        ModAccess access = ModAccess.read();
        ModLoader loader = new ModLoader(parent, access);
        List<IgnoreException.Callback> releases = new ArrayList<>();
        List<byte[]> requirementData = new ArrayList<>();

        try {
            ModManifest manifest = this.getManifest();
            Map<String, ModArchive> installed = manifest.getRequirements().isEmpty() ? Map.of()
                                                                                     : readInstalledMods(options.getInstall().getModsDirectory());
            List<ResolvedMod> required = this.resolveRequirements(manifest, installed, new HashMap<>(), new LinkedHashSet<>(), releases);
            ResolvedMod resolved = new ResolvedMod(this.jar, this.archive, required);

            for (ResolvedMod mod : resolved.collectRequired()) {
                requirementData.add(this.describeRequired(mod));
            }

            checkCode(resolved, access, parent);

            return new LoadedMod(loader.createClassLoader(resolved), requirementData, releases);
        } catch (ModException | RuntimeException | Error exception) {
            IgnoreException.execute(
                    releases.reversed().toArray(IgnoreException.Callback[]::new)
            );

            throw exception;
        }
    }

    /**
     * Creates the mod: the manifest's {@code entry}.
     *
     * @param classLoader the class loader of the mod's classes
     * @return the mod, not loaded yet
     * @throws ModException if the mod cannot be created
     */
    @Override
    @NotNull Mod createMod(@NotNull ClassLoader classLoader) throws ModException {
        return ModLoader.createEntry(Mod.class, this.getManifest().getEntry(), classLoader, this.getJar());
    }

    /**
     * Creates a tool of the mod: the class the tool's entry names.
     *
     * @param classLoader the class loader of the mod's classes
     * @param tool        the entry of the manifest's {@code tools}
     * @return the created tool
     * @throws ModException if the tool cannot be created
     */
    @Override
    @NotNull ModTool createTool(@NotNull ClassLoader classLoader, @NotNull ModToolEntry tool) throws ModException {
        return ModLoader.createEntry(ModTool.class, tool.getEntry(), classLoader, this.getJar());
    }

    /**
     * Opens the jars of the mods a manifest requires, in the order of its requirements, each with its own requirements; a mod required twice
     * is opened once.
     *
     * @param manifest  the manifest whose requirements are resolved
     * @param installed the installed mod jars by mod id
     * @param resolved  the mods opened so far by mod id
     * @param resolving the ids of the mods being resolved, for cycle detection
     * @param releases  receives what closes each opened jar
     * @return the required mods, in the order of the requirements
     * @throws ModException if a required mod is missing or unusable, or the requirements form a cycle
     */
    private @NotNull List<@NotNull ResolvedMod> resolveRequirements(@NotNull ModManifest manifest, @NotNull Map<String, ModArchive> installed,
                                                                    @NotNull Map<String, ResolvedMod> resolved, @NotNull Set<String> resolving,
                                                                    @NotNull List<IgnoreException.Callback> releases) throws ModException {
        List<ResolvedMod> requiredMods = new ArrayList<>(manifest.getRequirements().size());

        resolving.add(manifest.getId());

        for (ModRequirement requirement : manifest.getRequirements()) {
            String requiredId = requirement.getId();
            ResolvedMod known = resolved.get(requiredId);

            if (known != null) {
                requiredMods.add(known);

                continue;
            }

            if (resolving.contains(requiredId)) {
                throw ModException.create("The mods {0} require each other.", resolving);
            }

            ModArchive required = this.findRequired(manifest, requirement, installed);
            ModJar requiredJar = openJar(required.getPath());

            releases.add(requiredJar::close);

            List<ResolvedMod> below = this.resolveRequirements(required.getManifest(), installed, resolved, resolving, releases);
            ResolvedMod mod = new ResolvedMod(requiredJar, required, below);

            resolved.put(requiredId, mod);
            requiredMods.add(mod);
            LOGGER.info("REQUIRES: {0} {1} ({2})", requiredId, required.getManifest().getVersion(), required.getPath());
        }

        resolving.remove(manifest.getId());

        return requiredMods;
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
    private byte @NotNull [] describeRequired(@NotNull ResolvedMod required) throws ModException {
        byte[] contentDigest = computeDigest(required.getJar());
        ModIdentity identity = ModIdentity.create(EngineVersion.CURRENT, required.getArchive().getManifest(), contentDigest, List.of());
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        try (DataOutputStream output = new DataOutputStream(bytes)) {
            identity.write(output);
        } catch (IOException exception) {
            throw ModException.create(exception, "The identity of {0} cannot be written: {1}", required.getJar().getPath(), exception.getMessage());
        }

        return bytes.toByteArray();
    }

    /**
     * Computes the digest of the mod's content for the run's mod identity.
     *
     * @return the SHA-256 digest of the jar's content, computed before any class of the mod ran
     */
    @Override
    byte @NotNull [] computeContentDigest() {
        return this.contentDigest.clone();
    }

    /**
     * Closes the mod jar. Classes already read stay available, resources do not.
     *
     * @throws IOException if the file cannot be closed
     */
    @Override
    public void close() throws IOException {
        this.jar.close();
    }
}
