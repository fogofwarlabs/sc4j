package org.fogofwarlabs.sc4j.net.nat.mapping;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.base.work.WorkSettings;
import org.fogofwarlabs.sc4j.net.nat.test.GatewayScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.*;

import java.io.IOException;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * Tests the port mapper against PCP and NAT-PMP gateways and a UPnP device emulated on 127.0.0.1: mapping, renewal and release in each
 * protocol, another external port, the version answers of PCP and NAT-PMP servers, no answer and refusals, UPnP conflicts and permanent
 * leases, leftover cleanup, the preferred protocol, the choice among several routers by the observed address, and the skipped mappings behind
 * another NAT.
 */
@Timeout(PortMapperTest.TEST_SECONDS)
final class PortMapperTest {
    static final long TEST_SECONDS = 60L;

    private static final @NotNull InetAddress EXTERNAL = InetAddress.ofLiteral("203.0.113.7");
    private static final @NotNull InetAddress CARRIER_GRADE_EXTERNAL = InetAddress.ofLiteral("100.64.3.7");
    private static final @NotNull InetAddress PRIVATE_EXTERNAL = InetAddress.ofLiteral("192.168.1.2");
    private static final @NotNull InetAddress OTHER_PUBLIC = InetAddress.ofLiteral("198.51.100.9");
    private static final @NotNull InetAddress OTHER_PRIVATE = InetAddress.ofLiteral("10.0.0.1");
    private static final @NotNull String CLIENT = "127.0.0.1";

    private static final int LEASE_SECONDS = 3_600;
    private static final int SHORT_LEASE_SECONDS = 2;
    private static final int PORT_OFFSET = 1_000;
    private static final int RESERVED_PORT = 40_000;
    private static final int DYNAMIC_PORT_MINIMUM = 49_152;
    private static final int NOT_AUTHORIZED = 2;

    private static final long CHECK_MILLIS = 10L;
    private static final long QUIET_MILLIS = 1_500L;
    private static final int CLOSE_ATTEMPTS = 20;

    /**
     * Describes the mapper's state and the requests a gateway recorded, for failure messages.
     */
    private static @NotNull String describe(@NotNull PortMapper mapper, @NotNull GatewayScenario gateway) {
        String problem = mapper.findProblem();

        return "mapper " + mapper.getState() + (problem == null ? "" : " (" + problem + ")") + ", gateway " + gateway.describeRequests();
    }

    /**
     * Waits until a condition holds, checking it every {@value #CHECK_MILLIS} ms for at most {@link GatewayScenario#WAIT_MILLIS}.
     */
    private static void await(@NotNull PortMapper mapper, @NotNull GatewayScenario gateway, @NotNull BooleanSupplier condition,
                              @NotNull String description) throws InterruptedException {
        long deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(GatewayScenario.WAIT_MILLIS);

        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadlineNanos) {
                throw Exceptions.newAssertionError("Timed out waiting until {0}: {1}", description, describe(mapper, gateway));
            }

            Thread.sleep(CHECK_MILLIS);
        }
    }

    /**
     * Waits until the requested lifetimes of a protocol at a gateway meet a condition, for at most {@link GatewayScenario#WAIT_MILLIS}.
     */
    private static void awaitLifetimes(@NotNull PortMapper mapper, @NotNull GatewayScenario gateway,
                                       @NotNull MappingProtocol protocol, @NotNull Predicate<@NotNull List<@NotNull Integer>> condition,
                                       @NotNull String description) throws InterruptedException {
        if (!gateway.awaitRequestedLifetimes(protocol, condition, GatewayScenario.WAIT_MILLIS)) {
            throw Exceptions.newAssertionError("Timed out waiting until {0}: {1}", description, describe(mapper, gateway));
        }
    }

    /**
     * Reports {@link #EXTERNAL} as the observed address and waits for the mapping kept for it.
     */
    private static @NotNull PortMapping awaitMapping(@NotNull PortMapper mapper, @NotNull GatewayScenario gateway) throws InterruptedException {
        mapper.checkObservedAddress(EXTERNAL);
        await(mapper, gateway, () -> mapper.getState() != PortMappingState.STARTING, "the mapper settles");

        PortMapping mapping = mapper.findMapping();

        Assertions.assertNotNull(mapping, () -> "the port is mapped: " + describe(mapper, gateway));

        return mapping;
    }

    private static @NotNull GatewayScenario openSilentGateway() throws IOException {
        GatewayScenario gateway = GatewayScenario.open(EXTERNAL);

        gateway.setPcpAnswer(GatewayScenario.PcpAnswer.SILENT);
        gateway.setNatPmpAnswer(GatewayScenario.NatPmpAnswer.SILENT);

        return gateway;
    }

    private @NotNull WorkService service;

    @BeforeEach
    void createService() {
        this.service = WorkService.create(WorkSettings.createDefault());
    }

    @AfterEach
    void closeService() {
        this.service.close();
    }

    @Test
    void a_close_right_after_the_mapping_still_releases_it() throws IOException, InterruptedException {
        for (int attempt = 0; attempt < CLOSE_ATTEMPTS; attempt++) {
            try (GatewayScenario gateway = GatewayScenario.open(EXTERNAL)) {
                PortMapper mapper = PortMapper.start(DYNAMIC_PORT_MINIMUM, gateway.createConfiguration().build(), this.service.getRoot());

                mapper.checkObservedAddress(EXTERNAL);
                await(mapper, gateway, () -> mapper.findMapping() != null, "the port is mapped");
                mapper.close();

                Assertions.assertEquals(List.of(LEASE_SECONDS, 0), gateway.getRequestedLifetimes(MappingProtocol.PCP), "attempt " + attempt);
            }
        }
    }

    @Test
    void pcp_maps_the_port_and_releases_it_at_close() throws IOException, InterruptedException {
        try (GatewayScenario gateway = GatewayScenario.open(EXTERNAL);
             DatagramSocket socket = new DatagramSocket(0)) {
            PortMapper mapper = PortMapper.start(socket.getLocalPort(), gateway.createConfiguration().build(), this.service.getRoot());
            PortMapping mapping = awaitMapping(mapper, gateway);

            Assertions.assertEquals(MappingProtocol.PCP, mapping.getProtocol());
            Assertions.assertEquals(new InetSocketAddress(EXTERNAL, socket.getLocalPort()), mapping.getExternalAddress());
            Assertions.assertEquals(socket.getLocalPort(), mapping.getInternalPort());
            Assertions.assertEquals(LEASE_SECONDS, mapping.getLeaseSeconds());
            Assertions.assertEquals(List.of(LEASE_SECONDS), gateway.getRequestedLifetimes(MappingProtocol.PCP));
            Assertions.assertEquals(List.of(), gateway.getRequestedLifetimes(MappingProtocol.NAT_PMP), "one router holds one mapping");

            mapper.close();

            Assertions.assertEquals(PortMappingState.CLOSED, mapper.getState());
            Assertions.assertNull(mapper.findMapping());
            Assertions.assertEquals(List.of(LEASE_SECONDS, 0), gateway.getRequestedLifetimes(MappingProtocol.PCP), "the close releases the mapping");
        }
    }

    @Test
    void pcp_renews_the_mapping_after_half_its_lease() throws IOException, InterruptedException {
        try (GatewayScenario gateway = GatewayScenario.open(EXTERNAL)) {
            gateway.setMaximumLifetimeSeconds(SHORT_LEASE_SECONDS);

            try (PortMapper mapper = PortMapper.start(DYNAMIC_PORT_MINIMUM, gateway.createConfiguration().build(), this.service.getRoot())) {
                Assertions.assertEquals(SHORT_LEASE_SECONDS, awaitMapping(mapper, gateway).getLeaseSeconds());
                awaitLifetimes(mapper, gateway, MappingProtocol.PCP, lifetimes -> lifetimes.size() >= 3, "the mapping is renewed twice");
                Assertions.assertEquals(PortMappingState.MAPPED, mapper.getState());
            }
        }
    }

    @Test
    void mapping_keeps_another_external_port_the_router_grants() throws IOException, InterruptedException {
        try (GatewayScenario gateway = GatewayScenario.open(EXTERNAL)) {
            gateway.setPortOffset(PORT_OFFSET);
            gateway.setMaximumLifetimeSeconds(SHORT_LEASE_SECONDS);

            try (PortMapper mapper = PortMapper.start(DYNAMIC_PORT_MINIMUM, gateway.createConfiguration().build(), this.service.getRoot())) {
                Assertions.assertEquals(DYNAMIC_PORT_MINIMUM + PORT_OFFSET, awaitMapping(mapper, gateway).getExternalAddress().getPort());
                awaitLifetimes(mapper, gateway, MappingProtocol.PCP, lifetimes -> lifetimes.size() >= 2, "the mapping is renewed");
                Assertions.assertEquals(DYNAMIC_PORT_MINIMUM + PORT_OFFSET, awaitMapping(mapper, gateway).getExternalAddress().getPort(),
                                        "a renewal keeps the granted port");
            }
        }
    }

    @Test
    void nat_pmp_maps_when_the_server_answers_pcp_with_version_0() throws IOException, InterruptedException {
        try (GatewayScenario gateway = GatewayScenario.open(EXTERNAL)) {
            gateway.setPcpAnswer(GatewayScenario.PcpAnswer.NAT_PMP_ONLY);

            PortMapper mapper = PortMapper.start(DYNAMIC_PORT_MINIMUM, gateway.createConfiguration().build(), this.service.getRoot());
            PortMapping mapping = awaitMapping(mapper, gateway);

            Assertions.assertEquals(MappingProtocol.NAT_PMP, mapping.getProtocol());
            Assertions.assertEquals(new InetSocketAddress(EXTERNAL, DYNAMIC_PORT_MINIMUM), mapping.getExternalAddress());

            mapper.close();

            Assertions.assertEquals(List.of(LEASE_SECONDS, 0), gateway.getRequestedLifetimes(MappingProtocol.NAT_PMP));
        }
    }

    @Test
    void pcp_maps_when_the_server_answers_nat_pmp_with_version_2() throws IOException, InterruptedException {
        try (GatewayScenario gateway = GatewayScenario.open(EXTERNAL)) {
            gateway.setNatPmpAnswer(GatewayScenario.NatPmpAnswer.PCP_ONLY);
            gateway.setResultCode(NOT_AUTHORIZED);

            try (PortMapper mapper = PortMapper.start(DYNAMIC_PORT_MINIMUM, gateway.createConfiguration().build(), this.service.getRoot())) {
                await(mapper, gateway, () -> mapper.getState() != PortMappingState.STARTING, "the mapper settles");

                Assertions.assertEquals(PortMappingState.NOT_AVAILABLE, mapper.getState());
                Assertions.assertEquals("PCP: error 2, NAT-PMP: PCP only, UPnP: no device", mapper.findProblem());
            }

            gateway.setResultCode(0);

            try (PortMapper mapper = PortMapper.start(DYNAMIC_PORT_MINIMUM, gateway.createConfiguration().build(), this.service.getRoot())) {
                Assertions.assertEquals(MappingProtocol.PCP, awaitMapping(mapper, gateway).getProtocol());
            }
        }
    }

    @Test
    void unsupported_version_and_refusals_are_reported_per_protocol() throws IOException, InterruptedException {
        try (GatewayScenario gateway = GatewayScenario.open(EXTERNAL)) {
            gateway.setPcpAnswer(GatewayScenario.PcpAnswer.OLD_VERSION);
            gateway.setResultCode(NOT_AUTHORIZED);

            try (PortMapper mapper = PortMapper.start(DYNAMIC_PORT_MINIMUM, gateway.createConfiguration().build(), this.service.getRoot())) {
                await(mapper, gateway, () -> mapper.getState() != PortMappingState.STARTING, "the mapper settles");

                Assertions.assertEquals(PortMappingState.NOT_AVAILABLE, mapper.getState());
                Assertions.assertNull(mapper.findMapping());
                Assertions.assertEquals("PCP: unsupported version 1, NAT-PMP: error 2, UPnP: no device", mapper.findProblem());
            }
        }
    }

    @Test
    void a_gateway_that_does_not_answer_leaves_the_port_unmapped() throws IOException, InterruptedException {
        try (GatewayScenario gateway = openSilentGateway();
             PortMapper mapper = PortMapper.start(DYNAMIC_PORT_MINIMUM, gateway.createConfiguration().build(), this.service.getRoot())) {
            await(mapper, gateway, () -> mapper.getState() != PortMappingState.STARTING, "the mapper settles");

            Assertions.assertEquals(PortMappingState.NOT_AVAILABLE, mapper.getState());
            Assertions.assertEquals("PCP: no answer, NAT-PMP: no answer, UPnP: no device", mapper.findProblem());
            Assertions.assertTrue(gateway.getDatagramCount() > 4, "the requests and searches are resent");
        }
    }

    @Test
    void a_carrier_grade_nat_address_is_skipped_and_released() throws IOException, InterruptedException {
        try (GatewayScenario gateway = GatewayScenario.open(CARRIER_GRADE_EXTERNAL);
             PortMapper mapper = PortMapper.start(DYNAMIC_PORT_MINIMUM, gateway.createConfiguration().build(), this.service.getRoot())) {
            await(mapper, gateway, () -> mapper.getState() != PortMappingState.STARTING, "the mapper settles");

            Assertions.assertEquals(PortMappingState.SKIPPED, mapper.getState());
            Assertions.assertNull(mapper.findMapping());
            Assertions.assertEquals(List.of(LEASE_SECONDS, 0), gateway.getRequestedLifetimes(MappingProtocol.PCP));
        }
    }

    @Test
    void a_private_external_address_is_skipped_before_mapping() throws IOException, InterruptedException {
        try (GatewayScenario gateway = GatewayScenario.open(PRIVATE_EXTERNAL)) {
            gateway.setPcpAnswer(GatewayScenario.PcpAnswer.SILENT);

            try (PortMapper mapper = PortMapper.start(DYNAMIC_PORT_MINIMUM, gateway.createConfiguration().build(), this.service.getRoot())) {
                await(mapper, gateway, () -> mapper.getState() != PortMappingState.STARTING, "the mapper settles");

                Assertions.assertEquals(PortMappingState.SKIPPED, mapper.getState());
                Assertions.assertEquals(List.of(), gateway.getRequestedLifetimes(MappingProtocol.NAT_PMP), "NAT-PMP reports the address first");
            }
        }
    }

    @Test
    void a_later_observed_address_that_differs_skips_and_releases_the_kept_mapping() throws IOException, InterruptedException {
        try (GatewayScenario gateway = GatewayScenario.open(EXTERNAL);
             PortMapper mapper = PortMapper.start(DYNAMIC_PORT_MINIMUM, gateway.createConfiguration().build(), this.service.getRoot())) {
            PortMapping mapping = awaitMapping(mapper, gateway);

            mapper.checkObservedAddress(OTHER_PRIVATE);
            mapper.checkObservedAddress(EXTERNAL);

            Assertions.assertSame(mapping, mapper.findMapping(), "a private or equal observed address keeps the mapping");

            mapper.checkObservedAddress(OTHER_PUBLIC);

            Assertions.assertNull(mapper.findMapping());
            Assertions.assertEquals(PortMappingState.SKIPPED, mapper.getState());
            awaitLifetimes(mapper, gateway, MappingProtocol.PCP, List.of(LEASE_SECONDS, 0)::equals, "the mapping is released");
        }
    }

    @Test
    void no_mapping_is_offered_before_a_node_observed_its_address() throws IOException, InterruptedException {
        try (GatewayScenario gateway = GatewayScenario.open(EXTERNAL);
             PortMapper mapper = PortMapper.start(DYNAMIC_PORT_MINIMUM, gateway.createConfiguration().build(), this.service.getRoot())) {
            awaitLifetimes(mapper, gateway, MappingProtocol.PCP, List.of(LEASE_SECONDS)::equals, "the router maps the port");
            Thread.sleep(QUIET_MILLIS);

            Assertions.assertEquals(PortMappingState.STARTING, mapper.getState());
            Assertions.assertNull(mapper.findMapping());

            mapper.checkObservedAddress(OTHER_PRIVATE);

            Assertions.assertNull(mapper.findMapping(), "an observed address that is not public chooses nothing");

            mapper.checkObservedAddress(EXTERNAL);

            Assertions.assertEquals(new InetSocketAddress(EXTERNAL, DYNAMIC_PORT_MINIMUM), awaitMapping(mapper, gateway).getExternalAddress());
            Assertions.assertEquals(PortMappingState.MAPPED, mapper.getState());
        }
    }

    @Test
    void only_the_mapping_at_the_observed_address_is_kept_among_routers() throws IOException, InterruptedException {
        try (GatewayScenario first = GatewayScenario.open(EXTERNAL);
             GatewayScenario second = GatewayScenario.open(OTHER_PUBLIC)) {
            List<InetSocketAddress> gateways = List.of(first.getAddress(), second.getAddress());
            PortMappingConfiguration configuration = first.createConfiguration().setGateways(gateways).build();

            try (PortMapper mapper = PortMapper.start(DYNAMIC_PORT_MINIMUM, configuration, this.service.getRoot())) {
                awaitLifetimes(mapper, first, MappingProtocol.PCP, lifetimes -> !lifetimes.isEmpty(), "the first router maps the port");
                awaitLifetimes(mapper, second, MappingProtocol.PCP, lifetimes -> !lifetimes.isEmpty(), "the second router maps the port");
                mapper.checkObservedAddress(OTHER_PUBLIC);
                await(mapper, second, () -> mapper.getState() != PortMappingState.STARTING, "the mapper chooses");

                PortMapping mapping = mapper.findMapping();

                Assertions.assertNotNull(mapping);
                Assertions.assertEquals(new InetSocketAddress(OTHER_PUBLIC, DYNAMIC_PORT_MINIMUM), mapping.getExternalAddress());
                awaitLifetimes(mapper, first, MappingProtocol.PCP, List.of(LEASE_SECONDS, 0)::equals, "the other router's mapping is released");
                Assertions.assertEquals(List.of(LEASE_SECONDS), second.getRequestedLifetimes(MappingProtocol.PCP), "the kept mapping stays");
            }

            Assertions.assertEquals(List.of(LEASE_SECONDS, 0), second.getRequestedLifetimes(MappingProtocol.PCP),
                                    "the close releases the kept mapping");
        }
    }

    @Test
    void the_preferred_protocol_is_kept_when_two_routers_map_the_observed_address() throws IOException, InterruptedException {
        try (GatewayScenario first = GatewayScenario.open(EXTERNAL);
             GatewayScenario second = GatewayScenario.open(EXTERNAL)) {
            List<InetSocketAddress> gateways = List.of(second.getAddress(), first.getAddress());
            PortMappingConfiguration configuration = second.createConfiguration().setGateways(gateways).build();

            first.setNatPmpAnswer(GatewayScenario.NatPmpAnswer.SILENT);
            second.setPcpAnswer(GatewayScenario.PcpAnswer.SILENT);

            try (PortMapper mapper = PortMapper.start(DYNAMIC_PORT_MINIMUM, configuration, this.service.getRoot())) {
                Assertions.assertEquals(MappingProtocol.PCP, awaitMapping(mapper, first).getProtocol());
                awaitLifetimes(mapper, second, MappingProtocol.NAT_PMP, List.of(LEASE_SECONDS, 0)::equals,
                               "the NAT-PMP mapping at the other router is released");
            }
        }
    }

    @Test
    void no_mapping_is_kept_when_none_maps_the_observed_address() throws IOException, InterruptedException {
        try (GatewayScenario gateway = GatewayScenario.open(EXTERNAL);
             PortMapper mapper = PortMapper.start(DYNAMIC_PORT_MINIMUM, gateway.createConfiguration().build(), this.service.getRoot())) {
            mapper.checkObservedAddress(OTHER_PUBLIC);
            await(mapper, gateway, () -> mapper.getState() != PortMappingState.STARTING, "the mapper chooses");

            Assertions.assertEquals(PortMappingState.SKIPPED, mapper.getState());
            Assertions.assertNull(mapper.findMapping());
            awaitLifetimes(mapper, gateway, MappingProtocol.PCP, List.of(LEASE_SECONDS, 0)::equals, "the mapping is released");
        }
    }

    @Test
    void upnp_maps_renews_and_deletes_the_port() throws IOException, InterruptedException {
        try (GatewayScenario gateway = openSilentGateway();
             UpnpDeviceScenario device = UpnpDeviceScenario.open(EXTERNAL, UpnpDeviceScenario.VERSION_1_SERVICE)) {
            PortMappingConfiguration configuration = gateway.createConfiguration()
                                                            .setSearchAddress(device.getSearchAddress())
                                                            .setLeaseSeconds(SHORT_LEASE_SECONDS)
                                                            .build();
            PortMapper mapper = PortMapper.start(DYNAMIC_PORT_MINIMUM, configuration, this.service.getRoot());
            PortMapping mapping = awaitMapping(mapper, gateway);

            Assertions.assertEquals(MappingProtocol.UPNP, mapping.getProtocol());
            Assertions.assertEquals(new InetSocketAddress(EXTERNAL, DYNAMIC_PORT_MINIMUM), mapping.getExternalAddress());
            await(mapper, gateway, () -> device.getCalls("AddPortMapping").size() >= 2, "the mapping is renewed");

            UpnpDeviceScenario.SoapCall added = device.getCalls("AddPortMapping").getFirst();

            Assertions.assertEquals(CLIENT, added.getArgument("NewInternalClient"));
            Assertions.assertEquals(PortMappingConfiguration.DEFAULT_DESCRIPTION, added.getArgument("NewPortMappingDescription"));
            Assertions.assertEquals("UDP", added.getArgument("NewProtocol"));
            Assertions.assertEquals(Integer.toString(SHORT_LEASE_SECONDS), added.getArgument("NewLeaseDuration"));

            mapper.close();

            Assertions.assertEquals(List.of(), device.getExternalPorts(), "the close deletes the mapping");
        }
    }

    @Test
    void upnp_conflict_moves_to_another_port_on_version_1() throws IOException, InterruptedException {
        try (GatewayScenario gateway = openSilentGateway();
             UpnpDeviceScenario device = UpnpDeviceScenario.open(EXTERNAL, UpnpDeviceScenario.VERSION_1_SERVICE)) {
            device.addConflictPort(DYNAMIC_PORT_MINIMUM);

            try (PortMapper mapper = PortMapper.start(DYNAMIC_PORT_MINIMUM,
                                                      gateway.createConfiguration().setSearchAddress(device.getSearchAddress()).build(),
                                                      this.service.getRoot())) {
                int port = awaitMapping(mapper, gateway).getExternalAddress().getPort();

                Assertions.assertNotEquals(DYNAMIC_PORT_MINIMUM, port);
                Assertions.assertTrue(port >= DYNAMIC_PORT_MINIMUM, "the other port is a dynamic port: " + port);
                Assertions.assertEquals(List.of(port), device.getExternalPorts());
            }
        }
    }

    @Test
    void upnp_conflict_takes_the_reserved_port_on_version_2() throws IOException, InterruptedException {
        try (GatewayScenario gateway = openSilentGateway();
             UpnpDeviceScenario device = UpnpDeviceScenario.open(EXTERNAL, UpnpDeviceScenario.VERSION_2_SERVICE)) {
            device.addConflictPort(DYNAMIC_PORT_MINIMUM);
            device.setReservedPort(RESERVED_PORT);

            try (PortMapper mapper = PortMapper.start(DYNAMIC_PORT_MINIMUM,
                                                      gateway.createConfiguration().setSearchAddress(device.getSearchAddress()).build(),
                                                      this.service.getRoot())) {
                Assertions.assertEquals(RESERVED_PORT, awaitMapping(mapper, gateway).getExternalAddress().getPort());
                Assertions.assertEquals(1, device.getCalls("AddAnyPortMapping").size());
            }

            Assertions.assertEquals(List.of(), device.getExternalPorts());
        }
    }

    @Test
    void upnp_device_with_only_permanent_leases_gets_lease_0() throws IOException, InterruptedException {
        try (GatewayScenario gateway = openSilentGateway();
             UpnpDeviceScenario device = UpnpDeviceScenario.open(EXTERNAL, UpnpDeviceScenario.VERSION_1_SERVICE)) {
            device.setPermanentOnly(true);

            try (PortMapper mapper = PortMapper.start(DYNAMIC_PORT_MINIMUM,
                                                      gateway.createConfiguration().setSearchAddress(device.getSearchAddress()).build(),
                                                      this.service.getRoot())) {
                Assertions.assertTrue(awaitMapping(mapper, gateway).isPermanent());
                Thread.sleep(QUIET_MILLIS);
                Assertions.assertEquals(2, device.getCalls("AddPortMapping").size(), "a permanent mapping is not renewed");
            }

            Assertions.assertEquals(List.of(), device.getExternalPorts(), "the close deletes the permanent mapping");
        }
    }

    @Test
    void upnp_removes_leftover_mappings_of_this_computer_whose_port_is_free() throws IOException, InterruptedException {
        int freePort;

        try (DatagramSocket probe = new DatagramSocket(0)) {
            freePort = probe.getLocalPort();
        }

        try (GatewayScenario gateway = openSilentGateway();
             UpnpDeviceScenario device = UpnpDeviceScenario.open(EXTERNAL, UpnpDeviceScenario.VERSION_1_SERVICE);
             DatagramSocket held = new DatagramSocket(0)) {
            device.addEntry(freePort, freePort, CLIENT, PortMappingConfiguration.DEFAULT_DESCRIPTION);
            device.addEntry(held.getLocalPort(), held.getLocalPort(), CLIENT, PortMappingConfiguration.DEFAULT_DESCRIPTION);
            device.addEntry(freePort + 1, freePort + 1, CLIENT, "Other program");
            device.addEntry(freePort + 2, freePort + 2, "192.168.1.20", PortMappingConfiguration.DEFAULT_DESCRIPTION);

            try (PortMapper mapper = PortMapper.start(DYNAMIC_PORT_MINIMUM,
                                                      gateway.createConfiguration().setSearchAddress(device.getSearchAddress()).build(),
                                                      this.service.getRoot())) {
                awaitMapping(mapper, gateway);

                Assertions.assertEquals(List.of(held.getLocalPort(), freePort + 1, freePort + 2, DYNAMIC_PORT_MINIMUM), device.getExternalPorts(),
                                        "only the leftover of this computer whose port is free is removed");
            }
        }
    }

    @Test
    void pcp_is_preferred_when_upnp_answers_too() throws IOException, InterruptedException {
        try (GatewayScenario gateway = GatewayScenario.open(EXTERNAL);
             UpnpDeviceScenario device = UpnpDeviceScenario.open(EXTERNAL, UpnpDeviceScenario.VERSION_1_SERVICE)) {
            try (PortMapper mapper = PortMapper.start(DYNAMIC_PORT_MINIMUM,
                                                      gateway.createConfiguration().setSearchAddress(device.getSearchAddress()).build(),
                                                      this.service.getRoot())) {
                Assertions.assertEquals(MappingProtocol.PCP, awaitMapping(mapper, gateway).getProtocol());
            }

            Assertions.assertEquals(List.of(), device.getCalls("AddPortMapping"), "one router holds one mapping");
        }
    }

    @Test
    void is_public_address_should_refuse_private_carrier_grade_and_special_addresses() {
        Assertions.assertTrue(PortMapper.isPublicAddress(EXTERNAL));
        Assertions.assertTrue(PortMapper.isPublicAddress(InetAddress.ofLiteral("100.128.0.1")));

        for (String address : List.of("10.1.2.3", "172.16.0.1", "192.168.0.1", "100.64.0.1", "100.127.255.254", "127.0.0.1", "169.254.1.1",
                                      "0.0.0.0", "239.255.255.250", "::1")) {
            Assertions.assertFalse(PortMapper.isPublicAddress(InetAddress.ofLiteral(address)), address);
        }
    }
}
