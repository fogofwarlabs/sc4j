package org.fogofwarlabs.sc4j.launcher.testmod;

import org.jetbrains.annotations.NotNull;

/**
 * The code of a test mod that uses a class of a mod it requires, {@link OpenMod}.
 */
public final class DependentMod {
    /**
     * Describes a version through the required mod.
     *
     * @param tag the tag of a release
     * @return the text
     */
    public static @NotNull String describe(@NotNull String tag) {
        return "required " + OpenMod.describe(tag);
    }


    private DependentMod() {
    }
}
