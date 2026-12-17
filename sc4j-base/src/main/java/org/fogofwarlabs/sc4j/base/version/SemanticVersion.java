package org.fogofwarlabs.sc4j.base.version;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Represents a semantic version {@code major.minor.patch}, optionally followed by a pre-release label after a hyphen
 * ({@code 1.0.0-beta.2}, {@code 0.1.0-SNAPSHOT}). Every version of SC4J and of its mods uses this one grammar.
 * <p>
 * Each number is a decimal number of at most nine digits without leading zeros; the label is one or more dot-separated parts of letters,
 * digits and hyphens. Versions are ordered the semantic versioning way: by the three numbers, then a version with a pre-release label
 * before the same version without one, then by the label's parts, numeric parts by value and before text parts.
 */
public final class SemanticVersion implements Comparable<SemanticVersion> {
    private static final @NotNull String NUMBER = "(0|[1-9][0-9]{0,8})";
    private static final @NotNull String VERSION = NUMBER + "\\." + NUMBER + "\\." + NUMBER + "(?:-([0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*))?";
    private static final @NotNull Pattern NUMBER_PATTERN = Pattern.compile(NUMBER);
    private static final @NotNull Pattern VERSION_PATTERN = Pattern.compile(VERSION);
    private static final @NotNull Pattern TAG_PATTERN = Pattern.compile("[vV]?" + VERSION + "(?:\\+[0-9A-Za-z.-]+)?");

    private static final int MAJOR_GROUP = 1;
    private static final int MINOR_GROUP = 2;
    private static final int PATCH_GROUP = 3;
    private static final int PRE_RELEASE_GROUP = 4;

    private static final @NotNull Pattern DIGITS_PATTERN = Pattern.compile("[0-9]+");
    private static final @NotNull Pattern PART_SEPARATOR_PATTERN = Pattern.compile("\\.");
    private static final @NotNull String SNAPSHOT_LABEL = "SNAPSHOT";

    private static final int HASH_MULTIPLIER = 31;

    /**
     * Creates a {@link SemanticVersion} instance from its text form.
     *
     * @param text the version text, such as {@code 1.0.0} or {@code 1.2.0-beta.1}
     * @return the created {@link SemanticVersion} instance
     * @throws IllegalArgumentException if the text is not {@code major.minor.patch} with an optional pre-release label
     */
    public static @NotNull SemanticVersion parse(@NotNull String text) {
        Matcher matcher = VERSION_PATTERN.matcher(text);

        if (!matcher.matches()) {
            throw Exceptions.newIllegalArgumentException("Invalid version (expected major.minor.patch): {0}", text);
        }

        return of(matcher);
    }

    /**
     * Creates a {@link SemanticVersion} instance from a release tag: a version text with an optional {@code v} prefix and optional build
     * metadata after a plus sign, which the version drops, surrounded by optional white space.
     *
     * @param text the tag, such as {@code v1.2.0}, {@code 1.2.0} or {@code 0.1.0-SNAPSHOT+build.7}
     * @return the created {@link SemanticVersion} instance, or {@code null} if the text is not a release tag
     */
    public static @Nullable SemanticVersion parseTag(@NotNull String text) {
        Matcher matcher = TAG_PATTERN.matcher(text.strip());

        return matcher.matches() ? of(matcher) : null;
    }

    /**
     * Checks whether a text is one number of a version: a decimal number of at most nine digits without leading zeros.
     *
     * @param text the text
     * @return {@code true} if the text is a version number, {@code false} otherwise
     */
    public static boolean isNumber(@NotNull String text) {
        return NUMBER_PATTERN.matcher(text).matches();
    }

    private static @NotNull SemanticVersion of(@NotNull Matcher matcher) {
        String preRelease = matcher.group(PRE_RELEASE_GROUP);

        return new SemanticVersion(Integer.parseInt(matcher.group(MAJOR_GROUP)),
                                   Integer.parseInt(matcher.group(MINOR_GROUP)),
                                   Integer.parseInt(matcher.group(PATCH_GROUP)),
                                   preRelease == null ? "" : preRelease);
    }

    private static int compareParts(@NotNull String first, @NotNull String second) {
        boolean firstNumeric = DIGITS_PATTERN.matcher(first).matches();
        boolean secondNumeric = DIGITS_PATTERN.matcher(second).matches();

        if (firstNumeric != secondNumeric) {
            return firstNumeric ? -1 : 1;
        }

        if (firstNumeric) {
            String firstDigits = stripLeadingZeros(first);
            String secondDigits = stripLeadingZeros(second);

            if (firstDigits.length() != secondDigits.length()) {
                return Integer.compare(firstDigits.length(), secondDigits.length());
            }

            int comparison = firstDigits.compareTo(secondDigits);

            if (comparison != 0) {
                return comparison;
            }
        }

        return first.compareTo(second);
    }

    private static @NotNull String stripLeadingZeros(@NotNull String digits) {
        int start = 0;

        while (start < digits.length() - 1 && digits.charAt(start) == '0') {
            start++;
        }

        return digits.substring(start);
    }


    private final int major;
    private final int minor;
    private final int patch;

    private final @NotNull String preRelease;

    /**
     * Creates a {@link SemanticVersion} instance.
     *
     * @param major      the major version
     * @param minor      the minor version
     * @param patch      the patch version
     * @param preRelease the pre-release label, or an empty string for a release
     */
    private SemanticVersion(int major, int minor, int patch, @NotNull String preRelease) {
        this.major = major;
        this.minor = minor;
        this.patch = patch;

        this.preRelease = preRelease;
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
     * @return the patch version
     */
    public int getPatch() {
        return this.patch;
    }

    /**
     * @return the pre-release label, or an empty string for a release
     */
    public @NotNull String getPreRelease() {
        return this.preRelease;
    }

    /**
     * @return {@code true} if the version has a pre-release label, {@code false} otherwise
     */
    public boolean isPreRelease() {
        return !this.preRelease.isEmpty();
    }

    /**
     * @return {@code true} if the pre-release label ends with {@code SNAPSHOT} in any letter case, a development build, {@code false} otherwise
     */
    public boolean isSnapshot() {
        return this.preRelease.toUpperCase(Locale.ROOT).endsWith(SNAPSHOT_LABEL);
    }


    /**
     * Checks whether this version comes after another one.
     *
     * @param other the other version
     * @return {@code true} if this version orders after the other one, {@code false} otherwise
     */
    public boolean isNewerThan(@NotNull SemanticVersion other) {
        return this.compareTo(other) > 0;
    }

    /**
     * Compares this object with the specified object for order. Returns a negative integer, zero, or a positive integer as this object is
     * less than, equal to, or greater than the specified object.
     *
     * @param other the object to be compared
     * @return a negative integer, zero, or a positive integer as this object is less than, equal to, or greater than the specified object
     * @implSpec Orders by the major, minor and patch versions, then a version with a pre-release label before the same version without
     *         one, then by the label's dot-separated parts, numeric parts by value and before text parts, then by the number of parts.
     */
    @Override
    public int compareTo(@NotNull SemanticVersion other) {
        if (this.major != other.major) {
            return Integer.compare(this.major, other.major);
        }

        if (this.minor != other.minor) {
            return Integer.compare(this.minor, other.minor);
        }

        if (this.patch != other.patch) {
            return Integer.compare(this.patch, other.patch);
        }

        if (this.preRelease.isEmpty() || other.preRelease.isEmpty()) {
            return Boolean.compare(this.preRelease.isEmpty(), other.preRelease.isEmpty());
        }

        String[] parts = PART_SEPARATOR_PATTERN.split(this.preRelease);
        String[] otherParts = PART_SEPARATOR_PATTERN.split(other.preRelease);

        for (int index = 0; index < Math.min(parts.length, otherParts.length); index++) {
            int comparison = compareParts(parts[index], otherParts[index]);

            if (comparison != 0) {
                return comparison;
            }
        }

        return Integer.compare(parts.length, otherParts.length);
    }

    /**
     * Indicates whether some other object is "equal to" this one.
     * <p>
     * The {@code equals} method implements an equivalence relation on non-null object references.
     *
     * @param other the reference object with which to compare
     * @return {@code true} if this object is the same as the other argument, {@code false} otherwise
     * @implSpec Two versions are equal when their numbers and pre-release labels are equal, consistent with {@link #compareTo}.
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof SemanticVersion version && this.major == version.major && this.minor == version.minor &&
               this.patch == version.patch && this.preRelease.equals(version.preRelease);
    }

    /**
     * Returns a hash code value for the object.
     *
     * @return a hash code value for this object
     * @implSpec Combines the numbers and the pre-release label, consistent with {@link #equals(Object)}.
     */
    @Override
    public int hashCode() {
        return ((this.major * HASH_MULTIPLIER + this.minor) * HASH_MULTIPLIER + this.patch) * HASH_MULTIPLIER + this.preRelease.hashCode();
    }

    /**
     * {@return a string representation of the object}
     *
     * @implSpec Returns {@code major.minor.patch}, followed by {@code -} and the pre-release label if there is one.
     */
    @Override
    public @NotNull String toString() {
        String release = this.major + "." + this.minor + "." + this.patch;

        return this.preRelease.isEmpty() ? release : release + "-" + this.preRelease;
    }
}
