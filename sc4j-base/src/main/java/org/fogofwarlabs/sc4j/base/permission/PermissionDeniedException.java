package org.fogofwarlabs.sc4j.base.permission;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.Serial;

/**
 * Thrown when a file, folder or socket is used without its permission: the user refused it, or was not asked yet and the thread must not wait. A
 * caller may treat it like a missing file.
 */
public final class PermissionDeniedException extends IOException {
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates a {@link PermissionDeniedException} instance with a formatted message.
     *
     * @param permission the missing permission
     * @param message    the message format
     * @param arguments  the arguments used to format the message
     * @return the created {@link PermissionDeniedException} instance
     */
    public static @NotNull PermissionDeniedException create(@NotNull Permission permission, @NotNull String message,
                                                            @Nullable Object @NotNull ... arguments) {
        return new PermissionDeniedException(permission, Exceptions.format(message, arguments));
    }


    private final transient @NotNull Permission permission;

    private PermissionDeniedException(@NotNull Permission permission, @NotNull String message) {
        super(message);

        this.permission = permission;
    }

    /**
     * @return the missing permission, which {@link Permissions#request} can ask for if it is undecided
     */
    public @NotNull Permission getPermission() {
        return this.permission;
    }
}
