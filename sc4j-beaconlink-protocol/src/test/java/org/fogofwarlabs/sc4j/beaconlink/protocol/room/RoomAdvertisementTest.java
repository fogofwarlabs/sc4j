package org.fogofwarlabs.sc4j.beaconlink.protocol.room;

import org.fogofwarlabs.sc4j.beaconlink.protocol.coordinate.NetworkCoordinate;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.IdentityKeyPair;
import org.fogofwarlabs.sc4j.beaconlink.protocol.message.NodeEndpoint;
import org.fogofwarlabs.sc4j.beaconlink.protocol.topic.TopicKey;
import org.fogofwarlabs.sc4j.beaconlink.protocol.topic.TopicKind;
import org.fogofwarlabs.sc4j.beaconlink.protocol.wire.WireReader;
import org.fogofwarlabs.sc4j.beaconlink.protocol.wire.WireWriter;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.security.SecureRandom;
import java.util.List;

/**
 * Tests that a signed {@link RoomAdvertisement} reads back unchanged, detects changed bytes, has the documented largest length and refuses
 * invalid descriptions.
 */
final class RoomAdvertisementTest {
    private static final int HOME_NODE_PORT = 7455;

    private static final long ROOM_NUMBER = 7L;
    private static final long SEQUENCE = 3L;
    private static final long EXPIRY_MILLIS = 1_800_000_600_000L;
    private static final int CAPACITY = 4;
    private static final @NotNull TopicKey TOPIC = TopicKey.of(TopicKind.MOD, "duel-mod");
    private static final long CONNECTION = 0x0A0B0C0D0E0F1011L;
    private static final byte @NotNull [] MOD_DATA = {1, 2, 0, 6, 64};

    private static @NotNull RoomAdvertisement read(byte @NotNull [] bytes) {
        WireReader reader = new WireReader(bytes, 0, bytes.length);
        RoomAdvertisement advertisement = RoomAdvertisement.read(reader);

        Assertions.assertNotNull(advertisement);
        Assertions.assertTrue(reader.isComplete());

        return advertisement;
    }

    private static byte @NotNull [] write(@NotNull RoomAdvertisement advertisement) {
        WireWriter writer = new WireWriter(RoomAdvertisement.MAXIMUM_ENCODED_LENGTH);

        advertisement.write(writer);

        return writer.toByteArray();
    }


    @Test
    void advertisement_reads_back_unchanged_with_a_valid_host_signature() {
        IdentityKeyPair host = IdentityKeyPair.generate(new SecureRandom());
        AdvertisedRoomBody description = new AdvertisedRoomBody(ModFingerprint.of(new byte[]{1, 2, 3}),
                                                                "Duel at noon", "Crossing",
                                                                1, CAPACITY,
                                                                MOD_DATA);
        NetworkCoordinate coordinate = new NetworkCoordinate(new double[]{-3.0, 15.0, 120.0}, 4.0);
        RoomAdvertisement advertisement = RoomAdvertisement.signPublication(host, CONNECTION, TOPIC, ROOM_NUMBER, SEQUENCE, EXPIRY_MILLIS,
                                                                            description, List.of(), coordinate);
        byte[] bytes = write(advertisement);
        RoomAdvertisement read = read(bytes);

        Assertions.assertEquals(advertisement, read);
        Assertions.assertEquals(bytes.length, read.getEncodedLength());
        Assertions.assertTrue(read.isSignatureValid());
        Assertions.assertFalse(read.isWithdrawn());
        Assertions.assertEquals(TOPIC, read.getTopic());
        Assertions.assertEquals(new RoomKey(host.getPublicKey(), CONNECTION, ROOM_NUMBER), read.getKey());
        Assertions.assertEquals(SEQUENCE, read.getSequence());
        Assertions.assertEquals(EXPIRY_MILLIS, read.getExpiryMillis());
        Assertions.assertEquals("Duel at noon", read.getDescription().getRoomName());
        Assertions.assertEquals("Crossing", read.getDescription().getMapName());
        Assertions.assertEquals(CAPACITY, read.getDescription().getCapacity());
        Assertions.assertArrayEquals(MOD_DATA, read.getDescription().getModData());
        Assertions.assertEquals(coordinate, read.findCoordinate());

        RoomAdvertisement withdrawal = RoomAdvertisement.signWithdrawal(host, CONNECTION, TOPIC, ROOM_NUMBER, SEQUENCE + 1, EXPIRY_MILLIS,
                                                                        description, List.of());

        Assertions.assertTrue(read(write(withdrawal)).isWithdrawn());
        Assertions.assertNull(read(write(withdrawal)).findCoordinate());
        Assertions.assertTrue(read(write(withdrawal)).isSignatureValid());
        Assertions.assertEquals(advertisement.getRecordId(), read.getRecordId());
        Assertions.assertNotEquals(advertisement.getRecordId(), withdrawal.getRecordId());
    }

    @Test
    void private_started_room_reads_back_with_its_join_key() {
        IdentityKeyPair host = IdentityKeyPair.generate(new SecureRandom());
        byte[] joinKey = new byte[AdvertisedRoomBody.JOIN_KEY_LENGTH];

        joinKey[0] = 5;

        AdvertisedRoomBody description = new AdvertisedRoomBody(ModFingerprint.of(new byte[]{4}),
                                                                "Private duel", "Rowan#1a2b3c", "Crossing",
                                                                1, CAPACITY,
                                                                true, joinKey,
                                                                MOD_DATA);
        byte[] bytes = write(RoomAdvertisement.signPublication(host, CONNECTION, TOPIC, ROOM_NUMBER, SEQUENCE, EXPIRY_MILLIS,
                                                               description, List.of(), null));
        AdvertisedRoomBody read = read(bytes).getDescription();
        AdvertisedRoomBody open = new AdvertisedRoomBody(ModFingerprint.of(new byte[]{4}), "Open duel", "Crossing", 1, CAPACITY, MOD_DATA);

        Assertions.assertEquals("Rowan#1a2b3c", read.getHostName());
        Assertions.assertTrue(read.isPrivate());
        Assertions.assertTrue(read.isStarted());
        Assertions.assertArrayEquals(joinKey, read.findJoinKey());
        Assertions.assertArrayEquals(MOD_DATA, read.getModData());
        Assertions.assertEquals(bytes.length, read(bytes).getEncodedLength());
        Assertions.assertEquals("", open.getHostName());
        Assertions.assertFalse(open.isPrivate());
        Assertions.assertFalse(open.isStarted());
        Assertions.assertNull(open.findJoinKey());
    }

    @Test
    void any_changed_byte_breaks_the_signature_or_the_decoding() {
        IdentityKeyPair host = IdentityKeyPair.generate(new SecureRandom());
        AdvertisedRoomBody description = new AdvertisedRoomBody(ModFingerprint.of(new byte[]{9}), "Room", "Map", 0, 2);
        byte[] bytes = write(RoomAdvertisement.signPublication(host, CONNECTION, TOPIC, ROOM_NUMBER, SEQUENCE, EXPIRY_MILLIS,
                                                               description, List.of(), NetworkCoordinate.ORIGIN));

        for (int index = 0; index < bytes.length; index++) {
            byte[] changed = bytes.clone();

            changed[index] ^= 0x10;

            WireReader reader = new WireReader(changed, 0, changed.length);
            RoomAdvertisement advertisement = RoomAdvertisement.read(reader);

            Assertions.assertTrue(advertisement == null || !reader.isComplete() || !advertisement.isSignatureValid(), "byte " + index);
        }

        for (int length = 0; length < bytes.length; length++) {
            WireReader reader = new WireReader(bytes, 0, length);

            Assertions.assertNull(RoomAdvertisement.read(reader), "length " + length);
        }
    }

    @Test
    void largest_advertisement_has_the_documented_length() {
        IdentityKeyPair host = IdentityKeyPair.generate(new SecureRandom());
        String name = "n".repeat(AdvertisedRoomBody.MAXIMUM_NAME_LENGTH);
        AdvertisedRoomBody description = new AdvertisedRoomBody(ModFingerprint.of(new byte[ModFingerprint.MAXIMUM_LENGTH]),
                                                                name, name, name,
                                                                AdvertisedRoomBody.MAXIMUM_CAPACITY, AdvertisedRoomBody.MAXIMUM_CAPACITY,
                                                                true, new byte[AdvertisedRoomBody.JOIN_KEY_LENGTH],
                                                                new byte[AdvertisedRoomBody.MAXIMUM_MOD_DATA_LENGTH]);
        NodeEndpoint homeNode = new NodeEndpoint(host.getPublicKey(), new InetSocketAddress(InetAddress.ofLiteral("2001:db8::1"), HOME_NODE_PORT));
        RoomAdvertisement advertisement = RoomAdvertisement.signPublication(host, CONNECTION, TOPIC, RoomKey.MAXIMUM_NUMBER,
                                                                            RoomAdvertisement.MAXIMUM_SEQUENCE, Long.MAX_VALUE, description,
                                                                            List.of(homeNode, homeNode, homeNode), NetworkCoordinate.ORIGIN);

        Assertions.assertEquals(RoomAdvertisement.MAXIMUM_ENCODED_LENGTH, advertisement.getEncodedLength());
        Assertions.assertEquals(advertisement, read(write(advertisement)));
    }

    @Test
    void description_should_refuse_values_out_of_range() {
        ModFingerprint fingerprint = ModFingerprint.of(new byte[]{1});
        String longName = "n".repeat(AdvertisedRoomBody.MAXIMUM_NAME_LENGTH + 1);

        Assertions.assertThrows(IllegalArgumentException.class, () -> new AdvertisedRoomBody(fingerprint, "", "Map", 0, 1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new AdvertisedRoomBody(fingerprint, longName, "Map", 0, 1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new AdvertisedRoomBody(fingerprint, "Room", "Map", 3, 2));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new AdvertisedRoomBody(fingerprint, "Room", "Map", 0, 0));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new AdvertisedRoomBody(fingerprint, "Room", "Map", 0, 1,
                                                             new byte[AdvertisedRoomBody.MAXIMUM_MOD_DATA_LENGTH + 1]));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new AdvertisedRoomBody(fingerprint, "Room", "", "Map", 0, 1, false, new byte[1], new byte[0]));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new AdvertisedRoomBody(fingerprint, "Room", longName, "Map", 0, 1, false, null, new byte[0]));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ModFingerprint.of(new byte[0]));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ModFingerprint.of(new byte[ModFingerprint.MAXIMUM_LENGTH + 1]));
    }
}
