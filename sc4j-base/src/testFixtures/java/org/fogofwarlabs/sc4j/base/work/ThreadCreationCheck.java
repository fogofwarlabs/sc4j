package org.fogofwarlabs.sc4j.base.work;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Finds the threads, timers, executors, parallel streams, default-executor futures and HTTP clients that the Java sources of a project create
 * outside the work service ({@code org.fogofwarlabs.sc4j.base.work}).
 * <p>
 * The checked sources are the {@code .java} files under the source folders of the root, given as paths relative to the root whose folder names
 * may be glob patterns, such as {@code *} for every module folder, except those whose relative path starts with an allowed prefix. A thread handed to
 * {@link Runtime#addShutdownHook} at once does not count: only the JVM starts it.
 */
public final class ThreadCreationCheck {
    private static final @NotNull String JAVA_SUFFIX = ".java";
    private static final @NotNull String PATH_SEPARATOR = "/";
    private static final @NotNull String GLOB_SYNTAX = "glob:";

    private static final @NotNull Pattern THREAD_CREATION = Pattern.compile(
            "(?<!\\baddShutdownHook\\()new\\s+(java\\.lang\\.)?Thread\\s*\\(" +
            "|\\bextends\\s+(java\\.lang\\.)?Thread\\b(?!\\s*\\.)" +
            "|new\\s+java\\.util\\.Timer\\s*\\(" +
            "|\\bHttpClient\\s*\\.\\s*newHttpClient\\s*\\(" +
            "|(?<!\\baddShutdownHook\\()\\bThread\\s*\\.\\s*(ofPlatform|ofVirtual|startVirtualThread)\\b" +
            "|\\bExecutors\\s*\\." +
            "|new\\s+(ForkJoinPool|ThreadPoolExecutor|ScheduledThreadPoolExecutor)\\b" +
            "|\\bForkJoinPool\\s*\\.\\s*commonPool\\b" +
            "|\\.\\s*parallelStream\\s*\\(" +
            "|\\.\\s*parallel\\s*\\(\\s*\\)"
    );
    /**
     * A timer of its simple name, checked in the sources that import {@link java.util.Timer} by its name ({@link #TIMER_IMPORT}), or with all of
     * {@code java.util} ({@link #UTIL_IMPORT}) and no other timer ({@link #OTHER_TIMER_IMPORT}).
     */
    private static final @NotNull Pattern TIMER_CREATION = Pattern.compile("new\\s+Timer\\s*\\(");
    private static final @NotNull Pattern TIMER_IMPORT = Pattern.compile("\\bimport\\s+java\\.util\\.Timer\\s*;");
    private static final @NotNull Pattern UTIL_IMPORT = Pattern.compile("\\bimport\\s+java\\.util\\.\\*\\s*;");
    private static final @NotNull Pattern OTHER_TIMER_IMPORT = Pattern.compile("\\bimport\\s+(?!java\\.util\\.Timer\\s*;)[\\w.]+\\.Timer\\s*;");
    /**
     * A future that runs on the common pool when it is given one argument, without an executor.
     */
    private static final @NotNull Pattern ASYNC_FUTURE = Pattern.compile("\\bCompletableFuture\\s*\\.\\s*(supplyAsync|runAsync)\\s*\\(");
    /**
     * A future of {@link #ASYNC_FUTURE} called by its simple name, checked in the sources that import it statically ({@link #ASYNC_IMPORT}).
     */
    private static final @NotNull Pattern IMPORTED_ASYNC_FUTURE = Pattern.compile("(?<![\\w.])(supplyAsync|runAsync)\\s*\\(");
    private static final @NotNull Pattern ASYNC_IMPORT = Pattern.compile(
            "\\bimport\\s+static\\s+java\\.util\\.concurrent\\.CompletableFuture\\.(supplyAsync|runAsync|\\*)\\s*;"
    );
    /**
     * An HTTP client builder, checked for an executor ({@code .executor(...)}) in the rest of its statement.
     */
    private static final @NotNull Pattern HTTP_CLIENT_BUILDER = Pattern.compile("\\bHttpClient\\s*\\.\\s*newBuilder\\s*\\(\\s*\\)");
    private static final @NotNull Pattern EXECUTOR_CALL = Pattern.compile("\\.\\s*executor\\s*\\(");

    /**
     * Finds the threads, timers, executors, parallel streams, futures on the common pool and HTTP clients without an executor that a source
     * creates, outside its comments.
     *
     * @param source the source
     * @return the line and the text of each one found, as {@code line: text}
     */
    public static @NotNull List<@NotNull String> findSourceThreadCreations(@NotNull String source) {
        String code = removeComments(source);
        List<String> found = new ArrayList<>();

        addFindings(found, code, THREAD_CREATION);

        boolean utilTimer = UTIL_IMPORT.matcher(code).find() && !OTHER_TIMER_IMPORT.matcher(code).find();

        if (TIMER_IMPORT.matcher(code).find() || utilTimer) {
            addFindings(found, code, TIMER_CREATION);
        }

        addAsyncFutures(found, code, ASYNC_FUTURE);

        if (ASYNC_IMPORT.matcher(code).find()) {
            addAsyncFutures(found, code, IMPORTED_ASYNC_FUTURE);
        }

        Matcher matcher = HTTP_CLIENT_BUILDER.matcher(code);

        while (matcher.find()) {
            Matcher executor = EXECUTOR_CALL.matcher(code).region(matcher.end(), findStatementEnd(code, matcher.end()));

            if (!executor.find()) {
                addFinding(found, code, matcher.start(), matcher.group());
            }
        }

        return found;
    }

    /**
     * Removes the comments of a source, keeping string and character literals and line breaks.
     *
     * @param source the source
     * @return the source without comments
     */
    private static @NotNull String removeComments(@NotNull String source) {
        StringBuilder code = new StringBuilder(source.length());
        int index = 0;

        while (index < source.length()) {
            char current = source.charAt(index);
            char next = index + 1 < source.length() ? source.charAt(index + 1) : '\0';

            if (current == '/' && next == '/') {
                while (index < source.length() && source.charAt(index) != '\n') {
                    index++;
                }
            } else if (current == '/' && next == '*') {
                int end = source.indexOf("*/", index + 2);
                int stop = end < 0 ? source.length() : end + 2;

                for (int skipped = index; skipped < stop; skipped++) {
                    if (source.charAt(skipped) == '\n') {
                        code.append('\n');
                    }
                }

                index = stop;
            } else if (current == '"' || current == '\'') {
                int end = findLiteralEnd(source, index);

                code.append(source, index, Math.min(end + 1, source.length()));
                index = end + 1;
            } else {
                code.append(current);
                index++;
            }
        }

        return code.toString();
    }

    /**
     * Finds the closing quote of the string or character literal that starts at an index.
     *
     * @param code  the code
     * @param index the index of the opening quote
     * @return the index of the closing quote, or the length of the code for an unclosed literal
     */
    private static int findLiteralEnd(@NotNull String code, int index) {
        char quote = code.charAt(index);
        int end = index + 1;

        while (end < code.length() && code.charAt(end) != quote) {
            end += code.charAt(end) == '\\' ? 2 : 1;
        }

        return Math.min(end, code.length());
    }

    /**
     * Counts the arguments in the parentheses that open at an index, skipping nested parentheses, brackets, braces and literals.
     *
     * @param code the code without comments
     * @param open the index of the opening parenthesis
     * @return the number of arguments, {@code 0} for none
     */
    private static int countArguments(@NotNull String code, int open) {
        int depth = 0;
        int commas = 0;
        boolean empty = true;

        for (int index = open; index < code.length(); index++) {
            char current = code.charAt(index);

            if (current == '"' || current == '\'') {
                index = findLiteralEnd(code, index);
                empty = false;
            } else if (current == '(' || current == '[' || current == '{') {
                depth++;
                empty = empty && depth == 1;
            } else if (current == ')' || current == ']' || current == '}') {
                depth--;

                if (depth == 0) {
                    break;
                }
            } else if (depth == 1 && current == ',') {
                commas++;
            } else if (!Character.isWhitespace(current)) {
                empty = false;
            }
        }

        return empty ? 0 : commas + 1;
    }

    /**
     * Finds the end of the statement going on at an index: the semicolon that ends it, or the parenthesis, bracket or brace that closes
     * around it, skipping nested ones and literals.
     *
     * @param code the code without comments
     * @param from the index in the statement
     * @return the index of the end, or the length of the code for none
     */
    private static int findStatementEnd(@NotNull String code, int from) {
        int depth = 0;

        for (int index = from; index < code.length(); index++) {
            char current = code.charAt(index);

            if (current == '"' || current == '\'') {
                index = findLiteralEnd(code, index);
            } else if (current == '(' || current == '[' || current == '{') {
                depth++;
            } else if (current == ')' || current == ']' || current == '}') {
                if (depth == 0) {
                    return index;
                }

                depth--;
            } else if (current == ';' && depth == 0) {
                return index;
            }
        }

        return code.length();
    }

    private static void addFinding(@NotNull List<@NotNull String> found, @NotNull String code, int offset, @NotNull String text) {
        int line = 1 + (int) code.substring(0, offset).chars().filter(character -> character == '\n').count();

        found.add(line + ": " + text);
    }

    private static void addFindings(@NotNull List<@NotNull String> found, @NotNull String code, @NotNull Pattern pattern) {
        Matcher matcher = pattern.matcher(code);

        while (matcher.find()) {
            addFinding(found, code, matcher.start(), matcher.group());
        }
    }

    /**
     * Adds the futures a pattern finds that are given fewer than two arguments, without an executor.
     *
     * @param found   the findings to add to
     * @param code    the code without comments
     * @param pattern the future pattern
     */
    private static void addAsyncFutures(@NotNull List<@NotNull String> found, @NotNull String code, @NotNull Pattern pattern) {
        Matcher matcher = pattern.matcher(code);

        while (matcher.find()) {
            if (countArguments(code, matcher.end() - 1) < 2) {
                addFinding(found, code, matcher.start(), matcher.group());
            }
        }
    }

    /**
     * Finds the child folders of folders whose names match a folder name or glob pattern, in name order.
     *
     * @param parents the parent folders
     * @param segment the folder name or glob pattern
     * @return the matching child folders
     * @throws IOException if a folder cannot be listed
     */
    private static @NotNull List<@NotNull Path> findChildFolders(@NotNull List<@NotNull Path> parents, @NotNull String segment) throws IOException {
        PathMatcher matcher = FileSystems.getDefault().getPathMatcher(GLOB_SYNTAX + segment);
        List<Path> children = new ArrayList<>();

        for (Path parent : parents) {
            try (Stream<Path> listed = Files.list(parent)) {
                listed.filter(Files::isDirectory).filter(child -> matcher.matches(child.getFileName())).sorted().forEach(children::add);
            }
        }

        return children;
    }


    private final @NotNull Path root;
    private final @NotNull List<@NotNull String> sourceFolders;
    private final @NotNull List<@NotNull String> allowed;

    /**
     * Creates a {@link ThreadCreationCheck} instance.
     *
     * @param root          the root folder of the project's sources
     * @param sourceFolders the checked source folders, relative to the root with {@code /} between folders, each folder a name or a glob pattern
     * @param allowed       the prefixes of the relative paths, with {@code /} between folders, of the sources outside the work service's rule
     */
    public ThreadCreationCheck(@NotNull Path root, @NotNull List<@NotNull String> sourceFolders, @NotNull List<@NotNull String> allowed) {
        this.root          = root;
        this.sourceFolders = List.copyOf(sourceFolders);
        this.allowed       = List.copyOf(allowed);
    }

    /**
     * Finds the thread creations of the checked sources ({@link #findSourceThreadCreations}).
     *
     * @return the relative path, the line and the text of each one found, as {@code path:line: text}
     * @throws IOException           if a folder cannot be listed or a source cannot be read
     * @throws IllegalStateException if no source is checked
     */
    public @NotNull List<@NotNull String> findThreadCreations() throws IOException {
        List<String> found = new ArrayList<>();
        int checked = 0;

        for (Path folder : this.findSourceFolders()) {
            try (Stream<Path> files = Files.walk(folder)) {
                for (Path file : files.filter(Files::isRegularFile).sorted().toList()) {
                    String relative = this.root.relativize(file).toString().replace(file.getFileSystem().getSeparator(), PATH_SEPARATOR);

                    if (!this.isChecked(relative)) {
                        continue;
                    }

                    checked++;

                    for (String creation : findSourceThreadCreations(Files.readString(file, StandardCharsets.UTF_8))) {
                        found.add(relative + ":" + creation);
                    }
                }
            }
        }

        if (checked == 0) {
            throw Exceptions.newIllegalStateException("No source found under {0}", this.root);
        }

        return found;
    }

    /**
     * Lists the source folders of the root that the patterns name.
     *
     * @return the source folders
     * @throws IOException if a folder cannot be listed
     */
    private @NotNull List<@NotNull Path> findSourceFolders() throws IOException {
        List<Path> folders = new ArrayList<>();

        for (String sourceFolder : this.sourceFolders) {
            List<Path> matched = List.of(this.root);

            for (String segment : sourceFolder.split(PATH_SEPARATOR)) {
                matched = findChildFolders(matched, segment);
            }

            folders.addAll(matched);
        }

        return folders;
    }

    private boolean isChecked(@NotNull String relative) {
        if (!relative.endsWith(JAVA_SUFFIX)) {
            return false;
        }

        for (String prefix : this.allowed) {
            if (relative.startsWith(prefix)) {
                return false;
            }
        }

        return true;
    }
}
