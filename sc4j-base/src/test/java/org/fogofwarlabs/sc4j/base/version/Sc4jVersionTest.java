package org.fogofwarlabs.sc4j.base.version;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that the version of this build is the version that the build writes into the base module.
 */
final class Sc4jVersionTest {
    @Test
    void current_should_be_the_build_version() {
        String buildVersion = System.getProperty("sc4j.version");

        Assertions.assertEquals(buildVersion, Sc4jVersion.readVersion());
        Assertions.assertEquals(buildVersion, Sc4jVersion.CURRENT.toString());
    }
}
