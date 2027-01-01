package org.fogofwarlabs.sc4j.launcher.catalog;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.check.ModAccess;
import org.fogofwarlabs.sc4j.check.ModChecker;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.manifest.ModJar;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Checks the code of the mods of an install against the runtime of the same install, without starting it. The check only tells the user
 * early: the runtime repeats it before it loads a mod.
 * <p>
 * The result of a jar is kept until the jar or a jar it requires changes. No file stays open after a check, so that every jar can be
 * replaced while the launcher runs.
 */
public final class ModCodeChecker {
    private static final @NotNull String LIBRARY_FOLDER = "lib";
    private static final @NotNull String JAR_PATTERN = "*.jar";

    /**
     * Holds the result of one jar with the state of the files it was read from.
     */
    private static final class CheckedJar {
        private final @NotNull List<@NotNull Object> state;
        private final @NotNull ValidationResult result;

        private CheckedJar(@NotNull List<@NotNull Object> state, @NotNull ValidationResult result) {
            this.state  = state;
            this.result = result;
        }
    }


    private final @NotNull InstallLayout install;
    private final @NotNull Map<@NotNull Path, @NotNull CheckedJar> checkedJars;

    /**
     * Creates a {@link ModCodeChecker} instance.
     *
     * @param install the install whose runtime the mods run on
     */
    public ModCodeChecker(@NotNull InstallLayout install) {
        this.install     = install;
        this.checkedJars = new HashMap<>();
    }

    /**
     * Checks a mod jar. Any thread may call it; it takes a fraction of a second for each jar that was not checked yet. An install without the
     * jars of a runtime has nothing to check against, so every jar passes.
     *
     * @param jar      the mod jar
     * @param required the installed jars of the mods it requires, directly and indirectly, in the order the runtime searches them
     * @return the result, valid if the mod may start
     * @throws IOException if a jar or the runtime of the install cannot be read
     */
    public synchronized @NotNull ValidationResult check(@NotNull Path jar, @NotNull List<@NotNull Path> required) throws IOException {
        List<Path> files = new ArrayList<>(List.of(jar));
        List<Object> state = new ArrayList<>();

        files.addAll(required);

        for (Path file : files) {
            Collections.addAll(state, file, Files.size(file), Files.getLastModifiedTime(file));
        }

        CheckedJar known = this.checkedJars.get(jar);

        if (known != null && known.state.equals(state)) {
            return known.result;
        }

        ValidationResult result = this.checkFiles(files);

        this.checkedJars.put(jar, new CheckedJar(state, result));

        return result;
    }

    private @NotNull ValidationResult checkFiles(@NotNull List<@NotNull Path> files) throws IOException {
        List<URL> libraries = this.listLibraries();

        if (libraries.isEmpty()) {
            return new ValidationResult.Builder().build();
        }

        List<ModJar> opened = new ArrayList<>(files.size());

        // The class loader is only a source of class files. It has no parent, so the launcher's own classes are not found.
        try (URLClassLoader engine = new URLClassLoader(libraries.toArray(URL[]::new), null)) {
            for (Path file : files) {
                opened.add(ModJar.open(file));
            }

            return ModChecker.create(ModAccess.read(), engine).check(opened.getFirst(), opened.subList(1, opened.size()));
        } catch (UncheckedIOException exception) {
            throw exception.getCause();
        } finally {
            opened.forEach(file -> IgnoreException.execute(file::close));
        }
    }

    private @NotNull List<@NotNull URL> listLibraries() throws IOException {
        Path folder = this.install.getRuntimeDirectory().resolve(LIBRARY_FOLDER);
        List<URL> libraries = new ArrayList<>();

        if (!Files.isDirectory(folder)) {
            return libraries;
        }

        try (DirectoryStream<Path> jars = Files.newDirectoryStream(folder, JAR_PATTERN)) {
            for (Path library : jars) {
                libraries.add(library.toUri().toURL());
            }
        }

        return libraries;
    }
}
