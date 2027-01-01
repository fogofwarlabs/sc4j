package org.fogofwarlabs.sc4j.engine.client.host;

import org.fogofwarlabs.sc4j.base.permission.ClosedToMods;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.prompt.FileChoice;
import org.fogofwarlabs.sc4j.base.prompt.FileChoiceKind;
import org.fogofwarlabs.sc4j.base.prompt.UserPrompt;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * Asks through another prompt after the game's window stepped aside ({@link HostWindow#setYielding}); the window comes back once every question is
 * answered.
 * <p>
 * Any thread asks. The window changes on its own thread, once per frame ({@link #update}). A question waits for that frame for half a second at
 * most, and not at all before the first frame.
 */
@ClosedToMods("Use ModFiles, Permissions and ModContext.openWebsite.")
public final class ClientUserPrompt implements UserPrompt {
    /**
     * The longest wait of a question for a frame that makes the window step aside.
     */
    private static final long FRAME_WAIT_MILLIS = 500;

    private final @NotNull UserPrompt prompt;
    private final @NotNull Executor executor;

    private final @NotNull AtomicInteger openQuestionCount;
    /**
     * The questions that wait for the window to step aside.
     */
    private final @NotNull Queue<@NotNull CompletableFuture<Void>> waitingQuestions;

    /**
     * Whether frames run, which a question can wait for.
     */
    private volatile boolean updated;
    private boolean yielding;

    /**
     * Creates a {@link ClientUserPrompt} instance whose window has drawn no frame yet.
     *
     * @param prompt   the prompt that asks the user
     * @param executor the executor that hands the questions to the prompt
     */
    public ClientUserPrompt(@NotNull UserPrompt prompt, @NotNull Executor executor) {
        this.prompt   = prompt;
        this.executor = executor;

        this.openQuestionCount = new AtomicInteger();
        this.waitingQuestions  = new ConcurrentLinkedQueue<>();

        this.updated  = false;
        this.yielding = false;
    }

    /**
     * Makes the window step aside for open questions or come back after the last answer. The client's loop calls it once per frame on the
     * window's thread.
     *
     * @param window the game's window
     */
    public void update(@NotNull HostWindow window) {
        boolean asked = this.openQuestionCount.get() > 0;

        this.updated = true;

        if (asked != this.yielding) {
            this.yielding = asked;

            window.setYielding(asked);
        }

        if (!asked) {
            return;
        }

        CompletableFuture<Void> question = this.waitingQuestions.poll();

        while (question != null) {
            question.complete(null);

            question = this.waitingQuestions.poll();
        }
    }

    /**
     * Asks for permissions in one window. Questions may overlap; the prompt shows them one after another. A failed future allows nothing.
     *
     * @param permissions the permissions, at least one
     * @return the future of the permissions the user allowed; the user refused the others
     */
    @Override
    public @NotNull CompletableFuture<@NotNull List<@NotNull Permission>> ask(@NotNull List<@NotNull Permission> permissions) {
        return this.send(() -> this.prompt.ask(permissions));
    }

    /**
     * Opens the file window of the system. What the user picks is the permission to use it for the run.
     *
     * @param kind   what is picked
     * @param choice what the window offers
     * @return the future of the permissions of the picked places, empty if the user cancelled
     */
    @Override
    public @NotNull CompletableFuture<@NotNull List<@NotNull Permission>> choose(@NotNull FileChoiceKind kind, @NotNull FileChoice choice) {
        return this.send(() -> this.prompt.choose(kind, choice));
    }

    /**
     * Shows a web address and opens it in the user's browser once the user confirms. Every call asks.
     *
     * @param address the {@code http} or {@code https} address
     * @return the future of whether the address was opened
     */
    @Override
    public @NotNull CompletableFuture<@NotNull Boolean> openWebsite(@NotNull String address) {
        return this.send(() -> this.prompt.openWebsite(address));
    }

    /**
     * Sends a question once the window stepped aside.
     *
     * @param question asks the other prompt
     * @param <T>      the type of the answer
     * @return the future of the answer
     */
    private <T> @NotNull CompletableFuture<T> send(@NotNull Supplier<@NotNull CompletableFuture<T>> question) {
        CompletableFuture<Void> ready = new CompletableFuture<>();

        this.openQuestionCount.incrementAndGet();

        if (this.updated) {
            ready.completeOnTimeout(null, FRAME_WAIT_MILLIS, TimeUnit.MILLISECONDS);
            this.waitingQuestions.add(ready);
        } else {
            ready.complete(null);
        }

        return ready.thenComposeAsync(ignored -> question.get(), this.executor)
                    .whenComplete((answer, failure) -> this.openQuestionCount.decrementAndGet());
    }
}
