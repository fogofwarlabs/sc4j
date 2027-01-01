package org.fogofwarlabs.sc4j.exampleclient.client;

import org.fogofwarlabs.sc4j.engine.app.ClientFactory;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.app.scene.StandardClient;
import org.fogofwarlabs.sc4j.engine.app.scene.StandardReplayScene;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ReplayRequest;
import org.jetbrains.annotations.NotNull;

/**
 * Creates the example's own client: the shared services of the engine scenes ({@link StandardClient}) with the example's look
 * ({@link ExampleLook}), the code-drawn {@link TitleScene} as the main menu the engine scenes return to, and the title as the first scene, or
 * the engine {@link StandardReplayScene} of a replay launch. A launch that joins a game is refused: the example plays no network games.
 */
public final class ExampleClientFactory implements ClientFactory {
    /**
     * Creates the first scene.
     *
     * @param client the client the scene runs on
     * @return the created {@link ClientScene} instance, not opened yet
     * @throws ModException if the mod refuses the launch request
     */
    @Override
    public @NotNull ClientScene createFirstScene(@NotNull SceneClient client) throws ModException {
        if (client.getLaunchRequest().findJoin() != null) {
            throw ModException.create("The example client cannot join {0}.", client.getLaunchRequest().findJoin());
        }

        StandardClient standard = new StandardClient(client, client.getRun().requireGames(), new ExampleLook());
        TitleScene title = new TitleScene(standard);
        ReplayRequest replay = client.getLaunchRequest().findReplay();

        standard.setMenu(title);

        return replay != null ? new StandardReplayScene(standard, replay.getFile()) : title;
    }
}
