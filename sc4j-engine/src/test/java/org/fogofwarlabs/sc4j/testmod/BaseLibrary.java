package org.fogofwarlabs.sc4j.testmod;

import org.jetbrains.annotations.NotNull;

/**
 * A class of a required mod's jar for the layered class loader tests: the mod that requires it uses it without shipping it.
 */
public final class BaseLibrary {
    /**
     * @return the name of the class loader that loaded this class
     */
    public static @NotNull String describeLoader() {
        return String.valueOf(BaseLibrary.class.getClassLoader().getName());
    }


    private BaseLibrary() {
    }
}
