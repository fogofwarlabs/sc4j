package org.fogofwarlabs.sc4j.launcher.testmod;

import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.jetbrains.annotations.NotNull;

/**
 * The code of a test mod that uses only what is open to mods: a class of the engine and the plain JDK.
 */
public final class OpenMod {
    /**
     * Describes a version.
     *
     * @param tag the tag of a release
     * @return the text
     */
    public static @NotNull String describe(@NotNull String tag) {
        return "version " + SemanticVersion.parseTag(tag);
    }


    private OpenMod() {
    }
}
