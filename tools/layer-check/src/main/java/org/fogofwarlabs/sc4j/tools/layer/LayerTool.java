package org.fogofwarlabs.sc4j.tools.layer;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Checks that the packages of a module import only their own and lower layers:
 * {@snippet lang = "text":
 * --layers <file> --known <file> --sources <folder>...
 *}
 * It fails with every import of a higher layer that the known file does not list, every listed import that is gone and every package without a
 * layer.
 * <p>
 * The layers file holds one layer per line from the lowest up, its name, a colon and its packages below {@value #ROOT_PACKAGE}. The known file
 * holds one import per line, {@code importer > imported}. Both may hold comment lines that start with {@code #}.
 */
public final class LayerTool {
    private static final @NotNull String ROOT_PACKAGE = "org.fogofwarlabs.sc4j.engine.";
    private static final @NotNull String SEPARATOR = " > ";
    private static final @NotNull String COMMENT_PREFIX = "#";
    private static final @NotNull String JAVA_SUFFIX = ".java";
    private static final @NotNull String PACKAGE_FILE = "package-info.java";
    private static final @NotNull Pattern IMPORT_PATTERN = Pattern.compile("^import (?:static )?" + Pattern.quote(ROOT_PACKAGE) +
                                                                           "((?:[a-z][a-z0-9]*\\.)*)([A-Z]\\w*|\\*)", Pattern.MULTILINE);
    private static final @NotNull String LAYERS_OPTION = "--layers";
    private static final @NotNull String KNOWN_OPTION = "--known";
    private static final @NotNull String SOURCES_OPTION = "--sources";
    private static final int SUCCESS_EXIT = 0;
    private static final int FAILURE_EXIT = 1;
    private static final int USAGE_EXIT = 2;
    /**
     * The place of the first source folder in the command line.
     */
    private static final int FIRST_SOURCE = 5;

    /**
     * Runs the check and exits with its exit code.
     *
     * @param arguments the options
     */
    public static void main(@NotNull String @NotNull [] arguments) {
        System.exit(run(arguments, System.out, System.err));
    }

    /**
     * Runs the check.
     *
     * @param arguments the options
     * @param output    the stream of the message of a passed check
     * @param errors    the stream of the failure messages
     * @return {@code 0} if the check passed, {@code 1} if it failed, {@code 2} if the command line is invalid or a file cannot be read
     */
    public static int run(@NotNull String @NotNull [] arguments, @NotNull PrintStream output, @NotNull PrintStream errors) {
        try {
            if (arguments.length <= FIRST_SOURCE || !arguments[0].equals(LAYERS_OPTION) || !arguments[2].equals(KNOWN_OPTION) ||
                !arguments[4].equals(SOURCES_OPTION)) {
                throw Exceptions.newIllegalArgumentException("Usage: --layers <file> --known <file> --sources <folder>...");
            }

            Map<String, Integer> layers = readLayers(Path.of(arguments[1]));
            List<Path> sources = Stream.of(arguments).skip(FIRST_SOURCE).map(Path::of).toList();
            SortedSet<String> found = new TreeSet<>();
            SortedSet<String> withoutLayer = new TreeSet<>();

            for (Path source : sources) {
                readImports(source.resolve(ROOT_PACKAGE.replace('.', '/')), layers, found, withoutLayer);
            }

            withoutLayer.forEach(name -> errors.println("The package has no layer: " + name));

            int exitCode = compare(found, Path.of(arguments[3]), output, errors);

            return withoutLayer.isEmpty() ? exitCode : FAILURE_EXIT;
        } catch (IllegalArgumentException | IOException exception) {
            errors.println(exception.getMessage());

            return USAGE_EXIT;
        }
    }

    private static int compare(@NotNull SortedSet<@NotNull String> found, @NotNull Path knownFile, @NotNull PrintStream output,
                               @NotNull PrintStream errors) throws IOException {
        SortedSet<String> known = readKnown(knownFile);
        SortedSet<String> added = new TreeSet<>(found);
        SortedSet<String> gone = new TreeSet<>(known);

        added.removeAll(known);
        gone.removeAll(found);

        added.forEach(line -> errors.println("New import of a higher layer: " + line));
        gone.forEach(line -> errors.println("Gone from the sources, remove it from " + knownFile.getFileName() + ": " + line));

        if (!added.isEmpty() || !gone.isEmpty()) {
            return FAILURE_EXIT;
        }

        output.println("Imports of a higher layer that are known and left: " + found.size());

        return SUCCESS_EXIT;
    }

    private static @NotNull Map<@NotNull String, @NotNull Integer> readLayers(@NotNull Path file) throws IOException {
        Map<String, Integer> layers = new HashMap<>();
        int layer = 0;

        for (String line : Files.readAllLines(file)) {
            int colon = line.indexOf(':');

            if (line.isBlank() || line.startsWith(COMMENT_PREFIX)) {
                continue;
            }

            if (colon < 0) {
                throw Exceptions.newIllegalArgumentException("A layer needs a name, a colon and its packages: {0}", line);
            }

            for (String name : line.substring(colon + 1).trim().split("\\s+")) {
                if (layers.put(name, layer) != null) {
                    throw Exceptions.newIllegalArgumentException("The package {0} is listed twice.", name);
                }
            }

            layer++;
        }

        return layers;
    }

    private static @NotNull SortedSet<@NotNull String> readKnown(@NotNull Path file) throws IOException {
        SortedSet<String> known = new TreeSet<>();

        for (String line : Files.readAllLines(file)) {
            if (!line.isBlank() && !line.startsWith(COMMENT_PREFIX)) {
                known.add(line.strip());
            }
        }

        return known;
    }

    /**
     * Reads the imports of a source folder.
     *
     * @param root         the folder of the package {@value #ROOT_PACKAGE}
     * @param layers       the layer of each package
     * @param found        receives the imports of a higher layer
     * @param withoutLayer receives the packages without a layer
     * @throws IOException if a file cannot be read
     */
    private static void readImports(@NotNull Path root, @NotNull Map<@NotNull String, @NotNull Integer> layers, @NotNull SortedSet<@NotNull String> found,
                                    @NotNull SortedSet<@NotNull String> withoutLayer) throws IOException {
        List<Path> files;

        try (Stream<Path> walked = Files.walk(root)) {
            files = walked.filter(path -> path.toString().endsWith(JAVA_SUFFIX) && !path.endsWith(PACKAGE_FILE)).sorted().toList();
        }

        for (Path file : files) {
            String name = root.relativize(file).toString().replace(file.getFileSystem().getSeparator(), ".");
            String importer = name.substring(0, name.length() - JAVA_SUFFIX.length());
            String importerPackage = importer.substring(0, Math.max(0, importer.lastIndexOf('.')));
            Integer layer = layers.get(importerPackage);

            if (layer == null) {
                withoutLayer.add(importerPackage);

                continue;
            }

            Matcher imports = IMPORT_PATTERN.matcher(Files.readString(file));

            while (imports.find()) {
                String importedPackage = imports.group(1).substring(0, Math.max(0, imports.group(1).length() - 1));

                // A package without a layer belongs to another module, which cannot depend on this one.
                if (layers.getOrDefault(importedPackage, layer) > layer) {
                    found.add(importer + SEPARATOR + importedPackage + "." + imports.group(2));
                }
            }
        }
    }


    private LayerTool() {
    }
}
