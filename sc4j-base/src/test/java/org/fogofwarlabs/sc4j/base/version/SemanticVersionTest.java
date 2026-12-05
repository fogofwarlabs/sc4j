package org.fogofwarlabs.sc4j.base.version;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests the semantic version grammar, release tags, the semantic versioning order and development builds.
 */
final class SemanticVersionTest {
    @ParameterizedTest
    @ValueSource(strings = {"0.0.0", "1.2.3", "10.0.0", "1.0.0-beta.2", "0.1.0-SNAPSHOT", "1.0.0-rc-1.x-y"})
    void parse_should_read_versions_and_keep_their_text(@NotNull String text) {
        Assertions.assertEquals(text, SemanticVersion.parse(text).toString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "1", "1.2", "1.2.3.4", "01.2.3", "1.02.3", "1.2.x", "1.2.3-", "1.2.3-a..b", "v1.2.3", "1.2.3+build", " 1.2.3",
                            "1234567890.0.0"})
    void parse_should_reject_text_that_is_not_a_semantic_version(@NotNull String text) {
        Assertions.assertThrows(IllegalArgumentException.class, () -> SemanticVersion.parse(text));
    }

    @Test
    void parse_should_read_the_numbers_and_the_label() {
        SemanticVersion version = SemanticVersion.parse("1.2.3-beta.4");

        Assertions.assertEquals(1, version.getMajor());
        Assertions.assertEquals(2, version.getMinor());
        Assertions.assertEquals(3, version.getPatch());
        Assertions.assertEquals("beta.4", version.getPreRelease());
        Assertions.assertTrue(version.isPreRelease());
        Assertions.assertFalse(SemanticVersion.parse("1.2.3").isPreRelease());
    }

    @ParameterizedTest
    @CsvSource({"v1.2.0, 1.2.0", "1.2.0, 1.2.0", "V0.10.3, 0.10.3", "0.1.0-SNAPSHOT, 0.1.0-SNAPSHOT", "1.0.0-rc.1+build.5, 1.0.0-rc.1"})
    void parse_tag_should_read_tags_and_program_versions(@NotNull String text, @NotNull String expected) {
        SemanticVersion version = SemanticVersion.parseTag(text);

        Assertions.assertNotNull(version, text);
        Assertions.assertEquals(expected, version.toString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "development", "1.2", "1.2.3.4", "01.2.3", "v1.2.x", "1.2.3-", "release-1.2.3"})
    void parse_tag_should_refuse_text_that_is_no_semantic_version(@NotNull String text) {
        Assertions.assertNull(SemanticVersion.parseTag(text), text);
    }

    @ParameterizedTest
    @CsvSource({"1.2.1, 1.2.0", "1.10.0, 1.9.9", "2.0.0, 1.99.99", "1.0.0, 1.0.0-SNAPSHOT", "1.0.0, 1.0.0-rc.1", "1.0.0-rc.2, 1.0.0-rc.1",
                "1.0.0-rc.10, 1.0.0-rc.9", "1.0.0-rc.1, 1.0.0-rc", "1.0.0-beta, 1.0.0-alpha", "1.0.0-alpha, 1.0.0-1"})
    void is_newer_than_should_follow_the_semantic_versioning_order(@NotNull String newer, @NotNull String older) {
        SemanticVersion newerVersion = SemanticVersion.parse(newer);
        SemanticVersion olderVersion = SemanticVersion.parse(older);

        Assertions.assertTrue(newerVersion.isNewerThan(olderVersion), newer + " > " + older);
        Assertions.assertFalse(olderVersion.isNewerThan(newerVersion), older + " < " + newer);
        Assertions.assertTrue(newerVersion.compareTo(olderVersion) > 0, newer + " > " + older);
    }

    @Test
    void compare_to_should_agree_with_equals() {
        SemanticVersion version = SemanticVersion.parse("1.2.3-rc.1");
        SemanticVersion same = SemanticVersion.parseTag("v1.2.3-rc.1+build");
        SemanticVersion leadingZero = SemanticVersion.parse("1.2.3-rc.01");

        Assertions.assertNotNull(same);
        Assertions.assertEquals(0, version.compareTo(same));
        Assertions.assertEquals(version, same);
        Assertions.assertEquals(version.hashCode(), same.hashCode());
        Assertions.assertFalse(version.isNewerThan(same));
        Assertions.assertNotEquals(0, version.compareTo(leadingZero));
        Assertions.assertNotEquals(version, leadingZero);
    }

    @Test
    void is_snapshot_should_tell_development_builds() {
        Assertions.assertTrue(SemanticVersion.parse("0.1.0-SNAPSHOT").isSnapshot());
        Assertions.assertFalse(SemanticVersion.parse("0.1.0").isSnapshot());
    }

    @Test
    void is_number_should_accept_version_numbers_only() {
        Assertions.assertTrue(SemanticVersion.isNumber("0"));
        Assertions.assertTrue(SemanticVersion.isNumber("123456789"));
        Assertions.assertFalse(SemanticVersion.isNumber(""));
        Assertions.assertFalse(SemanticVersion.isNumber("01"));
        Assertions.assertFalse(SemanticVersion.isNumber("1234567890"));
        Assertions.assertFalse(SemanticVersion.isNumber("-1"));
    }
}
