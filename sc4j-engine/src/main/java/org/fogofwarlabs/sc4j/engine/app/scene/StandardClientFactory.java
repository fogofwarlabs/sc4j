package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.app.ClientFactory;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.mod.JoinTarget;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ReplayRequest;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * Creates the engine default client of a mod's games: the shared services in the look of a {@link LookFactory} ({@link StandardLook} by
 * default), the {@link StandardMenuScene} as the client's retained scene, and the menu as the first scene, the {@link StandardReplayScene} of
 * a replay launch, the {@link RoomScene} of a launch that joins a room at a network address ({@link LanScene#join}), which returns to the
 * {@link LanScene} when it is left, or the {@link LinkScene} of a launch that joins a Beacon.Link room, which joins the room once a search
 * finds it.
 */
public class StandardClientFactory implements ClientFactory {
    /**
     * Creates the look of the default scenes on a client.
     */
    @FunctionalInterface
    public interface LookFactory {
        /**
         * Creates the look of the default scenes.
         *
         * @param client the client the scenes run on
         * @return the created {@link ClientLook} instance, closed with the shared services of the scenes
         * @throws ModException if the look cannot be created
         */
        @NotNull ClientLook createLook(@NotNull SceneClient client) throws ModException;
    }

    /**
     * Joins the room at the address of a launch.
     */
    private static @NotNull RoomScene joinAddress(@NotNull StandardClient standard, @NotNull JoinTarget join) throws ModException {
        try {
            NetworkAddress address = join.findAddress();

            if (address == null) {
                throw ModException.create("The engine default client cannot join {0}: it has no address.", join);
            }

            return new LanScene(standard).join(address);
        } catch (IOException | UncheckedIOException | IllegalStateException exception) {
            throw ModException.create(exception, "The engine default client cannot join {0}: {1}", join, LanScene.describe(exception));
        }
    }


    private final @NotNull LookFactory lookFactory;

    /**
     * Creates a {@link StandardClientFactory} instance of the {@link StandardLook} with the default names, hotkeys and team colours.
     */
    public StandardClientFactory() {
        this(client -> new StandardLook());
    }

    /**
     * Creates a {@link StandardClientFactory} instance of a mod's look.
     *
     * @param lookFactory creates the look of the default scenes
     */
    public StandardClientFactory(@NotNull LookFactory lookFactory) {
        this.lookFactory = lookFactory;
    }

    /**
     * Creates the first scene.
     *
     * @param client the client the scene runs on
     * @return the created {@link ClientScene} instance, not opened yet
     * @throws ModException if the mod refuses the launch, the look cannot be created, an address join fails or the run has no Beacon.Link for a
     *                      Beacon.Link join
     */
    @Override
    public @NotNull ClientScene createFirstScene(@NotNull SceneClient client) throws ModException {
        JoinTarget join = client.getLaunchRequest().findJoin();

        if (join != null && join.findBeaconLinkRoom() != null && client.getRun().getServices().findBeaconLink() == null) {
            throw ModException.create("The engine default client joins {0} over Beacon.Link, which the run does not have.", join);
        }

        StandardClient standard = new StandardClient(client, client.getRun().requireGames(), this.lookFactory.createLook(client));
        StandardMenuScene menu = new StandardMenuScene(standard);
        ReplayRequest replay = client.getLaunchRequest().findReplay();

        standard.setMenu(menu);

        if (join != null) {
            return join.findBeaconLinkRoom() != null ? new LinkScene(standard, join) : joinAddress(standard, join);
        }

        return replay != null ? new StandardReplayScene(standard, replay.getFile()) : menu;
    }
}
