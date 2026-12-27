package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Holds the local snapshot parts added to one game while it runs, such as a part of the client that exists only while a screen shows the game,
 * and writes them into the local section of the game's state snapshots after the parts the game registered while its systems attached.
 * <p>
 * Each part is written with its name and the length of its values. A restore reads the values of each part the snapshot holds into the added
 * part of the same name. It skips the values of a part that is no longer added, and a part added after the capture keeps its values.
 * <p>
 * Determinism contract: as {@link LocalSnapshotContributor}. The parts are not thread-safe.
 */
public final class LocalSnapshotParts implements LocalSnapshotContributor {
    /**
     * The fewest bytes one part takes in the local section: the length of its name, then the length of its values.
     */
    private static final int PART_SNAPSHOT_SIZE = 2 * Integer.BYTES;

    private final @NotNull SnapshotSubject game;

    private final @NotNull List<@NotNull String> names;
    private final @NotNull List<byte @NotNull []> encodedNames;
    private final @NotNull List<@NotNull LocalSnapshotContributor> parts;

    private final @NotNull StateSnapshotWriter partWriter;

    /**
     * Creates a {@link LocalSnapshotParts} instance without parts.
     *
     * @param game the game whose state snapshots hold the parts
     */
    @ApiStatus.Internal
    public LocalSnapshotParts(@NotNull SnapshotSubject game) {
        this.game = game;

        this.names        = new ArrayList<>();
        this.encodedNames = new ArrayList<>();
        this.parts        = new ArrayList<>();

        this.partWriter = new StateSnapshotWriter();
    }

    /**
     * @return the number of added parts
     */
    public int getCount() {
        return this.parts.size();
    }

    /**
     * Checks whether a part is added, comparing parts by identity.
     *
     * @param part the part
     * @return {@code true} if the part is added, {@code false} otherwise
     */
    public boolean contains(@NotNull LocalSnapshotContributor part) {
        return this.indexOf(part) >= 0;
    }


    /**
     * Adds a part, written into the local section of the next captures under its name.
     *
     * @param name the name of the part, unique among the added parts
     * @param part the part
     * @throws IllegalArgumentException if the part or a part of the name is added already
     */
    public void add(@NotNull String name, @NotNull LocalSnapshotContributor part) {
        if (this.indexOf(part) >= 0) {
            throw Exceptions.newIllegalArgumentException("The local snapshot part {0} is added already.", name);
        }

        if (this.names.contains(name)) {
            throw Exceptions.newIllegalArgumentException("A local snapshot part named {0} is added already.", name);
        }

        this.names.add(name);
        this.encodedNames.add(name.getBytes(StandardCharsets.UTF_8));
        this.parts.add(part);
    }

    /**
     * Removes a part; the next captures leave it out. A part that is not added changes nothing.
     *
     * @param part the part
     */
    public void remove(@NotNull LocalSnapshotContributor part) {
        int index = this.indexOf(part);

        if (index < 0) {
            return;
        }

        this.names.remove(index);
        this.encodedNames.remove(index);
        this.parts.remove(index);
    }

    /**
     * Writes the local values of this part into the local section of a state snapshot: the number of parts, then the name and the values of each
     * part in the order they were added.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
        StateSnapshotWriter values = this.partWriter;

        writer.writeInt(this.parts.size());

        for (int index = 0; index < this.parts.size(); index++) {
            values.reset(this.game.getTypes());
            this.parts.get(index).writeLocalSnapshot(values);

            writer.writeBytes(this.encodedNames.get(index));
            writer.writeInt(values.getLength());
            writer.writeByteRange(values.getBuffer(), 0, values.getLength());
        }
    }

    /**
     * Reads the local values of this part back from the local section of a state snapshot: the values of each written part into the added part of
     * its name. The values of a part that is not added are skipped.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the local section ends early or the values of a part do not fit it
     */
    @Override
    public void readLocalSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        int count = reader.readCount(PART_SNAPSHOT_SIZE);

        for (int partIndex = 0; partIndex < count; partIndex++) {
            String name = new String(reader.readByteArray(), StandardCharsets.UTF_8);
            byte[] values = reader.readByteArray();
            int index = this.names.indexOf(name);

            if (index < 0) {
                continue;
            }

            StateSnapshotReader partReader = new StateSnapshotReader(reader.getTypes(), StateSnapshot.listPlayers(this.game), values, values.length);

            this.parts.get(index).readLocalSnapshot(partReader);

            if (!partReader.isFinished()) {
                throw Exceptions.newIOException("The local snapshot part {0} holds values the part does not read.", name);
            }
        }
    }

    /**
     * Finds the index of an added part, comparing parts by identity.
     */
    private int indexOf(@NotNull LocalSnapshotContributor part) {
        for (int index = 0; index < this.parts.size(); index++) {
            if (this.parts.get(index) == part) {
                return index;
            }
        }

        return -1;
    }
}
