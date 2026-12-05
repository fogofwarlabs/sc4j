package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.net.PeerReachability;
import org.fogofwarlabs.sc4j.net.Reachability;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.*;

/**
 * Tests the peers of a mesh check over a network that refuses some connects and closes connections: each peer is connected on its own, a
 * refused peer stays out of the peers and counts as unreachable until the next call connects it, and a named peer whose connection closed is
 * connected again.
 */
final class MeshCheckTest {
    /**
     * Refuses the connects of its refused peers and holds the reachability of the others.
     */
    private static final class ManualReachability implements PeerReachability<String> {
        private final @NotNull Set<@NotNull String> refused;
        private final @NotNull Map<@NotNull String, @NotNull Reachability> connections;
        private final @NotNull List<@NotNull String> connects;

        ManualReachability() {
            this.refused     = new HashSet<>();
            this.connections = new HashMap<>();
            this.connects    = new ArrayList<>();
        }

        @NotNull Set<@NotNull String> getRefused() {
            return this.refused;
        }

        @NotNull List<@NotNull String> getConnects() {
            return this.connects;
        }

        void setReachability(@NotNull String peer, @NotNull Reachability reachability) {
            this.connections.put(peer, reachability);
        }


        @Override
        public @NotNull Reachability getReachability(@NotNull String peer) {
            return this.connections.getOrDefault(peer, Reachability.UNREACHABLE);
        }

        @Override
        public boolean isRelayed(@NotNull String peer) {
            return false;
        }

        @Override
        public void connect(@NotNull String peer) {
            if (this.refused.contains(peer)) {
                throw Exceptions.newIllegalStateException("The network holds the most connections it allows");
            }

            this.connects.add(peer);
            this.connections.put(peer, Reachability.CONNECTING);
        }

        @Override
        public void keep(@NotNull String peer) {
            this.connect(peer);
        }

        @Override
        public void release(@NotNull String peer) {
        }

        @Override
        public void disconnect(@NotNull String peer) {
            this.connections.remove(peer);
        }
    }

    @Test
    void set_peers_should_connect_the_other_peers_and_keep_a_refused_one_out_until_the_next_call() {
        ManualReachability reachability = new ManualReachability();
        MeshCheck<String> mesh = new MeshCheck<>(reachability);

        reachability.getRefused().add("b");

        Assertions.assertFalse(mesh.setPeers(List.of("a", "b", "c")));
        Assertions.assertEquals(List.of("a", "c"), reachability.getConnects(), "the peers after a refused one are connected all the same");
        Assertions.assertEquals(Set.of("a", "c"), mesh.getPeers());
        Assertions.assertEquals(Set.of("b"), mesh.getRefusedPeers());
        Assertions.assertTrue(mesh.isUnreachable("b"), "a refused peer is unreachable");

        reachability.getRefused().clear();

        Assertions.assertTrue(mesh.setPeers(List.of("a", "b", "c")));
        Assertions.assertEquals(List.of("a", "c", "b"), reachability.getConnects(), "the next call connects the refused peer only");
        Assertions.assertEquals(Set.of(), mesh.getRefusedPeers());
        Assertions.assertFalse(mesh.isUnreachable("b"));
    }

    @Test
    void set_peers_should_connect_a_named_peer_whose_connection_closed_again() {
        ManualReachability reachability = new ManualReachability();
        MeshCheck<String> mesh = new MeshCheck<>(reachability);

        mesh.setPeers(List.of("a", "b"));
        reachability.setReachability("a", Reachability.REACHABLE);
        reachability.setReachability("b", Reachability.UNREACHABLE);

        Assertions.assertEquals(Set.of("a"), mesh.findReachedPeers());
        Assertions.assertTrue(mesh.isUnreachable("b"));

        mesh.setPeers(List.of("a", "b"));

        Assertions.assertEquals(List.of("a", "b", "b"), reachability.getConnects(), "only the peer whose connection closed is connected again");
        Assertions.assertFalse(mesh.isUnreachable("b"));
    }

    @Test
    void set_peers_should_drop_a_known_peer_whose_new_connect_was_refused() {
        ManualReachability reachability = new ManualReachability();
        MeshCheck<String> mesh = new MeshCheck<>(reachability);

        mesh.setPeers(List.of("a"));
        reachability.setReachability("a", Reachability.UNREACHABLE);
        reachability.getRefused().add("a");

        Assertions.assertFalse(mesh.setPeers(List.of("a")));
        Assertions.assertEquals(Set.of(), mesh.getPeers());
        Assertions.assertEquals(Set.of("a"), mesh.getRefusedPeers());

        mesh.disconnectPeers();

        Assertions.assertEquals(Set.of(), mesh.getRefusedPeers());
        Assertions.assertFalse(mesh.isUnreachable("a"));
    }
}
