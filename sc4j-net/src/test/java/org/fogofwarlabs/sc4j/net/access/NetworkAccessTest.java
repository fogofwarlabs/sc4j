package org.fogofwarlabs.sc4j.net.access;

import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.permission.PermissionDeniedException;
import org.fogofwarlabs.sc4j.base.permission.PermissionPrompt;
import org.fogofwarlabs.sc4j.base.permission.PermissionStore;
import org.fogofwarlabs.sc4j.base.work.NoWaitSection;
import org.fogofwarlabs.sc4j.net.LocalInterface;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.net.udp.EndpointSettings;
import org.fogofwarlabs.sc4j.net.udp.UdpDatagramEndpoint;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Tests that every method of {@link NetworkAccess} checks the network permission of the run: the first use asks the user once for all of them, a
 * refusal fails each of them without another question, and a thread that must not wait fails at once while the permission is undecided.
 */
final class NetworkAccessTest {
    private static final @NotNull String HOST = "localhost";
    private static final int PORT = 7;

    private static final @NotNull EndpointSettings SETTINGS = new EndpointSettings.Builder(NetworkAddress.ofLoopback(NetworkAddress.ANY_PORT)).build();

    /**
     * Records the questions and answers all of them the same way.
     */
    private static final class RecordingPrompt implements PermissionPrompt {
        private final @NotNull CompletableFuture<@NotNull List<@NotNull Permission>> answer;
        private final @NotNull List<@NotNull List<@NotNull Permission>> questions;

        private RecordingPrompt(@NotNull CompletableFuture<@NotNull List<@NotNull Permission>> answer) {
            this.answer    = answer;
            this.questions = new ArrayList<>();
        }

        @Override
        public @NotNull CompletableFuture<@NotNull List<@NotNull Permission>> ask(@NotNull List<@NotNull Permission> permissions) {
            this.questions.add(List.copyOf(permissions));

            return this.answer;
        }
    }

    private static @NotNull NetworkAccess createAccess(@NotNull Path folder, @NotNull PermissionPrompt prompt) {
        return new NetworkAccess(new PermissionStore(folder, prompt, Runnable::run));
    }

    private static void assertDenied(@NotNull Executable use) {
        PermissionDeniedException denied = Assertions.assertThrows(PermissionDeniedException.class, use);

        Assertions.assertEquals(Permission.ofNetwork(), denied.getPermission());
    }

    @Test
    void the_first_use_should_ask_once_for_every_method(@TempDir @NotNull Path folder) throws IOException {
        RecordingPrompt prompt = new RecordingPrompt(CompletableFuture.completedFuture(List.of(Permission.ofNetwork())));
        NetworkAccess access = createAccess(folder, prompt);

        Assertions.assertEquals(List.of(), prompt.questions, "creating the access asks nothing");

        try (UdpDatagramEndpoint endpoint = access.openEndpoint(SETTINGS)) {
            Assertions.assertTrue(endpoint.getLocalAddress().isLoopback());
        }

        List<NetworkAddress> addresses = access.findAddresses(HOST, PORT);

        Assertions.assertFalse(addresses.isEmpty());
        Assertions.assertTrue(addresses.stream().allMatch(address -> address.isLoopback() && address.getPort() == PORT));
        Assertions.assertTrue(access.getInterfaces().stream().anyMatch(LocalInterface::isLoopback));
        Assertions.assertFalse(access.getComputerName().isBlank());
        Assertions.assertEquals(List.of(List.of(Permission.ofNetwork())), prompt.questions);
    }

    @Test
    void a_refusal_should_fail_every_method_and_be_asked_once(@TempDir @NotNull Path folder) {
        RecordingPrompt prompt = new RecordingPrompt(CompletableFuture.completedFuture(List.of()));
        NetworkAccess access = createAccess(folder, prompt);

        assertDenied(() -> access.openEndpoint(SETTINGS));
        assertDenied(access::getInterfaces);
        assertDenied(access::getComputerName);
        assertDenied(() -> access.findAddresses(HOST, PORT));

        Assertions.assertEquals(1, prompt.questions.size());
    }

    @Test
    void a_thread_that_must_not_wait_should_use_the_network_only_once_it_is_allowed(@TempDir @NotNull Path folder) throws IOException {
        CompletableFuture<List<Permission>> answer = new CompletableFuture<>();
        NetworkAccess access = createAccess(folder, new RecordingPrompt(answer));

        try (var ignored = NoWaitSection.enter()) {
            assertDenied(access::getInterfaces);
        }

        answer.complete(List.of(Permission.ofNetwork()));

        Assertions.assertFalse(access.getInterfaces().isEmpty(), "a thread that may wait takes the answer");

        try (var ignored = NoWaitSection.enter()) {
            Assertions.assertFalse(access.getInterfaces().isEmpty());
        }
    }
}
