package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.app.ClientFactory;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ReplayRequest;
import org.jetbrains.annotations.NotNull;

/**
 * Creates the engine default client of a mod that registered its games and no client: the shared services in the {@link StandardLook}, the
 * {@link StandardMenuScene} as the client's retained scene, and the menu as the first scene, or the {@link StandardReplayScene} of a replay
 * launch. A launch that joins a game is refused: the default client has no network scenes yet.
 */
public final class StandardClientFactory implements ClientFactory {
    /**
     * Creates the first scene.
     *
     * @param client the client the scene runs on
     * @return the created {@link ClientScene} instance, not opened yet
     * @throws ModException if the mod refuses the launch request
     */
    @Override
    public @NotNull ClientScene createFirstScene(@NotNull SceneClient client) throws ModException {
        if (client.getLaunchRequest().getJoin() != null) {
            throw ModException.create("The engine default client cannot join {0}.", client.getLaunchRequest().getJoin());
        }

        StandardClient standard = new StandardClient(client, client.getRun().requireGames(),
                                                     new StandardLook(client.getCanvas(), client.getRun().getContext().getLocale()));
        StandardMenuScene menu = new StandardMenuScene(standard);
        ReplayRequest replay = client.getLaunchRequest().getReplay();

        standard.setMenu(menu);

        return replay != null ? new StandardReplayScene(standard, replay.getFile()) : menu;
    }
}
