package org.fogofwarlabs.sc4j.base.prompt;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.io.LocalPathUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Says what a file window offers: the file extensions, the folder it opens in and, for a file to save, its name. The title and the names of the file
 * types are not the mod's; the window builds them from the extensions and the mod's name.
 */
public final class FileChoice {
    /**
     * The longest offered file name.
     */
    public static final int MAXIMUM_FILE_NAME_LENGTH = 120;

    private static final @NotNull Pattern EXTENSION = Pattern.compile("[a-z0-9_-]{1,16}");
    /**
     * Path characters, characters that show nothing except the plain space, and a dot or space at the end.
     */
    private static final @NotNull Pattern FORBIDDEN_IN_NAME = Pattern.compile(
            "[<>:\"/\\\\|?*\\p{C}\\p{Z}\\x{034F}\\x{115F}\\x{1160}\\x{17B4}\\x{17B5}\\x{2800}\\x{3164}\\x{FFA0}&&[^ ]]|[. ]\\z"
    );

    /**
     * Builds {@link FileChoice} instances.
     */
    public static final class Builder {
        private static boolean isPlainName(@NotNull String name) {
            return !name.isBlank() && name.length() <= MAXIMUM_FILE_NAME_LENGTH &&
                   !FORBIDDEN_IN_NAME.matcher(name).find() && LocalPathUtils.isFileName(name);
        }


        private final @NotNull List<@NotNull String> extensions;
        private @Nullable String startFolder;
        private @Nullable String fileName;

        /**
         * Creates a {@link Builder} instance of a window that offers every file.
         */
        public Builder() {
            this.extensions  = new ArrayList<>();
            this.startFolder = null;
            this.fileName    = null;
        }

        /**
         * Adds a file extension. The window offers all of them together and each alone.
         *
         * @param extension the extension without its dot, such as {@code rep}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the text is no extension of letters, digits, {@code _} and {@code -}
         */
        public @NotNull Builder addExtension(@NotNull String extension) {
            String lowerCase = extension.toLowerCase(Locale.ROOT);

            if (!EXTENSION.matcher(lowerCase).matches()) {
                throw Exceptions.newIllegalArgumentException("Not a file extension: {0}", extension);
            }

            if (!this.extensions.contains(lowerCase)) {
                this.extensions.add(lowerCase);
            }

            return this;
        }

        /**
         * Sets the folder the window opens in. It needs no permission, and the mod is not told whether the folder exists.
         *
         * @param startFolder the absolute path, or {@code null} for the folder of the last window
         * @return this instance for chaining
         * @throws IllegalArgumentException if the text is not an absolute path
         */
        public @NotNull Builder setStartFolder(@Nullable String startFolder) {
            this.startFolder = startFolder == null ? null : LocalPathUtils.parse(startFolder).toString();

            return this;
        }

        /**
         * Sets the name offered for a file to save.
         *
         * @param fileName the file name, or {@code null} for none
         * @return this instance for chaining
         * @throws IllegalArgumentException if the text is not one plain file name of at most {@value #MAXIMUM_FILE_NAME_LENGTH} characters
         */
        public @NotNull Builder setFileName(@Nullable String fileName) {
            if (fileName != null && !isPlainName(fileName)) {
                throw Exceptions.newIllegalArgumentException("Not a file name: {0}", fileName);
            }

            this.fileName = fileName;

            return this;
        }

        /**
         * Builds a {@link FileChoice} instance from the builder's values.
         *
         * @return the built {@link FileChoice} instance
         */
        public @NotNull FileChoice build() {
            return new FileChoice(this);
        }
    }


    private final @NotNull List<@NotNull String> extensions;
    private final @Nullable String startFolder;
    private final @Nullable String fileName;

    private FileChoice(@NotNull Builder builder) {
        this.extensions  = List.copyOf(builder.extensions);
        this.startFolder = builder.startFolder;
        this.fileName    = builder.fileName;
    }

    /**
     * @return the offered extensions in lower case without their dots, empty for every file
     */
    public @NotNull List<@NotNull String> getExtensions() {
        return this.extensions;
    }

    /**
     * Finds the folder the window opens in.
     *
     * @return the absolute path of the folder, or {@code null} for the folder of the last window
     */
    public @Nullable String findStartFolder() {
        return this.startFolder;
    }

    /**
     * Finds the name offered for a file to save.
     *
     * @return the name, or {@code null} for none
     */
    public @Nullable String findFileName() {
        return this.fileName;
    }

    /**
     * Checks whether a file name ends with one of the extensions.
     *
     * @param name the file name
     * @return {@code true} if it does or every file is offered, {@code false} otherwise
     */
    public boolean accepts(@NotNull String name) {
        String lowerCase = name.toLowerCase(Locale.ROOT);

        return this.extensions.isEmpty() || this.extensions.stream().anyMatch(extension -> lowerCase.endsWith("." + extension));
    }
}
