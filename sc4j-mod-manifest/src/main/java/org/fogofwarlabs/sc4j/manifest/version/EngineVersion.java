package org.fogofwarlabs.sc4j.manifest.version;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.version.Sc4jVersion;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Represents an engine API version {@code major.minor}: the version a mod is built against (the manifest field {@code engine}) or the version a
 * runtime provides ({@link #CURRENT}). Its numbers follow the {@link SemanticVersion} grammar.
 * <p>
 * A runtime supports a mod ({@link #supports(EngineVersion)}) when both have the same major version and, at major version {@code 0}, where every
 * minor version may break the API, the same minor version, or from {@code 1.0} on no higher minor version than the runtime provides.
 */
public final class EngineVersion {
    /**
     * The engine API version of this SC4J build: {@code major.minor} of {@link Sc4jVersion#CURRENT}. The launcher and the runtime check mods
     * against it.
     */
    public static final @NotNull EngineVersion CURRENT = of(Sc4jVersion.CURRENT);

    private static final char SEPARATOR = '.';
    private static final int HASH_MULTIPLIER = 31;
    private static final int UNSTABLE_MAJOR = 0;

    /**
     * Creates an {@link EngineVersion} instance from its text form.
     *
     * @param text the version text, such as {@code 1.0}
     * @return the created {@link EngineVersion} instance
     * @throws IllegalArgumentException if the text is not {@code major.minor} with version numbers
     */
    public static @NotNull EngineVersion parse(@NotNull String text) {
        int separator = text.indexOf(SEPARATOR);
        String major = separator < 0 ? "" : text.substring(0, separator);
        String minor = separator < 0 ? "" : text.substring(separator + 1);

        if (!SemanticVersion.isNumber(major) || !SemanticVersion.isNumber(minor)) {
            throw Exceptions.newIllegalArgumentException("Invalid engine version (expected major.minor): {0}", text);
        }

        return new EngineVersion(Integer.parseInt(major), Integer.parseInt(minor));
    }

    /**
     * Creates an {@link EngineVersion} instance of an SC4J version: its major and minor version.
     *
     * @param version the SC4J version, such as {@code 0.1.0-SNAPSHOT}
     * @return the created {@link EngineVersion} instance, such as {@code 0.1}
     */
    public static @NotNull EngineVersion of(@NotNull SemanticVersion version) {
        return new EngineVersion(version.getMajor(), version.getMinor());
    }


    private final int major;
    private final int minor;

    /**
     * Creates an {@link EngineVersion} instance.
     *
     * @param major the major version; a change breaks mods built for another major version
     * @param minor the minor version; from major version {@code 1} on a change only adds to the API
     */
    private EngineVersion(int major, int minor) {
        this.major = major;
        this.minor = minor;
    }

    /**
     * @return the major version
     */
    public int getMajor() {
        return this.major;
    }

    /**
     * @return the minor version
     */
    public int getMinor() {
        return this.minor;
    }

    /**
     * Checks whether a runtime of this version can run a mod built for a version: the major versions are equal and, at major version {@code 0},
     * the minor versions are equal or, from {@code 1.0} on, the required minor version is not higher than this one.
     *
     * @param required the engine version the mod is built for
     * @return {@code true} if a runtime of this version can run the mod, {@code false} otherwise
     */
    public boolean supports(@NotNull EngineVersion required) {
        if (this.major != required.major) {
            return false;
        }

        return this.major == UNSTABLE_MAJOR ? required.minor == this.minor : required.minor <= this.minor;
    }

    /**
     * Indicates whether some other object is "equal to" this one.
     * <p>
     * The {@code equals} method implements an equivalence relation on non-null object references.
     *
     * @param other the reference object with which to compare
     * @return {@code true} if this object is the same as the other argument, {@code false} otherwise
     * @implSpec Two engine versions are equal when their major and minor versions are equal.
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof EngineVersion version && this.major == version.major && this.minor == version.minor;
    }

    /**
     * Returns a hash code value for the object.
     *
     * @return a hash code value for this object
     * @implSpec Combines the major and minor versions, consistent with {@link #equals(Object)}.
     */
    @Override
    public int hashCode() {
        return this.major * HASH_MULTIPLIER + this.minor;
    }

    /**
     * {@return a string representation of the object}
     *
     * @implSpec Returns the manifest text form {@code major.minor}.
     */
    @Override
    public @NotNull String toString() {
        return this.major + "." + this.minor;
    }
}
