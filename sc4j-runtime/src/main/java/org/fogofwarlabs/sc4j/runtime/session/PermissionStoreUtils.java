package org.fogofwarlabs.sc4j.runtime.session;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.permission.PermissionPrompt;
import org.fogofwarlabs.sc4j.base.permission.PermissionStore;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.ModLayout;
import org.fogofwarlabs.sc4j.install.PermissionsFile;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.Executor;

/**
 * Creates the permission store of a run with what the user allowed before it.
 */
final class PermissionStoreUtils {
    private static final @NotNull Logger LOGGER = Logger.of(PermissionStoreUtils.class);

    /**
     * Creates the store: the mod's storage folder, what the user always allows the mod and what the command line allows ({@code --allow}). A
     * permissions file that cannot be read allows nothing.
     *
     * @param install   the install, whose own files stay closed
     * @param modLayout the mod's files
     * @param allowed   the permissions of the command line
     * @param prompt    asks the user
     * @param executor  completes the futures of the mod's requests
     * @return the created store
     */
    static @NotNull PermissionStore createStore(@NotNull InstallLayout install, @NotNull ModLayout modLayout,
                                                @NotNull List<@NotNull Permission> allowed, @NotNull PermissionPrompt prompt,
                                                @NotNull Executor executor) {
        PermissionsFile permissionsFile = new PermissionsFile(install.getLauncherFiles().getPermissionsFile());
        PermissionStore store = new PermissionStore(modLayout.getStorageDirectory(), install.createProtectedPlaces(), prompt, executor);

        try {
            grant(store, permissionsFile.read(modLayout.getModId()), "always allowed");
        } catch (IOException exception) {
            LOGGER.warning("PERMISSION: nothing is always allowed, the file cannot be read: {0}", exception.getMessage());
        }

        grant(store, allowed, "command line");

        return store;
    }

    private static void grant(@NotNull PermissionStore store, @NotNull List<@NotNull Permission> permissions, @NotNull String reason) {
        for (Permission permission : permissions) {
            if (store.grant(permission)) {
                LOGGER.info("PERMISSION: {0} ({1})", permission, reason);
            }
        }
    }


    private PermissionStoreUtils() {
    }
}
