package org.fogofwarlabs.sc4j.engine.mod;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.io.LocalPathUtils;
import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.permission.PermissionKind;
import org.fogofwarlabs.sc4j.base.permission.PermissionStore;
import org.jetbrains.annotations.NotNull;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/**
 * Holds the arguments of a mod's run or of one of its tools, which only the mod interprets. A path the user typed on the command line is his
 * permission to use it for the run: to read it ({@link #getFile}, {@link #getFolder}) or to write it ({@link #getSaveFile}, {@link #getSaveFolder}).
 * A path in arguments that a mod gave to a run it started itself ({@link RuntimeStarter}) is only a text.
 */
public final class ProgramArguments {
    private static final @NotNull String KEY_PREFIX = "--";
    private static final char VALUE_SEPARATOR = '=';

    /**
     * Creates a {@link ProgramArguments} instance.
     *
     * @param texts         the arguments, copied
     * @param workingFolder the folder that relative paths start at
     * @param permissions   the permissions of the run
     * @param typed         {@code true} if the user typed the arguments, {@code false} if a mod gave them
     * @return the created {@link ProgramArguments} instance
     */
    public static @NotNull ProgramArguments of(@NotNull List<@NotNull String> texts, @NotNull Path workingFolder,
                                               @NotNull PermissionStore permissions, boolean typed) {
        return new ProgramArguments(List.copyOf(texts), workingFolder.toAbsolutePath(), permissions, typed);
    }

    private static boolean isValueOf(@NotNull String argument, @NotNull String text) {
        int separator = argument.indexOf(VALUE_SEPARATOR);

        return argument.startsWith(KEY_PREFIX) && separator >= 0 && argument.substring(separator + 1).equals(text);
    }


    private final @NotNull List<@NotNull String> texts;
    private final @NotNull Path workingFolder;
    private final @NotNull PermissionStore permissions;
    private final boolean typed;

    private ProgramArguments(@NotNull List<@NotNull String> texts, @NotNull Path workingFolder, @NotNull PermissionStore permissions, boolean typed) {
        this.texts         = texts;
        this.workingFolder = workingFolder;
        this.permissions   = permissions;
        this.typed         = typed;
    }

    /**
     * @return the arguments in their order
     */
    public @NotNull List<@NotNull String> getTexts() {
        return this.texts;
    }

    /**
     * @return {@code true} if there are no arguments, {@code false} otherwise
     */
    public boolean isEmpty() {
        return this.texts.isEmpty();
    }

    /**
     * Returns the file an argument names, to read it.
     *
     * @param text the argument, or the value of an argument {@code --key=value}; a relative path starts at the folder the program was started in
     * @return the file, which may be missing
     * @throws IllegalArgumentException if the text is none of the arguments or no path
     */
    @OpenToMods("The user typed the path.")
    public @NotNull LocalFile getFile(@NotNull String text) {
        return LocalFile.of(this.use(PermissionKind.READ_FILE, text), this.permissions);
    }

    /**
     * Returns the file an argument names, to write it.
     *
     * @param text the argument, or the value of an argument {@code --key=value}; a relative path starts at the folder the program was started in
     * @return the file, which may be missing
     * @throws IllegalArgumentException if the text is none of the arguments or no path
     */
    @OpenToMods("The user typed the path.")
    public @NotNull LocalFile getSaveFile(@NotNull String text) {
        return LocalFile.of(this.use(PermissionKind.WRITE_FILE, text), this.permissions);
    }

    /**
     * Returns the folder an argument names, to read it with everything in it.
     *
     * @param text the argument, or the value of an argument {@code --key=value}; a relative path starts at the folder the program was started in
     * @return the folder, which may be missing
     * @throws IllegalArgumentException if the text is none of the arguments or no path
     */
    @OpenToMods("The user typed the path.")
    public @NotNull LocalFolder getFolder(@NotNull String text) {
        return LocalFolder.of(this.use(PermissionKind.READ_FOLDER, text), this.permissions);
    }

    /**
     * Returns the folder an argument names, to write in it. A program that writes several files takes a folder or one option per file.
     *
     * @param text the argument, or the value of an argument {@code --key=value}; a relative path starts at the folder the program was started in
     * @return the folder, which may be missing
     * @throws IllegalArgumentException if the text is none of the arguments or no path
     */
    @OpenToMods("The user typed the path.")
    public @NotNull LocalFolder getSaveFolder(@NotNull String text) {
        return LocalFolder.of(this.use(PermissionKind.WRITE_FOLDER, text), this.permissions);
    }


    /**
     * Reads the arguments as options, each a value option with its value or a flag, in any order.
     *
     * @param name         the name of the program for the messages, such as the name of a task
     * @param valueOptions the options that take a value, such as {@code --map}
     * @param flags        the options without a value
     * @return the created {@link ProgramOptions} instance
     * @throws ModException if an argument is unknown or given twice, or an option lacks its value
     */
    public @NotNull ProgramOptions parseOptions(@NotNull String name, @NotNull Set<@NotNull String> valueOptions,
                                                @NotNull Set<@NotNull String> flags) throws ModException {
        return ProgramOptions.parse(name, this, valueOptions, flags);
    }

    private @NotNull Path use(@NotNull PermissionKind kind, @NotNull String text) {
        Path path = this.resolve(text);

        if (this.typed) {
            this.permissions.grant(Permission.of(kind, path.toString()));
        }

        return path;
    }

    private @NotNull Path resolve(@NotNull String text) {
        // Without this check a mod could name any path and call it an argument.
        if (this.texts.stream().noneMatch(argument -> argument.equals(text) || isValueOf(argument, text))) {
            throw Exceptions.newIllegalArgumentException("Not an argument of the program: {0}", text);
        }

        try {
            return LocalPathUtils.parse(this.workingFolder.resolve(text).toAbsolutePath().toString());
        } catch (InvalidPathException exception) {
            throw Exceptions.newIllegalArgumentException(exception, "Invalid path: {0}", text);
        }
    }

    /**
     * @return the arguments, for a log
     */
    @Override
    public @NotNull String toString() {
        return this.texts.toString();
    }
}
