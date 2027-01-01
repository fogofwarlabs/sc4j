package org.fogofwarlabs.sc4j.tools.api;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.check.ClassTable;
import org.fogofwarlabs.sc4j.check.ModAccess;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Checks for the engine's own build that nothing is left open to mods without a decision ({@link OutsideScan}): every member mods can call that
 * reaches outside is marked, no open member hides a refused type and no closed object is handed out that a cast opens:
 * {@snippet lang = "text":
 * <module jar>... -- <library jar>...
 *}
 * The Gradle task {@code checkOutside} runs it over the jars of all modules of the runtime.
 */
public final class OutsideTool {
    private static final @NotNull String HARMLESS_RESOURCE = "harmless-jdk.txt";
    private static final @NotNull String COMMENT_PREFIX = "#";
    private static final @NotNull String SEPARATOR = "--";
    private static final @NotNull String CLASS_SUFFIX = ".class";
    private static final @NotNull String INFO_SUFFIX = "-info.class";
    private static final int SUCCESS_EXIT = 0;
    private static final int FAILURE_EXIT = 1;
    private static final int USAGE_EXIT = 2;

    /**
     * Runs the check and exits with its exit code.
     *
     * @param arguments the jars of the engine modules, {@code --} and the library jars
     */
    public static void main(@NotNull String @NotNull [] arguments) {
        System.exit(run(arguments, System.out, System.err));
    }

    /**
     * Runs the check.
     *
     * @param arguments the jars of the engine modules, {@code --} and the library jars
     * @param output    the stream of the message of a passed check
     * @param errors    the stream of the failure messages
     * @return {@code 0} if the check passed, {@code 1} if it found a problem or a jar cannot be read, {@code 2} if the command line is invalid
     */
    public static int run(@NotNull String @NotNull [] arguments, @NotNull PrintStream output, @NotNull PrintStream errors) {
        try {
            int separator = List.of(arguments).indexOf(SEPARATOR);

            if (separator < 1) {
                throw Exceptions.newIllegalArgumentException("Usage: <module jar>... -- <library jar>...");
            }

            List<Path> modules = Arrays.stream(arguments, 0, separator).map(Path::of).toList();
            List<Path> libraries = Arrays.stream(arguments, separator + 1, arguments.length).map(Path::of).toList();

            return check(modules, libraries, output, errors);
        } catch (IllegalArgumentException exception) {
            errors.println(exception.getMessage());

            return USAGE_EXIT;
        } catch (IOException exception) {
            errors.println("The check failed: " + exception.getMessage());

            return FAILURE_EXIT;
        }
    }

    private static int check(@NotNull List<@NotNull Path> modules, @NotNull List<@NotNull Path> libraries, @NotNull PrintStream output,
                             @NotNull PrintStream errors) throws IOException {
        Map<String, ClassModel> classes = new TreeMap<>();
        List<URL> classPath = new ArrayList<>();

        for (Path module : modules) {
            readClasses(module, classes);
            classPath.add(module.toUri().toURL());
        }

        for (Path library : libraries) {
            classPath.add(library.toUri().toURL());
        }

        try (URLClassLoader engine = new URLClassLoader(classPath.toArray(URL[]::new), null)) {
            OutsideScan scan = new OutsideScan(ModAccess.read(), new ClassTable(engine), readHarmless(), classes);
            List<String> undecided = scan.findUndecided();
            List<String> hidden = scan.findHiddenTypes();
            List<String> casts = scan.findCasts();
            String summary = Exceptions.format("{0} classes: {1} undecided, {2} hidden types, {3} casts", classes.size(), undecided.size(), hidden.size(),
                                               casts.size());

            undecided.forEach(problem -> errors.println("undecided: " + problem));
            hidden.forEach(problem -> errors.println("hidden: " + problem));
            casts.forEach(problem -> errors.println("cast: " + problem));

            if (undecided.isEmpty() && hidden.isEmpty() && casts.isEmpty()) {
                output.println(summary);

                return SUCCESS_EXIT;
            }

            errors.println(summary);

            return FAILURE_EXIT;
        }
    }

    private static void readClasses(@NotNull Path jar, @NotNull Map<@NotNull String, @NotNull ClassModel> classes) throws IOException {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            for (ZipEntry entry : Collections.list(zip.entries())) {
                if (!entry.getName().endsWith(CLASS_SUFFIX) || entry.getName().endsWith(INFO_SUFFIX)) {
                    continue;
                }

                try (InputStream input = zip.getInputStream(entry)) {
                    ClassModel model = ClassFile.of().parse(input.readAllBytes());

                    classes.putIfAbsent(model.thisClass().asInternalName(), model);
                }
            }
        }
    }

    private static @NotNull Set<@NotNull String> readHarmless() throws IOException {
        Set<String> names = new HashSet<>();

        try (InputStream input = OutsideTool.class.getResourceAsStream(HARMLESS_RESOURCE)) {
            if (input == null) {
                throw Exceptions.newIllegalStateException("The resource {0} is missing.", HARMLESS_RESOURCE);
            }

            for (String line : new String(input.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
                if (!line.isBlank() && !line.startsWith(COMMENT_PREFIX)) {
                    names.add(line.strip().replace('.', '/'));
                }
            }
        }

        return names;
    }


    private OutsideTool() {
    }
}
