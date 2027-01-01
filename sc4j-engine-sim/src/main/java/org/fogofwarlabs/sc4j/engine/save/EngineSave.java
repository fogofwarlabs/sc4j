package org.fogofwarlabs.sc4j.engine.save;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.engine.file.GameFileSummary;
import org.fogofwarlabs.sc4j.engine.file.SavedGame;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.List;

/**
 * Holds one saved game of the engine save format ({@link EngineSaveFormat}): the session identity of the mod that saved it, the setup of the game,
 * the members of its session, the time it was saved and its state snapshot. A game created from {@link #getSetup()} takes the saved state with
 * {@link #restore}.
 * <p>
 * A saved game is immutable.
 */
public final class EngineSave implements SavedGame {
    private final @NotNull SessionIdentity identity;
    private final @NotNull GameSetup setup;

    private final @NotNull List<GameFileSummary.@NotNull Member> members;
    private final long savingMillis;

    private final @NotNull StateSnapshot snapshot;

    /**
     * Creates an {@link EngineSave} instance.
     *
     * @param identity     the session identity of the mod that saved the game
     * @param setup        the setup of the game
     * @param members      the members of the game's session in session order, copied
     * @param savingMillis the time the game was saved in milliseconds since the epoch, or {@link GameFileSummary#NO_RECORDING_TIME}
     * @param snapshot     the state of the game when it was saved
     */
    EngineSave(@NotNull SessionIdentity identity, @NotNull GameSetup setup,
               @NotNull List<GameFileSummary.@NotNull Member> members, long savingMillis,
               @NotNull StateSnapshot snapshot) {
        this.identity = identity;
        this.setup    = setup;

        this.members      = List.copyOf(members);
        this.savingMillis = savingMillis;

        this.snapshot = snapshot;
    }

    /**
     * @return the session identity of the mod that saved the game
     */
    public @NotNull SessionIdentity getIdentity() {
        return this.identity;
    }

    /**
     * @return the setup the game was created from
     */
    @Override
    public @NotNull GameSetup getSetup() {
        return this.setup;
    }

    /**
     * @return the members of the game's session in session order, empty for a game without session
     */
    public @NotNull List<GameFileSummary.@NotNull Member> getMembers() {
        return this.members;
    }

    /**
     * @return the time the game was saved in milliseconds since the epoch, or {@link GameFileSummary#NO_RECORDING_TIME} if the save
     *         holds none
     */
    public long getSavingMillis() {
        return this.savingMillis;
    }

    /**
     * @return the state of the game when it was saved
     */
    public @NotNull StateSnapshot getSnapshot() {
        return this.snapshot;
    }


    /**
     * Restores the saved state into a game created from {@link #getSetup()}, replacing its state.
     * <p>
     * Restores the state snapshot ({@link StateSnapshot#restore}).
     *
     * @param game the game
     * @throws IOException if the saved state does not fit the game or does not reach the saved state hash
     */
    @Override
    public void restore(@NotNull Game game) throws IOException {
        this.snapshot.restore(game);
    }
}
