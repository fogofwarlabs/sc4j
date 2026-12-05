package org.fogofwarlabs.sc4j.engine.client.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.PointerCapture;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Switches the scenes of a client: it holds the current scene and the scene requested next. Popups, dialogs and overlays over the scene are
 * layers of the client's {@link org.fogofwarlabs.sc4j.engine.client.ui.UiLayerStack}, not scenes.
 * <p>
 * A switch opens the next scene first: if it fails to open, the current scene stays and the listener hears of the failure;
 * otherwise the left scene is closed (unless it is the retained scene, which its owner keeps for later) and the next one
 * becomes current, and the running drag of the client's {@link PointerCapture} is cancelled. A requested scene ({@link #replace}) is switched to
 * when the client applies it ({@link #applyPendingScene}), after its transition when it has one.
 * <p>
 * A scene covers the current scene for a while ({@link #cover}), for example a loading screen, until it is taken off ({@link #uncover}). The
 * covering scene is the current scene: the switcher updates and draws it and hands it the input. The covered scene stays open and keeps the
 * running pointer drag, and the switcher neither updates nor draws it. While the cover is up, the switches ({@link #switchTo},
 * {@link #replace}, {@link #applyPendingScene}, {@link #clearPendingScene}) act on the covered scene with the same open, close, drag and
 * listener rules, and the covered scene they leave is current again when the cover is taken off.
 * <p>
 * Each frame the client calls {@link #applyPendingScene}, {@link #update} and {@link #draw}, in that order.
 *
 * @param <C> the type of the context the scenes open with
 * @param <S> the type of the surface the scenes draw on
 * @param <T> the type of the scenes
 */
public final class SceneSwitcher<C, S, T extends Scene<C, S>> {
    /**
     * Hears the switches of a {@link SceneSwitcher}.
     *
     * @param <T> the type of the scenes
     */
    public interface Listener<T> {
        /**
         * Called after a scene became current: the switcher opened it and closed the left scene unless it stays open. A scene that covers the
         * current scene ({@link SceneSwitcher#cover}) becomes current with the covered scene as the left scene, which stays open; when it is
         * taken off ({@link SceneSwitcher#uncover}), the covered scene, which is open, becomes current again.
         *
         * @param previous the left scene, or {@code null} for the first scene
         * @param next     the new current scene
         */
        void onSwitched(@Nullable T previous, @NotNull T next);

        /**
         * Called after a switch while a scene covers the current scene: the switcher opened the next covered scene and closed the left one
         * unless it stays open. The covering scene stays current. The default does nothing.
         *
         * @param previous the left covered scene
         * @param next     the new covered scene
         */
        default void onCoveredSwitched(@NotNull T previous, @NotNull T next) {
        }

        /**
         * Called when a scene the switcher switches to fails to open; the current scene stays.
         *
         * @param scene     the scene that failed
         * @param exception what its open threw
         */
        void onOpenFailed(@NotNull T scene, @NotNull Exception exception);
    }

    private final @NotNull C context;
    private final @NotNull Listener<T> listener;
    private final @NotNull PointerCapture pointerCapture;

    private @Nullable T scene;
    private @Nullable T coveringScene;
    private @Nullable T retainedScene;

    private @Nullable T pendingScene;
    private @Nullable SceneTransition<S> pendingTransition;
    private boolean transitionStarted;

    /**
     * Creates a {@link SceneSwitcher} instance without scenes.
     *
     * @param context        the context the scenes open with
     * @param listener       hears the switches
     * @param pointerCapture the client's pointer capture, whose drag a switch cancels
     */
    public SceneSwitcher(@NotNull C context, @NotNull Listener<T> listener, @NotNull PointerCapture pointerCapture) {
        this.context        = context;
        this.listener       = listener;
        this.pointerCapture = pointerCapture;

        this.scene         = null;
        this.coveringScene = null;
        this.retainedScene = null;

        this.pendingScene      = null;
        this.pendingTransition = null;
        this.transitionStarted = false;
    }

    /**
     * @return the current scene (the covering scene while a scene covers another, {@link #cover}), or {@code null} before the first
     */
    public @Nullable T getScene() {
        T covering = this.coveringScene;

        return covering != null ? covering : this.scene;
    }

    /**
     * Returns the current scene of a started switcher.
     *
     * @return the current scene (the covering scene while a scene covers another, {@link #cover})
     * @throws IllegalStateException if no scene was started
     */
    public @NotNull T requireScene() {
        T current = this.getScene();

        if (current == null) {
            throw Exceptions.newIllegalStateException("The scene switcher has no scene.");
        }

        return current;
    }

    /**
     * @return the scene a covering scene covers ({@link #cover}), or {@code null} while no scene covers the current scene
     */
    public @Nullable T getCoveredScene() {
        return this.coveringScene != null ? this.scene : null;
    }

    /**
     * Returns the scene requested next; while a scene covers the current scene, the request is for the covered scene.
     *
     * @return the scene requested next, or {@code null} if none is pending
     */
    public @Nullable T getPendingScene() {
        return this.pendingScene;
    }

    /**
     * Sets the scene the switcher keeps open when it is left (for example a title screen that comes back): by a switch, also of the covered
     * scene, or as the covering scene that is taken off. Its owner closes it, or {@link #close} does.
     *
     * @param scene the retained scene, or {@code null} for none
     */
    public void setRetainedScene(@Nullable T scene) {
        this.retainedScene = scene;
    }


    /**
     * Opens the first scene and makes it current.
     *
     * @param first the first scene
     * @throws IOException           if the scene cannot be opened
     * @throws IllegalStateException if a scene was started already
     */
    public void start(@NotNull T first) throws IOException {
        if (this.scene != null) {
            throw Exceptions.newIllegalStateException("The scene switcher was started already.");
        }

        first.open(this.context);

        this.scene = first;
        this.listener.onSwitched(null, first);
    }

    /**
     * Switches to a scene at once: opens it, cancels the running pointer drag when the scene is another one, closes the left scene unless it
     * is retained or the same, and makes it current. A scene that fails to open leaves the current scene, and the listener hears of the failure.
     * <p>
     * While a scene covers the current scene, the switch replaces the covered scene in the same way and the covering scene stays current; the
     * listener hears it as a switch of the covered scene ({@link Listener#onCoveredSwitched}).
     *
     * @param next the next scene
     * @return {@code true} if the scene became the current scene, or the covered scene while a cover is up, {@code false} if it failed to open
     */
    public boolean switchTo(@NotNull T next) {
        if (!this.openScene(next)) {
            return false;
        }

        T previous = this.scene;

        if (previous != next) {
            this.pointerCapture.cancel();
        }

        if (previous != null) {
            this.closeLeftScene(previous, next);
        }

        this.scene = next;

        if (previous != null && this.coveringScene != null) {
            this.listener.onCoveredSwitched(previous, next);
        } else {
            this.listener.onSwitched(previous, next);
        }

        return true;
    }

    /**
     * Requests a switch to a scene the next time the client applies the pending scene. It replaces an earlier request.
     *
     * @param next the next scene, not opened yet
     */
    public void replace(@NotNull T next) {
        this.pendingScene      = next;
        this.pendingTransition = null;
        this.transitionStarted = false;
    }

    /**
     * Requests a switch to a scene through a transition: the transition starts the next time the client applies the pending
     * scene, and the switch happens when it completes. It replaces an earlier request.
     *
     * @param next       the next scene, not opened yet
     * @param transition the transition
     */
    public void replace(@NotNull T next, @NotNull SceneTransition<S> transition) {
        this.pendingScene      = next;
        this.pendingTransition = transition;
        this.transitionStarted = false;
    }

    /**
     * Drops the requested switch and its transition.
     */
    public void clearPendingScene() {
        this.pendingScene      = null;
        this.pendingTransition = null;
        this.transitionStarted = false;
    }

    /**
     * Applies the requested switch: advances its transition, and once the transition completes (or without one) switches to
     * the requested scene ({@link #switchTo}).
     *
     * @param time the client time in milliseconds
     */
    public void applyPendingScene(long time) {
        T next = this.pendingScene;

        if (next == null) {
            return;
        }

        SceneTransition<S> transition = this.pendingTransition;

        if (transition != null) {
            if (!this.transitionStarted) {
                this.transitionStarted = true;
                transition.start(time);
            }

            if (!transition.update(time)) {
                return;
            }
        }

        this.clearPendingScene();
        this.switchTo(next);
    }

    /**
     * Covers the current scene with a scene for a while, for example a loading screen: opens the covering scene and makes it current. The
     * covered scene stays open and keeps the running pointer drag; the switcher neither updates nor draws it, and the switches act on it until
     * the cover is taken off ({@link #uncover}). The covering scene takes the input and hands an event on to the covered scene itself
     * ({@link #getCoveredScene}, {@link Scene#handleInput}). A scene that fails to open leaves the current scene uncovered, and the listener
     * hears of the failure.
     * <p>
     * While the covering scene opens, the scene it covers is still current ({@link #getScene}) and {@link #getCoveredScene} is {@code null}.
     *
     * @param covering the covering scene
     * @return {@code true} if the scene covers the current scene, {@code false} if it failed to open
     * @throws IllegalStateException if no scene was started or a scene covers the current scene already
     */
    public boolean cover(@NotNull T covering) {
        T covered = this.scene;

        if (covered == null) {
            throw Exceptions.newIllegalStateException("The scene switcher has no scene to cover.");
        }

        if (this.coveringScene != null) {
            throw Exceptions.newIllegalStateException("The scene switcher has a covering scene already.");
        }

        if (!this.openScene(covering)) {
            return false;
        }

        this.coveringScene = covering;
        this.listener.onSwitched(covered, covering);

        return true;
    }

    /**
     * Takes the covering scene off ({@link #cover}): closes it unless it is retained, and makes the covered scene current again. The running
     * pointer drag goes on.
     *
     * @throws IllegalStateException if no scene covers the current scene
     */
    public void uncover() {
        T covering = this.coveringScene;
        T covered = this.scene;

        if (covering == null || covered == null) {
            throw Exceptions.newIllegalStateException("The scene switcher has no covering scene.");
        }

        this.closeLeftScene(covering, covered);

        this.coveringScene = null;
        this.listener.onSwitched(covering, covered);
    }

    /**
     * Updates the current scene.
     *
     * @param time the client time in milliseconds
     */
    public void update(long time) {
        T current = this.getScene();

        if (current != null) {
            current.update(time);
        }
    }

    /**
     * Hands an input event to the current scene; a covering scene hands it on to the covered scene itself ({@link #cover}).
     *
     * @param event the event
     * @return {@code true} if the scene used the event, {@code false} otherwise or without a scene
     */
    public boolean handleInput(@NotNull InputEvent event) {
        T current = this.getScene();

        return current != null && current.handleInput(event);
    }

    /**
     * Draws the current scene, then the running transition while no scene covers the scene it leaves.
     *
     * @param surface the surface
     * @throws IOException if a scene or the transition cannot read a resource it draws
     */
    public void draw(@NotNull S surface) throws IOException {
        T current = this.getScene();

        if (current != null) {
            current.draw(surface);
        }

        SceneTransition<S> transition = this.pendingTransition;

        if (transition != null && this.transitionStarted && this.coveringScene == null) {
            transition.draw(surface);
        }
    }

    /**
     * Opens a scene the switcher switches to; the listener hears of a scene that fails to open.
     *
     * @param next the scene
     * @return {@code true} if the scene opened, {@code false} if it failed to open
     */
    private boolean openScene(@NotNull T next) {
        try {
            next.open(this.context);
        } catch (IOException | RuntimeException exception) {
            this.listener.onOpenFailed(next, exception);

            return false;
        }

        return true;
    }

    /**
     * Closes a scene the switcher leaves for another unless it is the retained scene or the same scene.
     *
     * @param previous the left scene
     * @param next     the scene that takes its place
     */
    private void closeLeftScene(@NotNull T previous, @NotNull T next) {
        if (previous != this.retainedScene && previous != next) {
            previous.close();
        }
    }


    /**
     * Closes every scene: cancels the running pointer drag, closes the current scene, then the covered scene when a scene covers it, then the
     * retained scene when it is neither. A requested scene was never opened and is dropped.
     */
    public void close() {
        this.pointerCapture.cancel();

        T current = this.getScene();
        T covered = this.getCoveredScene();
        T retained = this.retainedScene;

        this.clearPendingScene();

        if (current != null) {
            current.close();
        }

        if (covered != null && covered != current) {
            covered.close();
        }

        if (retained != null && retained != current && retained != covered) {
            retained.close();
        }

        this.scene         = null;
        this.coveringScene = null;
        this.retainedScene = null;
    }
}
