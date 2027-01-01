package org.fogofwarlabs.sc4j.engine.client.host;

import org.fogofwarlabs.sc4j.engine.profile.ProfileSection;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests that a {@link HostProfile} holds the host sections of its profile with the pace section as the profile's idle section.
 */
final class HostProfileTest {
    @Test
    void create_detached_should_add_the_host_sections_to_a_new_profile_each_time() {
        HostProfile profile = HostProfile.createDetached();
        List<String> names = profile.getProfile().getSections().stream().map(ProfileSection::getName).toList();

        Assertions.assertEquals(HostProfile.DETACHED_LOOP_NAME, profile.getProfile().getLoopName());
        Assertions.assertEquals(List.of(ClientHost.EVENTS_SECTION, ClientHost.PACE_SECTION), names);
        Assertions.assertSame(profile.getEventsSection(), profile.getProfile().findSection(ClientHost.EVENTS_SECTION));
        Assertions.assertSame(profile.getPaceSection(), profile.getProfile().findIdleSection());
        Assertions.assertNotSame(profile.getProfile(), HostProfile.createDetached().getProfile());
    }
}
