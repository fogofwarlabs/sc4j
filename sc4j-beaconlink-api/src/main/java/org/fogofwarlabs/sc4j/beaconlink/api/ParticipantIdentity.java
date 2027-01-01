package org.fogofwarlabs.sc4j.beaconlink.api;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.DataOutput;
import java.io.IOException;

/**
 * Identifies what a Beacon.Link participant runs, as its registrations, rooms and presence show it: the run of a mod with its
 * {@link SessionIdentity}, whose rooms others can join, or the launcher, which shows its account in the community and hosts no rooms.
 * <p>
 * The wire form ({@link #write}), the fingerprint of the participant's registrations and rooms: the session identity of a mod's run in its wire
 * form; the launcher's id and version as modified UTF-8 strings ({@link DataOutput#writeUTF}).
 */
public final class ParticipantIdentity {
    /**
     * The id a launcher's presence shows in place of a mod id.
     */
    private static final @NotNull String LAUNCHER_ID = "sc4j-launcher";

    /**
     * Creates a {@link ParticipantIdentity} instance of a mod's run.
     *
     * @param session the run's session identity
     * @return the created {@link ParticipantIdentity} instance
     */
    public static @NotNull ParticipantIdentity of(@NotNull SessionIdentity session) {
        return new ParticipantIdentity(session.getModId(), session.getModVersion(), session);
    }

    /**
     * Creates a {@link ParticipantIdentity} instance of the launcher.
     *
     * @param version the launcher's version
     * @return the created {@link ParticipantIdentity} instance
     */
    public static @NotNull ParticipantIdentity ofLauncher(@NotNull SemanticVersion version) {
        return new ParticipantIdentity(LAUNCHER_ID, version, null);
    }

    /**
     * Tests whether the id a presence shows is the launcher's.
     *
     * @param id the id the presence shows, a mod id or the launcher's
     * @return {@code true} if the id is the launcher's, {@code false} otherwise
     */
    public static boolean isLauncherId(@NotNull String id) {
        return LAUNCHER_ID.equals(id);
    }


    private final @NotNull String id;
    private final @NotNull SemanticVersion version;
    private final @Nullable SessionIdentity session;

    /**
     * Creates a {@link ParticipantIdentity} instance.
     *
     * @param id      the id the participant shows, the mod id or the launcher's
     * @param version the version of the mod or of the launcher
     * @param session the session identity of the mod's run, or {@code null} for the launcher
     */
    private ParticipantIdentity(@NotNull String id, @NotNull SemanticVersion version, @Nullable SessionIdentity session) {
        this.id      = id;
        this.version = version;
        this.session = session;
    }

    /**
     * @return the id the participant shows: the mod id of a mod's run, the launcher's id otherwise; the rooms of a mod's run are in its topic
     */
    public @NotNull String getId() {
        return this.id;
    }

    /**
     * @return the version of the mod or of the launcher
     */
    public @NotNull SemanticVersion getVersion() {
        return this.version;
    }

    /**
     * @return the session identity of the mod's run, which guests of its rooms must share, or {@code null} for the launcher
     */
    public @Nullable SessionIdentity findSession() {
        return this.session;
    }

    /**
     * @return {@code true} if the participant is the launcher, {@code false} if it is a mod's run
     */
    public boolean isLauncher() {
        return this.session == null;
    }


    /**
     * Writes the identity in its wire form.
     *
     * @param output the output
     * @throws IOException if the output cannot be written or the session identity has no wire form
     */
    public void write(@NotNull DataOutput output) throws IOException {
        if (this.session != null) {
            this.session.write(output);
        } else {
            output.writeUTF(this.id);
            output.writeUTF(this.version.toString());
        }
    }

    /**
     * Describes the identity on one line for logs and messages.
     *
     * @return the session identity's description for a mod's run, the launcher's id and version otherwise
     */
    public @NotNull String describe() {
        return this.session != null ? this.session.describe() : this.id + " " + this.version;
    }

    /**
     * @return the description of the identity ({@link #describe()}), for logs
     */
    @Override
    public @NotNull String toString() {
        return this.describe();
    }
}
