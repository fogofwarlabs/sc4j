package org.fogofwarlabs.sc4j.manifest.version;

import org.fogofwarlabs.sc4j.base.version.Sc4jVersion;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the engine API version syntax, its derivation from the SC4J version and the compatibility rule: the same major version; at major
 * version zero also the same minor version, from 1.0 on a required minor not above the runtime's.
 */
final class EngineVersionTest {
    @Test
    void current_should_be_the_major_and_minor_version_of_the_sc4j_version() {
        Assertions.assertEquals(Sc4jVersion.CURRENT.getMajor(), EngineVersion.CURRENT.getMajor());
        Assertions.assertEquals(Sc4jVersion.CURRENT.getMinor(), EngineVersion.CURRENT.getMinor());
    }

    @Test
    void of_should_take_the_major_and_minor_version_of_a_semantic_version() {
        Assertions.assertEquals(EngineVersion.parse("0.1"), EngineVersion.of(SemanticVersion.parse("0.1.0-SNAPSHOT")));
        Assertions.assertEquals(EngineVersion.parse("1.4"), EngineVersion.of(SemanticVersion.parse("1.4.12")));
        Assertions.assertEquals(EngineVersion.parse("2.0"), EngineVersion.of(SemanticVersion.parse("2.0.3-beta.1")));
    }

    @Test
    void supports_should_accept_the_same_major_and_a_lower_or_equal_minor_from_major_version_one() {
        EngineVersion runtime = EngineVersion.parse("1.2");

        Assertions.assertTrue(runtime.supports(EngineVersion.parse("1.0")));
        Assertions.assertTrue(runtime.supports(EngineVersion.parse("1.2")));
        Assertions.assertFalse(runtime.supports(EngineVersion.parse("1.3")));
        Assertions.assertFalse(runtime.supports(EngineVersion.parse("2.0")));
        Assertions.assertFalse(runtime.supports(EngineVersion.parse("0.2")));
    }

    @Test
    void supports_should_require_the_same_minor_at_major_version_zero() {
        EngineVersion runtime = EngineVersion.parse("0.5");

        Assertions.assertTrue(runtime.supports(EngineVersion.parse("0.5")));
        Assertions.assertFalse(runtime.supports(EngineVersion.parse("0.1")));
        Assertions.assertFalse(runtime.supports(EngineVersion.parse("0.4")));
        Assertions.assertFalse(runtime.supports(EngineVersion.parse("0.6")));
        Assertions.assertFalse(runtime.supports(EngineVersion.parse("1.0")));
        Assertions.assertFalse(runtime.supports(EngineVersion.parse("1.5")));
    }

    @Test
    void parse_should_reject_text_that_is_not_major_dot_minor() {
        Assertions.assertEquals("10.0", EngineVersion.parse("10.0").toString());
        Assertions.assertThrows(IllegalArgumentException.class, () -> EngineVersion.parse("1"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> EngineVersion.parse("1.0.0"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> EngineVersion.parse("01.0"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> EngineVersion.parse("1.x"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> EngineVersion.parse("1."));
        Assertions.assertThrows(IllegalArgumentException.class, () -> EngineVersion.parse(".1"));
    }
}
