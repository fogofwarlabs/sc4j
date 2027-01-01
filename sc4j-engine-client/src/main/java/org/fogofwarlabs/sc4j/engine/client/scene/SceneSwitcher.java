package org.fogofwarlabs.sc4j.engine.client.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.PointerCapture;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Switches the scenes of a client: it holds the current scene and the scene requested next.
 * <p>
 * A switch opens the next scene first. If it fails to open, the current scene stays and the listener is called with the failure; otherwise the
 * left scene is closed unless it is the retained scene, the next one becomes current and the running drag of the {@link PointerCapture} is
 * cancelled. A requested scene ({@link #replace}) is switched to when the client applies it ({@link #applyPendingScene}), after its transition if
 * it has one.
 * <p>
 * A covering scene ({@link #cover}) is the current scene until it is taken off ({@link #uncover}). The covered scene stays open, keeps the running
 * pointer drag and is neither updated nor drawn; the switches act on it with the same rules.
 * <p>
 * Each frame the client calls {@link #applyPendingScene}, {@link #update} and {@link #draw}, in that order.
 *
 * @param <C> the type of the context the scenes open with
 * @param <S> the type of the surface the scenes draw on
 * @param <T> the type of the scenes
 */
public final class SceneSwitcher<C, S, T extends Scene<C, S>> {
    /**
     * Receives the switches of a {@link SceneSwitcher}.
     *
     * @param <T> the type of the scenes
     */
    public interface Listener<T> {
        /**
         * Called before the switcher opens a scene. {@link #onSwitched} or {@link #onCoveredSwitched} follows if the scene opens, and
         * {@link #onOpenFailed} if it does not; a first scene that does not open is only reported by the exception of
         * {@link SceneSwitcher#start}. The default does nothing.
         *
         * @param scene the scene that is opened next
         */
        default void onOpening(@NotNull T scene) {
        }

        /**
         * Called after a scene became current. A covering scene ({@link SceneSwitcher#cover}) becomes current with the covered scene as the left
         * scene; when it is taken off ({@link SceneSwitcher#uncover}), the covered scene becomes current again.
         *
         * @param previous the left scene, or {@code null} for the first scene
         * @param next     the new current scene
         */
        void onSwitched(@Nullable T previous, @NotNull T next);

        /**
         * Called after a switch of the covered scene while a scene covers it. The covering scene stays current. The default does nothing.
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
     * @param listener       the listener of the switches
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
     * @return the current scene, the covering scene while there is one, or {@code null} before the first
     */
    public @Nullable T findScene() {
        T covering = this.coveringScene;

        return covering != null ? covering : this.scene;
    }

    /**
     * Returns the current scene of a started switcher.
     *
     * @return the current scene, the covering scene while there is one
     * @throws IllegalStateException if no scene was started
     */
    public @NotNull T requireScene() {
        T current = this.findScene();

        if (current == null) {
            throw Exceptions.newIllegalStateException("The scene switcher has no scene.");
        }

        return current;
    }

    /**
     * @return the covered scene, or {@code null} if no scene covers the current scene
     */
    public @Nullable T findCoveredScene() {
        return this.coveringScene != null ? this.scene : null;
    }

    /**
     * Returns the scene requested next; while there is a covering scene, the request is for the covered scene.
     *
     * @return the scene requested next, or {@code null} if none is pending
     */
    public @Nullable T findPendingScene() {
        return this.pendingScene;
    }

    /**
     * Sets the scene the switcher keeps open when it is left by a switch or taken off as covering scene. Its owner closes it, or {@link #close}
     * does.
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

        this.listener.onOpening(first);
        first.open(this.context);

        this.scene = first;
        this.listener.onSwitched(null, first);
    }

    /**
     * Switches to a scene at once: opens it, cancels the running pointer drag if the scene is another one, closes the left scene unless it is
     * retained or the same, and makes it current. If the scene fails to open, the current scene stays and {@link Listener#onOpenFailed} is
     * called.
     * <p>
     * While there is a covering scene, the switch replaces the covered scene and {@link Listener#onCoveredSwitched} is called.
     *
     * @param next the next scene
     * @return {@code true} if the scene became the current or covered scene, {@code false} if it failed to open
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
     * Requests a switch to a scene at the next {@link #applyPendingScene}, replacing an earlier request.
     *
     * @param next the next scene, not opened yet
     */
    public void replace(@NotNull T next) {
        this.pendingScene      = next;
        this.pendingTransition = null;
        this.transitionStarted = false;
    }

    /**
     * Requests a switch to a scene through a transition, replacing an earlier request. The transition starts at the next
     * {@link #applyPendingScene} and the switch happens when it completes.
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
     * Applies the requested switch: advances its transition and, once it completes or if there is none, switches to the requested scene
     * ({@link #switchTo}).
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
     * Covers the current scene with a scene until {@link #uncover}: opens the covering scene and makes it current. The covered scene stays open
     * and keeps the running pointer drag; it is neither updated nor drawn, and the switches act on it. The covering scene receives the input
     * and passes events to the covered scene itself. If the scene fails to open, the current scene stays uncovered and
     * {@link Listener#onOpenFailed} is called.
     * <p>
     * While the covering scene opens, the covered scene is still current ({@link #findScene}) and {@link #findCoveredScene} returns {@code null}.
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
     * Takes the covering scene off: closes it unless it is retained and makes the covered scene current again. The running pointer drag goes
     * on.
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
        T current = this.findScene();

        if (current != null) {
            current.update(time);
        }
    }

    /**
     * Passes an input event to the current scene.
     *
     * @param event the event
     * @return {@code true} if the scene used the event, {@code false} otherwise
     */
    public boolean handleInput(@NotNull InputEvent event) {
        T current = this.findScene();

        return current != null && current.handleInput(event);
    }

    /**
     * Draws the current scene, then the running transition if there is no covering scene.
     *
     * @param surface the surface
     * @throws IOException if a scene or the transition cannot read a resource it draws
     */
    public void draw(@NotNull S surface) throws IOException {
        T current = this.findScene();

        if (current != null) {
            current.draw(surface);
        }

        SceneTransition<S> transition = this.pendingTransition;

        if (transition != null && this.transitionStarted && this.coveringScene == null) {
            transition.draw(surface);
        }
    }

    /**
     * Opens a scene. Calls {@link Listener#onOpening} before the scene opens and {@link Listener#onOpenFailed} if it fails to open.
     *
     * @param next the scene
     * @return {@code true} if the scene opened, {@code false} if it failed to open
     */
    private boolean openScene(@NotNull T next) {
        this.listener.onOpening(next);

        try {
            next.open(this.context);
        } catch (IOException | RuntimeException exception) {
            this.listener.onOpenFailed(next, exception);

            return false;
        }

        return true;
    }

    /**
     * Closes a left scene unless it is the retained scene or the same scene.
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
     * Closes every scene: cancels the running pointer drag and closes the current scene, the covered scene and the retained scene. A requested
     * scene is dropped without closing after them, so a scene that requested it still finds it requested ({@link #findPendingScene}) while it
     * closes and can close it.
     */
    public void close() {
        this.pointerCapture.cancel();

        T current = this.findScene();
        T covered = this.findCoveredScene();
        T retained = this.retainedScene;

        if (current != null) {
            current.close();
        }

        if (covered != null && covered != current) {
            covered.close();
        }

        if (retained != null && retained != current && retained != covered) {
            retained.close();
        }

        this.clearPendingScene();

        this.scene         = null;
        this.coveringScene = null;
        this.retainedScene = null;
    }
}
