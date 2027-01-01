package org.fogofwarlabs.sc4j.engine.mod;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that the services of a run are absent unless the run offers them.
 */
final class ModServicesTest {
    @Test
    void a_run_without_services_should_offer_none() {
        Assertions.assertNull(ModServices.NONE.findBeaconLink());
        Assertions.assertNull(ModServices.NONE.findReleaseStatus());
    }
}
