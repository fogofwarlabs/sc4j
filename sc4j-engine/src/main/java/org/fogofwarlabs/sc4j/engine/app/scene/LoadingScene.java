package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.FrameContext;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingService;
import org.fogofwarlabs.sc4j.engine.client.scene.Scene;
import org.fogofwarlabs.sc4j.engine.client.scene.SceneSwitcher;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Shows that another scene loads while the tasks of that scene run on a {@link LoadingService}: the common part of the engine default loading
 * scene ({@link StandardLoadingScene}) and of a mod's own loading scenes. A subclass draws it.
 * <p>
 * The scene that loads ({@link #findLoadedScene}) is by default the open scene the loading scene covers ({@link SceneSwitcher#cover}), for
 * example a scene whose graphics changed. The loading scene has its frame context, prepares it ({@link Scene#prepare}) whenever no task runs and
 * advances the tasks once a frame within about 12 ms ({@link #advanceLoading}). Once the scene queues no more, the loading scene takes itself off
 * ({@link #finishLoading}) and the covered scene goes on in the same frame. A scene that replaces the covered one meanwhile loads in its place,
 * and the tasks of the replaced one are cancelled ({@link #cancelLoading}).
 * <p>
 * A loading scene that shows before its scene opens names that scene and switches to it instead, as the {@link StandardLoadingScene} does.
 */
public abstract class LoadingScene implements ClientScene {
    /**
     * The time the tasks of the scene that loads get each frame in nanoseconds.
     */
    protected static final long LOADING_BUDGET_NANOSECONDS = 12_000_000L;

    private final @NotNull LoadingService loading;

    private @Nullable SceneClient client;
    private @Nullable ClientScene loadedScene;

    /**
     * Creates a {@link LoadingScene} instance.
     *
     * @param loading the loading service that runs the tasks of the scene that loads
     */
    protected LoadingScene(@NotNull LoadingService loading) {
        this.loading = loading;

        this.client      = null;
        this.loadedScene = null;
    }

    /**
     * @return the loading service that runs the tasks of the scene that loads while the loading scene shows
     */
    public @NotNull LoadingService getLoading() {
        return this.loading;
    }

    /**
     * Returns what the scene shows, which chooses the frame limit of the run's engine settings while it is current. The default is
     * {@link FrameContext#MENU}.
     * <p>
     * A loading scene that covers a scene has the frame context of the covered scene.
     *
     * @return the frame context of the scene
     */
    @Override
    public @NotNull FrameContext getFrameContext() {
        ClientScene covered = this.findCoveredScene();

        return covered != null ? covered.getFrameContext() : FrameContext.MENU;
    }

    /**
     * @return the client the scene opened with
     * @throws IllegalStateException if the scene never opened
     */
    protected final @NotNull SceneClient requireClient() {
        SceneClient current = this.client;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The loading scene is not open.");
        }

        return current;
    }

    /**
     * Finds the scene that loads. The default finds the scene this scene covers ({@link SceneSwitcher#getCoveredScene}).
     *
     * @return the scene, or {@code null} if none loads now, so the loading scene only shows
     */
    protected @Nullable ClientScene findLoadedScene() {
        return this.findCoveredScene();
    }

    private @Nullable ClientScene findCoveredScene() {
        SceneClient current = this.client;

        if (current == null || current.getScenes().getScene() != this) {
            return null;
        }

        return current.getScenes().getCoveredScene();
    }


    /**
     * Opens the scene and loads what it shows. A switcher calls it before the next {@link #update} each time it switches to the scene or covers a
     * scene with it, also when the scene is already open.
     * <p>
     * The tasks that run go on.
     *
     * @param context the client's shared services
     * @throws IOException if a resource of the scene cannot be read
     */
    @Override
    public void open(@NotNull SceneClient context) throws IOException {
        this.client = context;
    }

    /**
     * Updates the scene at the supplied time.
     * <p>
     * Advances the tasks of the scene that loads ({@link #advanceLoading}) and makes way for it once they finished ({@link #finishLoading}). When
     * another scene loads than at the last update, cancels the tasks of the earlier one first ({@link #cancelLoading}).
     *
     * @param time the client time in milliseconds
     */
    @Override
    public void update(long time) {
        ClientScene scene = this.findLoadedScene();

        if (scene == null) {
            return;
        }

        ClientScene previous = this.loadedScene;

        this.loadedScene = scene;

        if (previous != null && previous != scene) {
            this.cancelLoading();
        }

        if (this.advanceLoading(scene, time)) {
            return;
        }

        this.loadedScene = null;

        this.finishLoading(scene, time);
    }

    /**
     * Advances the tasks of the scene that loads by one frame. Called at each update while a scene loads.
     * <p>
     * The default prepares the scene ({@link Scene#prepare}) when no task runs, and ends the loading when the scene queues none. Otherwise it
     * advances the tasks within {@link #LOADING_BUDGET_NANOSECONDS}; the frame of the last step still shows the loading scene.
     *
     * @param scene the scene that loads
     * @param time  the client time in milliseconds
     * @return {@code true} if the loading scene goes on showing, {@code false} once it makes way for the scene
     */
    protected boolean advanceLoading(@NotNull ClientScene scene, long time) {
        if (!this.loading.isLoading()) {
            scene.prepare(this.loading);
        }

        if (!this.loading.isLoading()) {
            return false;
        }

        this.loading.advance(LOADING_BUDGET_NANOSECONDS);

        return true;
    }

    /**
     * Makes way for the scene that loaded. Called once {@link #advanceLoading} ended the loading.
     * <p>
     * The default takes the loading scene off the scene it covers ({@link SceneSwitcher#uncover}), which closes the loading scene, and updates
     * the covered scene.
     *
     * @param scene the scene that loaded
     * @param time  the client time in milliseconds
     */
    protected void finishLoading(@NotNull ClientScene scene, long time) {
        this.requireClient().getScenes().uncover();

        scene.update(time);
    }

    /**
     * Cancels the tasks of the scene that loads. Called when another scene loads in its place and when the loading scene closes.
     * <p>
     * The default cancels every task of the loading service ({@link LoadingService#cancel}). A loading scene that shows the tasks of a service it
     * shares with others leaves them running.
     */
    protected void cancelLoading() {
        this.loading.cancel();
    }


    /**
     * Closes the scene and releases what it holds. A switcher closes a scene it opened when the scene is left or the switcher closes, and the
     * retained scene only when the switcher closes, also if it never opened it. It closes no other scene it never opened.
     * <p>
     * Cancels the tasks that still run ({@link #cancelLoading}).
     */
    @Override
    public void close() {
        this.loadedScene = null;

        this.cancelLoading();
    }
}
