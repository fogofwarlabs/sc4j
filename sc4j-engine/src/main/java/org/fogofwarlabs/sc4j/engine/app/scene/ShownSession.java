package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.profile.SessionProfile;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.GameStage;
import org.fogofwarlabs.sc4j.engine.session.SimulationEnd;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the game session a scene shows and measures it in the client's profile ({@link SceneClient#getProfile()}) through a
 * {@link SessionProfile} under the update section.
 * <p>
 * A session the scene owns ({@link #open}) is closed when another session replaces it and when the holder closes; a session another owner
 * closes ({@link #openShared}), such as the session of a network game's room, is only held. Each opened session goes on in the same session of
 * the profile until {@link #leave()} or {@link #close()} ends it with the report of the whole session. The holder is used from the thread of
 * the client.
 * <p>
 * The holder shows each opened session on the stage of the client ({@link SceneClient#getStage()}) and leaves the stage when the game is left.
 * <p>
 * A game whose session or pacer can change while it is shown calls {@link #open} or {@link #openShared} in each frame: a call with the held session
 * and the same pacer changes nothing, and a call with another session or pacer of the same game ({@link GameSession#isSameGame}) continues the shown
 * game. One holder can hold all games of a client one after another.
 */
public final class ShownSession implements AutoCloseable {
    private final @NotNull SceneClient client;
    private final @NotNull SessionProfile profile;

    private @Nullable GameSession session;
    private @Nullable GameSession owned;
    private @Nullable SimulationPacer pacer;

    /**
     * Creates a {@link ShownSession} instance that holds no session yet.
     *
     * @param client the client whose profile measures the sessions
     */
    public ShownSession(@NotNull SceneClient client) {
        this.client  = client;
        this.profile = new SessionProfile(client.getProfile(), client.getUpdateSection());

        this.session = null;
        this.owned   = null;
        this.pacer   = null;
    }

    /**
     * @return the held session, or {@code null} before the first session opens and after {@link #close()}
     */
    public @Nullable GameSession findSession() {
        return this.session;
    }

    /**
     * @return the profile that measures the held session
     */
    public @NotNull SessionProfile getProfile() {
        return this.profile;
    }

    /**
     * Holds a session the scene owns and measures it: the session it owned before, if another one, is closed.
     *
     * @param opened the session
     * @param pacer  the pacer of the session's ticks
     */
    public void open(@NotNull GameSession opened, @NotNull SimulationPacer pacer) {
        this.replace(opened, opened, pacer);
    }

    /**
     * Holds a session another owner closes, such as the session of a network game's room, and measures it: the session the scene owned before
     * is closed.
     *
     * @param opened the session
     * @param pacer  the pacer of the session's ticks
     */
    public void openShared(@NotNull GameSession opened, @NotNull SimulationPacer pacer) {
        this.replace(opened, null, pacer);
    }

    /**
     * Leaves the game of the held session: ends the profile's session with the report of the whole session and stops measuring the held session,
     * which stays held. If the stage of the client shows the session, the game is left there ({@link GameStage#leave}). A later {@link #open} or
     * {@link #openShared} of the session shows the game again.
     */
    public void leave() {
        this.profile.end();
        this.leaveStage();
    }

    /**
     * Ends the game of the held session on the stage of the client ({@link GameStage#end}). Does nothing if the stage does not show the held session.
     *
     * @param end the end
     */
    public void end(@NotNull SimulationEnd end) {
        if (this.isShown()) {
            this.client.getStage().end(end);
        }
    }

    /**
     * Leaves the game of the held session ({@link #leave()}), then releases it and closes it if the scene owns it ({@link GameSession#close()}).
     * Another session can be opened after that.
     */
    @Override
    public void close() {
        GameSession current = this.owned;

        this.owned = null;

        this.leave();

        this.session = null;
        this.pacer   = null;

        if (current != null) {
            current.close();
        }
    }

    /**
     * Holds a session, the scene's own or not, closes the session the scene owned before unless it is the new one, measures the session and shows
     * it on the stage of the client. A held session of another game is left on the stage before it is closed. Does nothing if the session is held,
     * measured and shown with the pacer.
     */
    private void replace(@NotNull GameSession opened, @Nullable GameSession ownedSession, @NotNull SimulationPacer pacer) {
        GameSession held = this.session;
        GameSession previous = this.owned;

        if (held == opened && previous == ownedSession && this.pacer == pacer && this.profile.isMeasuring() && this.isShown()) {
            return;
        }

        if (held != null && !held.isSameGame(opened)) {
            this.leaveStage();
        }

        this.session = opened;
        this.owned   = ownedSession;
        this.pacer   = pacer;

        if (previous != null && previous != opened) {
            previous.close();

            // The closed session removed the compute lane from the driver that both sessions use.
            if (previous.isSameGame(opened)) {
                opened.getDriver().setCompute(opened.getWork().getCompute());
            }
        }

        this.profile.start(opened, pacer);

        this.client.getStage().show(opened, pacer);
    }

    private void leaveStage() {
        if (this.isShown()) {
            this.client.getStage().leave();
        }
    }

    /**
     * Checks whether the stage of the client shows the held session, not that of another holder.
     */
    private boolean isShown() {
        return this.session != null && this.client.getStage().findSession() == this.session;
    }
}
