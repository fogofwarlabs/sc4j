package org.fogofwarlabs.sc4j.launcher.catalog;

import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.ModLayout;
import org.fogofwarlabs.sc4j.install.records.InstallationRecords;
import org.fogofwarlabs.sc4j.manifest.*;
import org.fogofwarlabs.sc4j.manifest.settings.SettingsSchema;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValueStore;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesFile;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationProblem;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Lists the mod jars of an install ({@code <install>/mods/*.jar}) with their status.
 * <p>
 * {@link #scan} reads each jar with {@link ModManifestReader} only: its manifest and the images the manifest names. {@link #checkCode} adds the
 * check of the code ({@link ModCodeChecker}), which reads every class file. No class of a mod is loaded and no mod code runs.
 * <p>
 * A jar is an {@link ModStatus#ERROR} if its manifest is broken or invalid, its images are missing, its engine version is not supported,
 * another jar declares its id, a mod it requires ({@link ModManifest#getRequirements()}) is not installed, installed in more than one jar or
 * installed in a version that does not satisfy the requirement ({@link RequirementIssue}), or its checked code uses what is not open to mods
 * ({@link CodeIssue}). A mod without these issues is a {@link ModStatus#WARNING} if its saved settings
 * ({@code userdata/mods/<modId>/settings.json} and the shared {@code userdata/shared-settings.json}) are unreadable, or if its pre-run
 * settings ({@link ModManifest#getLauncherSettings()}) are missing or fail their checks for the display language
 * ({@link SettingsSchema#withLocale}). Every other mod is {@link ModStatus#READY}.
 * <p>
 * An empty directory setting that declares {@code detect} is filled from the computer's records, and the directory found is saved
 * ({@link SettingValueStore#resolve}).
 */
public final class ModCatalog {
    private static final @NotNull String JAR_PATTERN = "*.jar";
    private static final int MINIMUM_CONFLICTING_JARS = 2;

    /**
     * Holds the result of scanning one jar before the entries are created.
     */
    private static final class JarScan {
        private final @NotNull Path jar;
        private final @Nullable ModArchive archive;
        private final @NotNull List<@NotNull ModIssue> issues;

        /**
         * Creates a {@link JarScan} instance.
         *
         * @param jar     the mod jar
         * @param archive the archive read from the jar, or {@code null} if it is broken
         * @param issues  the issues found so far
         */
        private JarScan(@NotNull Path jar, @Nullable ModArchive archive, @NotNull List<@NotNull ModIssue> issues) {
            this.jar     = jar;
            this.archive = archive;
            this.issues  = issues;
        }

        private @NotNull String getJarName() {
            Path fileName = this.jar.getFileName();

            return fileName == null ? this.jar.toString() : fileName.toString();
        }
    }

    /**
     * Scans the mod jars of an install.
     *
     * @param install the install
     * @param records the computer's installation records, which fill an empty directory setting that declares {@code detect}
     * @param locale  the launcher's display language, from which a locale choice setting takes its default ({@link SettingsSchema#withLocale})
     * @return the created {@link ModCatalog} instance, empty if {@code mods/} does not exist
     * @throws IOException if the folder {@code mods/} exists but cannot be listed
     */
    public static @NotNull ModCatalog scan(@NotNull InstallLayout install, @NotNull InstallationRecords records, @NotNull Locale locale) throws IOException {
        Path modsDirectory = install.getModsDirectory();

        if (!Files.isDirectory(modsDirectory)) {
            return createEmpty(modsDirectory);
        }

        List<JarScan> scans = new ArrayList<>();

        for (Path jar : listJars(modsDirectory)) {
            scans.add(readJar(jar));
        }

        addIdConflicts(scans);
        addRequirementIssues(scans);

        List<ModEntry> entries = new ArrayList<>(scans.size());

        for (JarScan scan : scans) {
            if (scan.archive != null && scan.issues.isEmpty()) {
                addSettingsIssues(install, records, locale, scan.archive.getManifest(), scan.issues);
            }

            entries.add(new ModEntry(scan.jar, scan.archive, scan.issues));
        }

        return new ModCatalog(modsDirectory, entries);
    }

    /**
     * Creates the store of a mod's settings values in an install: the mod's settings value file ({@link ModLayout#getSettingsFile()}) and the
     * install's shared settings value file ({@link InstallLayout#getSharedSettingsFile()}).
     *
     * @param install  the install
     * @param manifest the mod's manifest
     * @return the created {@link SettingValueStore} instance
     */
    public static @NotNull SettingValueStore createSettingValueStore(@NotNull InstallLayout install, @NotNull ModManifest manifest) {
        ModLayout layout = install.getModLayout(manifest.getId());

        return new SettingValueStore(manifest.getRunSettings(), new SettingValuesFile(layout.getSettingsFile()),
                                     new SettingValuesFile(install.getSharedSettingsFile()));
    }

    /**
     * Creates a {@link ModCatalog} instance without mods, for a folder that could not be scanned.
     *
     * @param modsDirectory the folder {@code <install>/mods}
     * @return the created {@link ModCatalog} instance
     */
    public static @NotNull ModCatalog createEmpty(@NotNull Path modsDirectory) {
        return new ModCatalog(modsDirectory, List.of());
    }

    private static @NotNull List<@NotNull Path> listJars(@NotNull Path modsDirectory) throws IOException {
        List<Path> jars = new ArrayList<>();

        try (DirectoryStream<Path> stream = Files.newDirectoryStream(modsDirectory, JAR_PATTERN)) {
            for (Path jar : stream) {
                if (Files.isRegularFile(jar)) {
                    jars.add(jar);
                }
            }
        }

        jars.sort(Comparator.comparing((Path jar) -> String.valueOf(jar.getFileName()).toLowerCase(Locale.ROOT))
                            .thenComparing(jar -> String.valueOf(jar.getFileName())));

        return jars;
    }

    private static @NotNull JarScan readJar(@NotNull Path jar) {
        List<ModIssue> issues = new ArrayList<>();
        ModArchive archive;

        try {
            archive = ModManifestReader.read(jar);
        } catch (ManifestException exception) {
            for (ValidationProblem problem : exception.getResult().getProblems()) {
                issues.add(new ManifestIssue(problem));
            }

            return new JarScan(jar, null, issues);
        }

        for (ValidationProblem problem : archive.getManifest().checkEngine(EngineVersion.CURRENT).getProblems()) {
            issues.add(new ManifestIssue(problem));
        }

        return new JarScan(jar, archive, issues);
    }

    private static void addIdConflicts(@NotNull List<@NotNull JarScan> scans) {
        Map<String, List<JarScan>> scansById = new LinkedHashMap<>();

        for (JarScan scan : scans) {
            if (scan.archive != null) {
                scansById.computeIfAbsent(scan.archive.getManifest().getId(), id -> new ArrayList<>()).add(scan);
            }
        }

        for (Map.Entry<String, List<JarScan>> group : scansById.entrySet()) {
            if (group.getValue().size() < MINIMUM_CONFLICTING_JARS) {
                continue;
            }

            for (JarScan scan : group.getValue()) {
                List<String> otherJarNames = new ArrayList<>();

                for (JarScan other : group.getValue()) {
                    if (other != scan) {
                        otherJarNames.add(other.getJarName());
                    }
                }

                scan.issues.add(new IdConflictIssue(group.getKey(), scan.getJarName(), otherJarNames));
            }
        }
    }

    private static void addRequirementIssues(@NotNull List<@NotNull JarScan> scans) {
        Map<String, List<ModManifest>> manifestsById = new HashMap<>();

        for (JarScan scan : scans) {
            if (scan.archive != null) {
                ModManifest manifest = scan.archive.getManifest();

                manifestsById.computeIfAbsent(manifest.getId(), id -> new ArrayList<>()).add(manifest);
            }
        }

        for (JarScan scan : scans) {
            if (scan.archive == null) {
                continue;
            }

            for (ModRequirement requirement : scan.archive.getManifest().getRequirements()) {
                List<ModManifest> installed = manifestsById.getOrDefault(requirement.getId(), List.of());

                if (installed.isEmpty()) {
                    scan.issues.add(new RequirementIssue(requirement, RequirementIssue.Reason.MISSING, null));
                } else if (installed.size() > 1) {
                    scan.issues.add(new RequirementIssue(requirement, RequirementIssue.Reason.DUPLICATE, null));
                } else if (!requirement.isSatisfiedBy(installed.getFirst().getVersion())) {
                    scan.issues.add(new RequirementIssue(requirement, RequirementIssue.Reason.VERSION, installed.getFirst().getVersion()));
                }
            }
        }
    }

    private static void addSettingsIssues(@NotNull InstallLayout install, @NotNull InstallationRecords records, @NotNull Locale locale,
                                          @NotNull ModManifest manifest, @NotNull List<@NotNull ModIssue> issues) {
        SettingValueStore store = createSettingValueStore(install, manifest);
        SettingsSchema schema = manifest.getLauncherSettings().withLocale(locale).withPlaceChecks();
        Map<String, Object> savedValues;

        try {
            savedValues = store.resolve(records);
        } catch (SettingValuesException exception) {
            for (ValidationProblem problem : exception.getResult().getProblems()) {
                issues.add(new SettingsIssue(problem, null));
            }

            return;
        } catch (IOException exception) {
            ValidationProblem problem = new ValidationProblem(ProblemCode.VALUES_SYNTAX, store.getModFile().getPath().toString(),
                                                              String.valueOf(exception.getMessage()), null);

            issues.add(new SettingsIssue(problem, null));

            return;
        }

        ValidationResult result = schema.validate(savedValues);

        for (ValidationProblem problem : result.getProblems()) {
            issues.add(new SettingsIssue(problem, schema.findDefinition(problem.getSubject())));
        }
    }


    private final @NotNull Path modsDirectory;
    private final @NotNull List<@NotNull ModEntry> entries;

    /**
     * Creates a {@link ModCatalog} instance.
     *
     * @param modsDirectory the scanned folder
     * @param entries       the entries in list order
     */
    private ModCatalog(@NotNull Path modsDirectory, @NotNull List<@NotNull ModEntry> entries) {
        this.modsDirectory = modsDirectory;
        this.entries       = List.copyOf(entries);
    }

    /**
     * @return the scanned folder {@code <install>/mods}
     */
    public @NotNull Path getModsDirectory() {
        return this.modsDirectory;
    }

    /**
     * @return the entries, ordered by jar file name
     */
    public @NotNull List<@NotNull ModEntry> getEntries() {
        return this.entries;
    }

    /**
     * Finds the entry of a jar.
     *
     * @param jarName the jar file name, such as {@code my-mod.jar}
     * @return the entry, or {@code null} if no listed jar has that name
     */
    public @Nullable ModEntry findByJarName(@NotNull String jarName) {
        for (ModEntry entry : this.entries) {
            if (entry.getJarName().equals(jarName)) {
                return entry;
            }
        }

        return null;
    }

    /**
     * Checks a jar that is to join {@code mods/} like {@link #scan} checks the listed jars: an unreadable jar, a broken or invalid manifest, a
     * missing image, an unsupported engine version, an id declared by a listed jar other than the replaced one and code that is not open to
     * mods are errors. Saved settings are not checked.
     * <p>
     * An {@link ModStatus#ERROR} entry must not join {@code mods/}.
     *
     * @param jar             the jar to check
     * @param replacedJarName the file name of the listed jar the checked jar replaces, or {@code null} if it is added
     * @param checker         the checker of the install
     * @return the entry of the checked jar with the issues found
     */
    public @NotNull ModEntry checkNewJar(@NotNull Path jar, @Nullable String replacedJarName, @NotNull ModCodeChecker checker) {
        JarScan scan = readJar(jar);

        if (scan.archive != null) {
            String id = scan.archive.getManifest().getId();
            List<String> otherJarNames = new ArrayList<>();

            for (ModEntry entry : this.entries) {
                ModManifest manifest = entry.findManifest();

                if (manifest != null && manifest.getId().equals(id) && !entry.getJarName().equals(replacedJarName)) {
                    otherJarNames.add(entry.getJarName());
                }
            }

            if (!otherJarNames.isEmpty()) {
                scan.issues.add(new IdConflictIssue(id, scan.getJarName(), otherJarNames));
            }

            if (scan.issues.isEmpty()) {
                this.addCodeIssue(checker, jar, scan.archive.getManifest(), scan.issues);
            }
        }

        return new ModEntry(scan.jar, scan.archive, scan.issues);
    }

    /**
     * Checks the code of the listed mods whose jars and requirements have no issue. It reads every class of a new jar, so the launcher window
     * calls it on a background thread.
     *
     * @param checker the checker of the install
     * @return the catalog with a {@link CodeIssue} for each mod that did not pass, or this catalog if every mod passed
     */
    public @NotNull ModCatalog checkCode(@NotNull ModCodeChecker checker) {
        List<ModEntry> checked = new ArrayList<>(this.entries.size());
        boolean passed = true;

        for (ModEntry entry : this.entries) {
            if (entry.findManifest() == null || entry.getStatus() == ModStatus.ERROR) {
                checked.add(entry);

                continue;
            }

            List<ModIssue> issues = new ArrayList<>(entry.getIssues());

            this.addCodeIssue(checker, entry.getJar(), entry.findManifest(), issues);

            if (issues.size() == entry.getIssues().size()) {
                checked.add(entry);

                continue;
            }

            checked.add(new ModEntry(entry.getJar(), entry.findArchive(), issues));

            passed = false;
        }

        return passed ? this : new ModCatalog(this.modsDirectory, checked);
    }

    private void addCodeIssue(@NotNull ModCodeChecker checker, @NotNull Path jar, @NotNull ModManifest manifest,
                              @NotNull List<@NotNull ModIssue> issues) {
        List<Path> required = new ArrayList<>();

        this.addRequired(manifest, required, new HashSet<>(Set.of(manifest.getId())));

        try {
            ValidationResult result = checker.check(jar, required);

            if (!result.isValid()) {
                issues.add(new CodeIssue(result));
            }
        } catch (IOException exception) {
            issues.add(new ManifestIssue(new ValidationProblem(ProblemCode.ARCHIVE_UNREADABLE, jar.toString(), String.valueOf(exception.getMessage()),
                                                               null)));
        }
    }

    /**
     * Collects the jars of the mods a manifest requires as the runtime searches them: the requirements of a mod before the mod.
     */
    private void addRequired(@NotNull ModManifest manifest, @NotNull List<@NotNull Path> required, @NotNull Set<@NotNull String> visited) {
        for (ModRequirement requirement : manifest.getRequirements()) {
            for (ModEntry entry : this.entries) {
                ModManifest installed = entry.findManifest();

                if (installed != null && installed.getId().equals(requirement.getId()) && visited.add(installed.getId())) {
                    this.addRequired(installed, required, visited);
                    required.add(entry.getJar());
                }
            }
        }
    }

    /**
     * Counts the entries with a status.
     *
     * @param status the status
     * @return the number of entries with the status
     */
    public int countStatus(@NotNull ModStatus status) {
        int count = 0;

        for (ModEntry entry : this.entries) {
            if (entry.getStatus() == status) {
                count++;
            }
        }

        return count;
    }
}
