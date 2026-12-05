package org.fogofwarlabs.sc4j.base.json;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.Serial;

/**
 * Reports a field of a JSON object that {@link JsonObjectReader} cannot read: what is wrong, the field path and a description. The message
 * is the path, a colon and the description, such as {@code units.json.marine.hitPoints: expected an integer, found ten.}.
 */
public final class JsonFieldException extends IOException {
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates a {@link JsonFieldException} instance with an indexed-placeholder description.
     *
     * @param problem   what is wrong with the field
     * @param path      the field path, such as {@code settings[1].label}, or an empty string for the root value
     * @param detail    the description with {@code {index}} placeholders
     * @param arguments the placeholder arguments
     * @return the created {@link JsonFieldException} instance
     */
    public static @NotNull JsonFieldException create(@NotNull JsonFieldProblem problem, @NotNull String path, @NotNull String detail,
                                                     @Nullable Object @NotNull ... arguments) {
        return new JsonFieldException(problem, path, Exceptions.format(detail, arguments));
    }


    private final @NotNull JsonFieldProblem problem;
    private final @NotNull String path;
    private final @NotNull String detail;

    /**
     * Creates a {@link JsonFieldException} instance.
     *
     * @param problem what is wrong with the field
     * @param path    the field path, or an empty string for the root value
     * @param detail  the description
     */
    private JsonFieldException(@NotNull JsonFieldProblem problem, @NotNull String path, @NotNull String detail) {
        super(path.isEmpty() ? detail : path + ": " + detail);

        this.problem = problem;
        this.path    = path;
        this.detail  = detail;
    }

    /**
     * @return what is wrong with the field
     */
    public @NotNull JsonFieldProblem getProblem() {
        return this.problem;
    }

    /**
     * @return the field path, such as {@code settings[1].label}, or an empty string for the root value
     */
    public @NotNull String getPath() {
        return this.path;
    }

    /**
     * @return the description without the path, such as {@code expected an integer, found ten.}
     */
    public @NotNull String getDetail() {
        return this.detail;
    }
}
