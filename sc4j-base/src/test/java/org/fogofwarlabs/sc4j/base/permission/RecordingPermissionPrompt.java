package org.fogofwarlabs.sc4j.base.permission;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.UnaryOperator;

/**
 * Records the questions of a {@link PermissionStore} and answers them at once or when the test says so.
 */
public final class RecordingPermissionPrompt implements PermissionPrompt {
    private static final long WAIT_NANOS = TimeUnit.SECONDS.toNanos(10L);

    /**
     * Creates a {@link RecordingPermissionPrompt} instance that allows everything.
     *
     * @return the created {@link RecordingPermissionPrompt} instance
     */
    public static @NotNull RecordingPermissionPrompt allowing() {
        return answering(permissions -> permissions);
    }

    /**
     * Creates a {@link RecordingPermissionPrompt} instance that refuses everything.
     *
     * @return the created {@link RecordingPermissionPrompt} instance
     */
    public static @NotNull RecordingPermissionPrompt refusing() {
        return answering(permissions -> List.of());
    }

    /**
     * Creates a {@link RecordingPermissionPrompt} instance that answers each question at once.
     *
     * @param answer gives the allowed permissions of the asked ones
     * @return the created {@link RecordingPermissionPrompt} instance
     */
    public static @NotNull RecordingPermissionPrompt answering(@NotNull UnaryOperator<@NotNull List<@NotNull Permission>> answer) {
        return new RecordingPermissionPrompt(answer);
    }

    /**
     * Creates a {@link RecordingPermissionPrompt} instance whose questions stay open until {@link #allow} or {@link #refuse}.
     *
     * @return the created {@link RecordingPermissionPrompt} instance
     */
    public static @NotNull RecordingPermissionPrompt holding() {
        return new RecordingPermissionPrompt(null);
    }


    private final @Nullable UnaryOperator<@NotNull List<@NotNull Permission>> answer;

    private final @NotNull List<@NotNull List<@NotNull Permission>> questions;
    private final @NotNull List<@NotNull CompletableFuture<@NotNull List<@NotNull Permission>>> futures;

    private RecordingPermissionPrompt(@Nullable UnaryOperator<@NotNull List<@NotNull Permission>> answer) {
        this.answer = answer;

        this.questions = new ArrayList<>();
        this.futures   = new ArrayList<>();
    }

    /**
     * @return the permissions of each question so far, copied
     */
    public synchronized @NotNull List<@NotNull List<@NotNull Permission>> getQuestions() {
        return List.copyOf(this.questions);
    }


    /**
     * Asks for permissions in one window. Questions may overlap; the prompt shows them one after another. A failed future allows nothing.
     *
     * @param permissions the permissions, at least one
     * @return the future of the permissions the user allowed; the user refused the others
     */
    @Override
    public synchronized @NotNull CompletableFuture<@NotNull List<@NotNull Permission>> ask(@NotNull List<@NotNull Permission> permissions) {
        CompletableFuture<List<Permission>> future = this.answer == null ? new CompletableFuture<>()
                                                                         : CompletableFuture.completedFuture(this.answer.apply(permissions));

        this.questions.add(permissions);
        this.futures.add(future);
        this.notifyAll();

        return future;
    }

    /**
     * Waits until a number of questions was asked.
     *
     * @param count the number of questions
     * @throws InterruptedException if the wait is interrupted
     */
    public synchronized void awaitQuestions(int count) throws InterruptedException {
        long end = System.nanoTime() + WAIT_NANOS;

        while (this.questions.size() < count) {
            long remaining = end - System.nanoTime();

            Assertions.assertTrue(remaining > 0L, "Only these questions were asked: " + this.questions);
            TimeUnit.NANOSECONDS.timedWait(this, remaining);
        }
    }

    /**
     * Allows everything of a held question.
     *
     * @param index the index of the question
     */
    public void allow(int index) {
        this.getFuture(index).complete(this.getQuestions().get(index));
    }

    /**
     * Refuses everything of a held question.
     *
     * @param index the index of the question
     */
    public void refuse(int index) {
        this.getFuture(index).complete(List.of());
    }

    private synchronized @NotNull CompletableFuture<@NotNull List<@NotNull Permission>> getFuture(int index) {
        return this.futures.get(index);
    }
}
