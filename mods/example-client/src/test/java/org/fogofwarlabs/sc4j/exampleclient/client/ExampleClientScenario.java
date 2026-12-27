package org.fogofwarlabs.sc4j.exampleclient.client;

import org.fogofwarlabs.sc4j.engine.app.ClientFactory;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.audio.AudioMixer;
import org.fogofwarlabs.sc4j.engine.client.audio.SilentAudioDevice;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.mod.test.TestModHost;
import org.fogofwarlabs.sc4j.exampleclient.ExampleClientMod;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;

import java.io.Closeable;
import java.io.IOException;
import java.nio.file.Path;

/**
 * Runs the example's client offscreen like the runtime runs it on a window: the mod booted in the test's process by the engine's mod host
 * ({@link TestModHost}) with its install in a given folder, an image canvas of {@value #WIDTH} by {@value #HEIGHT} and silent audio, the first
 * scene the mod's client factory creates, and the person's keys and clicks as engine input events.
 */
final class ExampleClientScenario implements Closeable {
    /**
     * The width of the offscreen frames.
     */
    static final int WIDTH = 1280;
    /**
     * The height of the offscreen frames.
     */
    static final int HEIGHT = 720;

    private static final long FRAME_MILLISECONDS = 16;
    private static final float HALF = 0.5f;

    private final @NotNull ModHost host;
    private final @NotNull SceneClient client;

    private long time;

    /**
     * Creates an {@link ExampleClientScenario} instance and starts the mod's first scene.
     *
     * @param folder the folder of the test install
     * @throws IOException       if the mod's manifest, pack or map cannot be read
     * @throws ManifestException if the mod's manifest is invalid
     * @throws ModException      if the mod refuses the run or the launch
     */
    ExampleClientScenario(@NotNull Path folder) throws IOException, ManifestException, ModException {
        try {
            this.host = TestModHost.open(TestModHost.readManifest(ExampleClientMod.class), new ExampleClientMod(), folder);
        } catch (SettingValuesException exception) {
            throw ModException.create(exception, "The example has no settings to read: {0}", exception.getMessage());
        }

        ClientFactory factory = this.host.findClient();

        Assertions.assertNotNull(factory, "the example registers its client");

        this.client = new SceneClient(this.host.getRun(), LaunchRequest.CLIENT, new ImageCanvas(WIDTH, HEIGHT),
                                      new AudioMixer(new SilentAudioDevice(() -> this.time)));

        this.time = 0;

        this.client.start(factory::createFirstScene);
    }

    /**
     * @return the client
     */
    @NotNull SceneClient getClient() {
        return this.client;
    }

    /**
     * @return the current scene
     */
    @NotNull ClientScene getScene() {
        return this.client.getScenes().requireScene();
    }


    /**
     * Runs one drawn frame {@value #FRAME_MILLISECONDS} milliseconds after the last.
     *
     * @throws IOException if a scene cannot draw
     */
    void runFrame() throws IOException {
        this.time += FRAME_MILLISECONDS;
        this.client.runFrame(this.time, WIDTH, HEIGHT);
    }

    /**
     * Runs a client update without drawing: applies the requested scene and updates the scenes after the given time.
     *
     * @param milliseconds the client time since the last frame or update
     */
    void runUpdate(long milliseconds) {
        this.time += milliseconds;
        this.client.getScenes().applyPendingScene(this.time);
        this.client.getScenes().update(this.time);
    }

    /**
     * Presses and releases a key.
     *
     * @param key the key
     */
    void press(@NotNull Key key) {
        this.client.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, key, 0));
        this.client.handleInput(InputEvent.createKey(InputEvent.Type.KEY_RELEASED, key, 0));
    }

    /**
     * Clicks a widget of a placed layer: moves the pointer to the widget's center and presses and releases the left button there.
     *
     * @param layer the layer, placed by a drawn frame
     * @param id    the widget's id in the layer
     */
    void click(@NotNull UiLayer layer, int id) {
        Widget widget = layer.getController().get(id, Widget.class);
        float x = layer.getX() + widget.getLeft() + widget.getWidth() * HALF;
        float y = layer.getY() + widget.getTop() + widget.getHeight() * HALF;

        this.client.handleInput(InputEvent.createPointerMoved(x, y));
        this.client.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, x, y, false));
        this.client.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, x, y));
    }

    /**
     * Closes the client and its scenes, then the mod.
     */
    @Override
    public void close() {
        this.client.close();
        this.host.close();
    }
}
