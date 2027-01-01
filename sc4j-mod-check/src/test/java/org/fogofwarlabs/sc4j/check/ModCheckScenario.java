package org.fogofwarlabs.sc4j.check;

import org.fogofwarlabs.sc4j.manifest.ModJar;
import org.fogofwarlabs.sc4j.manifest.test.TestJarUtils;
import org.fogofwarlabs.sc4j.manifest.test.TestSourceUtils;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Compiles engine, required and checked classes from sources and checks them. The engine is the class path of the tests and a jar of the
 * engine classes that a test adds.
 */
final class ModCheckScenario implements AutoCloseable {
    private final @NotNull Path directory;
    private final @NotNull List<@NotNull Path> classPath;
    private final @NotNull List<@NotNull Path> required;

    private @NotNull URLClassLoader engine;
    private int count;

    /**
     * Creates a {@link ModCheckScenario} instance.
     *
     * @param directory an empty folder for the sources, classes and jars
     */
    ModCheckScenario(@NotNull Path directory) {
        this.directory = directory;
        this.classPath = new ArrayList<>();
        this.required  = new ArrayList<>();

        this.engine = new URLClassLoader(new URL[0], ModCheckScenario.class.getClassLoader());
        this.count  = 0;
    }

    /**
     * Adds classes to the engine.
     *
     * @param sources the source text by qualified class name
     * @throws IOException if a file cannot be written
     */
    void addEngine(@NotNull Map<@NotNull String, @NotNull String> sources) throws IOException {
        Path jar = this.writeJar(this.compile(sources));

        this.engine = new URLClassLoader(new URL[]{jar.toUri().toURL()}, this.engine);
        this.classPath.add(jar);
    }

    /**
     * Adds a mod that the checked mods require.
     *
     * @param sources the source text by qualified class name
     * @throws IOException if a file cannot be written
     */
    void addRequired(@NotNull Map<@NotNull String, @NotNull String> sources) throws IOException {
        this.addRequiredJar(this.compile(sources));
    }

    /**
     * Adds a mod that the checked mods require.
     *
     * @param entries the contents of its jar by entry name
     * @throws IOException if the jar cannot be written
     */
    void addRequiredJar(@NotNull Map<@NotNull String, byte @NotNull []> entries) throws IOException {
        Path jar = this.writeJar(entries);

        this.classPath.add(jar);
        this.required.add(jar);
    }

    /**
     * Compiles classes against the engine and the required mods.
     *
     * @param sources the source text by qualified class name
     * @return the class files by jar entry name
     * @throws IOException if a file cannot be written
     */
    @NotNull Map<@NotNull String, byte @NotNull []> compile(@NotNull Map<@NotNull String, @NotNull String> sources) throws IOException {
        this.count++;

        List<Path> path = new ArrayList<>(this.classPath);

        for (String entry : System.getProperty("java.class.path").split(System.getProperty("path.separator"))) {
            path.add(Path.of(entry));
        }

        return TestSourceUtils.compile(this.directory.resolve("compiled-" + this.count), sources, path.toArray(Path[]::new));
    }

    /**
     * Compiles and checks a mod.
     *
     * @param sources the source text by qualified class name
     * @return the result
     * @throws IOException if a file cannot be read or written
     */
    @NotNull ValidationResult check(@NotNull Map<@NotNull String, @NotNull String> sources) throws IOException {
        return this.checkJar(this.compile(sources));
    }

    /**
     * Checks a mod.
     *
     * @param entries the contents of its jar by entry name
     * @return the result
     * @throws IOException if a file cannot be read or written
     */
    @NotNull ValidationResult checkJar(@NotNull Map<@NotNull String, byte @NotNull []> entries) throws IOException {
        List<ModJar> requiredJars = new ArrayList<>();

        try (ModJar mod = ModJar.open(this.writeJar(entries))) {
            for (Path jar : this.required) {
                requiredJars.add(ModJar.open(jar));
            }

            return ModChecker.create(ModAccess.read(), this.engine).check(mod, requiredJars);
        } finally {
            for (ModJar jar : requiredJars) {
                jar.close();
            }
        }
    }

    /**
     * Writes a jar.
     *
     * @param entries the contents by entry name
     * @return the jar
     * @throws IOException if the jar cannot be written
     */
    @NotNull Path writeJar(@NotNull Map<@NotNull String, byte @NotNull []> entries) throws IOException {
        this.count++;

        Path jar = Files.createDirectories(this.directory).resolve("jar-" + this.count + ".jar");

        TestJarUtils.write(jar, entries);

        return jar;
    }

    /**
     * @return a class table over the engine
     */
    @NotNull ClassTable createTable() {
        return new ClassTable(this.engine);
    }

    @Override
    public void close() throws IOException {
        URLClassLoader loader = this.engine;

        while (loader != null) {
            loader.close();
            loader = loader.getParent() instanceof URLClassLoader parent ? parent : null;
        }
    }
}
