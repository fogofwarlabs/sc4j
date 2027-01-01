package org.fogofwarlabs.sc4j.check;

import org.fogofwarlabs.sc4j.manifest.ModJar;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.io.PrintStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Checks a mod jar from the command line, for the task {@code checkMod} of the mod plugin. Usage:
 * {@code <engine class path> <report file> <mod jar> [<required mod jar>...]}.
 */
public final class ModCheckMain {
    private static final @NotNull String USAGE = "Usage: <engine class path> <report file> <mod jar> [<required mod jar>...]";
    private static final int MINIMUM_ARGUMENTS = 3;

    private static final int SUCCESS_EXIT = 0;
    private static final int FAILURE_EXIT = 1;
    private static final int USAGE_EXIT = 2;

    /**
     * Runs the check and exits with its exit code.
     *
     * @param arguments the class path of the runtime, the report file, the mod jar and the jars of the mods it requires
     */
    public static void main(@NotNull String @NotNull [] arguments) {
        System.exit(run(arguments, System.err));
    }

    /**
     * Runs the check and writes the problems to the report, an empty one if there are none.
     *
     * @param arguments the class path of the runtime, the report file, the mod jar and the jars of the mods it requires
     * @param errors    the stream of the problems and failures
     * @return {@code 0} if the mod passes, {@code 1} if it does not or a file fails, {@code 2} if the command line is invalid
     */
    public static int run(@NotNull String @NotNull [] arguments, @NotNull PrintStream errors) {
        if (arguments.length < MINIMUM_ARGUMENTS) {
            errors.println(USAGE);

            return USAGE_EXIT;
        }

        try {
            Path report = Path.of(arguments[1]).toAbsolutePath();
            Path mod = Path.of(arguments[2]);
            List<Path> required = List.of(arguments).subList(MINIMUM_ARGUMENTS, arguments.length).stream().map(Path::of).toList();
            ValidationResult result = check(arguments[0], mod, required);

            Files.createDirectories(report.getParent());
            Files.writeString(report, result.describe(), StandardCharsets.UTF_8);

            if (!result.isValid()) {
                errors.println(result.describe());
            }

            return result.isValid() ? SUCCESS_EXIT : FAILURE_EXIT;
        } catch (InvalidPathException exception) {
            errors.println(exception.getMessage());

            return USAGE_EXIT;
        } catch (IOException exception) {
            errors.println("The mod check failed: " + exception);

            return FAILURE_EXIT;
        }
    }

    private static @NotNull ValidationResult check(@NotNull String classPath, @NotNull Path mod, @NotNull List<@NotNull Path> required) throws IOException {
        List<URL> engineJars = new ArrayList<>();
        List<ModJar> requiredJars = new ArrayList<>();

        for (String jar : classPath.split(File.pathSeparator)) {
            engineJars.add(Path.of(jar).toUri().toURL());
        }

        try (URLClassLoader engine = new URLClassLoader(engineJars.toArray(URL[]::new), null);
             ModJar modJar = ModJar.open(mod)) {
            for (Path jar : required) {
                requiredJars.add(ModJar.open(jar));
            }

            return ModChecker.create(ModAccess.read(), engine).check(modJar, requiredJars);
        } finally {
            for (ModJar jar : requiredJars) {
                jar.close();
            }
        }
    }


    private ModCheckMain() {
    }
}
