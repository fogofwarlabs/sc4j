package org.fogofwarlabs.sc4j.launcher.app;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.permission.ProtectedPlaces;
import org.fogofwarlabs.sc4j.base.prompt.FileChoice;
import org.fogofwarlabs.sc4j.base.prompt.FileChoiceKind;
import org.fogofwarlabs.sc4j.base.prompt.UserPrompt;
import org.fogofwarlabs.sc4j.base.text.WebAddressUtils;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.PermissionsFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Asks the user the questions of the running mod, one window at a time in the order they came, and keeps what he allows for always.
 * <p>
 * The questions come on any thread; everything else happens on the user interface thread. A question without a running run fails. When the
 * run ends or the launcher closes, the open and the waiting questions are refused ({@link #closeAll}).
 */
public final class RunPrompts implements UserPrompt {
    private static final @NotNull Logger LOGGER = Logger.of(RunPrompts.class);

    /**
     * Shows the questions. Called on the user interface thread.
     */
    public interface View {
        /**
         * Called when a question comes to its turn; its window ends in one of the answer methods.
         *
         * @param prompt the question
         */
        void onPromptOpened(@NotNull RunPrompt<?> prompt);

        /**
         * Called when the shown question is answered or refused.
         *
         * @param prompt the question
         */
        void onPromptClosed(@NotNull RunPrompt<?> prompt);
    }


    private final @NotNull ProtectedPlaces protectedPlaces;
    private final @NotNull PermissionsFile permissionsFile;
    private final @NotNull Supplier<@Nullable PromptRequester> requester;
    private final @NotNull Consumer<@NotNull String> openWebsite;
    private final @NotNull Executor uiExecutor;

    private @Nullable View view;
    private final @NotNull Deque<@NotNull RunPrompt<?>> waiting;
    private @Nullable RunPrompt<?> shown;

    /**
     * Creates a {@link RunPrompts} instance without a question.
     *
     * @param install         the install, whose own files no mod may be allowed
     * @param permissionsFile keeps what is allowed for always
     * @param requester       gives the mod of the running run, or {@code null} if none runs
     * @param openWebsite     opens a web address in the user's browser
     * @param uiExecutor      the user interface thread
     */
    public RunPrompts(@NotNull InstallLayout install, @NotNull PermissionsFile permissionsFile,
                      @NotNull Supplier<@Nullable PromptRequester> requester, @NotNull Consumer<@NotNull String> openWebsite,
                      @NotNull Executor uiExecutor) {
        this.protectedPlaces = install.createProtectedPlaces();
        this.permissionsFile = permissionsFile;
        this.requester       = requester;
        this.openWebsite     = openWebsite;
        this.uiExecutor      = uiExecutor;

        this.view    = null;
        this.waiting = new ArrayDeque<>();
        this.shown   = null;
    }

    /**
     * Sets the view; the launcher's window sets it once before the first run.
     *
     * @param view the view
     */
    public void setView(@NotNull View view) {
        this.view = view;
    }

    /**
     * Asks for permissions in one window. A place that would open SC4J's own files is refused without a window: the run would not
     * grant it anyway ({@link ProtectedPlaces}).
     *
     * @param permissions the permissions, at least one
     * @return the future of the permissions the user allowed; the user refused the others
     */
    @Override
    public @NotNull CompletableFuture<@NotNull List<@NotNull Permission>> ask(@NotNull List<@NotNull Permission> permissions) {
        List<Permission> open = this.withoutProtected(permissions);

        return open.isEmpty() ? CompletableFuture.completedFuture(List.of())
                              : this.enqueue(asking -> new RunPrompt.Permissions(asking, open));
    }

    /**
     * Opens the file window of the system. What the user picks is the permission to use it for the run. A second file window is not kept
     * waiting; it counts as cancelled.
     *
     * @param kind   what is picked
     * @param choice what the window offers
     * @return the future of the permissions of the picked places, empty if the user cancelled
     */
    @Override
    public @NotNull CompletableFuture<@NotNull List<@NotNull Permission>> choose(@NotNull FileChoiceKind kind, @NotNull FileChoice choice) {
        return this.enqueue(asking -> new RunPrompt.Files(asking, kind, choice));
    }

    /**
     * Shows a web address and opens it in the user's browser once the user confirms. Every call asks; a second question is not kept waiting.
     *
     * @param address the {@code http} or {@code https} address
     * @return the future of whether the address was opened
     */
    @Override
    public @NotNull CompletableFuture<@NotNull Boolean> openWebsite(@NotNull String address) {
        String checked = WebAddressUtils.parse(address).toASCIIString();

        return this.enqueue(asking -> new RunPrompt.Website(asking, checked));
    }

    private <T> @NotNull CompletableFuture<T> enqueue(@NotNull Function<@NotNull PromptRequester, @NotNull RunPrompt<T>> creator) {
        CompletableFuture<T> answer = new CompletableFuture<>();

        this.uiExecutor.execute(() -> {
            PromptRequester asking = this.requester.get();

            if (asking == null || this.view == null) {
                answer.completeExceptionally(Exceptions.newIllegalStateException("The launcher has no running mod."));

                return;
            }

            RunPrompt<T> prompt = creator.apply(asking);

            prompt.getAnswer().thenAccept(answer::complete);

            if (!(prompt instanceof RunPrompt.Permissions) && this.isOpen(prompt.getClass())) {
                prompt.refuse();

                return;
            }

            this.waiting.add(prompt);
            this.showNext();
        });

        return answer;
    }

    private boolean isOpen(@NotNull Class<?> type) {
        return type.isInstance(this.shown) || this.waiting.stream().anyMatch(type::isInstance);
    }

    /**
     * Answers the shown question for permissions and keeps the allowed ones if the user allows them for always. A file that cannot be written
     * leaves them allowed for the run. An answer to a question that is not shown any more has no effect.
     *
     * @param prompt  the question
     * @param allowed the allowed permissions, empty for a refusal
     * @param always  whether they are allowed for always
     */
    public void answerPermissions(@NotNull RunPrompt.Permissions prompt, @NotNull List<@NotNull Permission> allowed, boolean always) {
        if (prompt != this.shown) {
            return;
        }

        if (always && !allowed.isEmpty()) {
            try {
                this.permissionsFile.add(prompt.getRequester().getModId(), allowed);
            } catch (IOException exception) {
                LOGGER.warning("PERMISSION: allowed for this run only, the file cannot be written: {0}", exception.getMessage());
            }
        }

        this.finish(prompt, List.copyOf(allowed));
    }

    /**
     * Answers the shown question for files. An answer to a question that is not shown any more has no effect.
     *
     * @param prompt the question
     * @param places the picked places, empty if the user cancelled
     */
    public void answerFiles(@NotNull RunPrompt.Files prompt, @NotNull List<@NotNull Path> places) {
        if (prompt != this.shown) {
            return;
        }

        this.finish(prompt, places.stream().map(place -> Permission.of(prompt.getKind().getPermissionKind(), place.toString())).toList());
    }

    /**
     * Answers the shown question for a website and opens it if the user confirmed. An answer to a question that is not shown any more has no
     * effect.
     *
     * @param prompt    the question
     * @param confirmed whether the user confirmed
     */
    public void answerWebsite(@NotNull RunPrompt.Website prompt, boolean confirmed) {
        if (prompt != this.shown) {
            return;
        }

        if (confirmed) {
            this.openWebsite.accept(prompt.getAddress());
        }

        this.finish(prompt, confirmed);
    }

    /**
     * Refuses the shown and the waiting questions and closes the window: the run ended or the launcher closes.
     */
    public void closeAll() {
        RunPrompt<?> open = this.shown;

        this.waiting.forEach(RunPrompt::refuse);
        this.waiting.clear();

        if (open != null) {
            open.refuse();
            this.close(open);
        }
    }

    private <T> void finish(@NotNull RunPrompt<T> prompt, @NotNull T answer) {
        // The window closes before the run goes on, so that the game gets the focus back first.
        this.close(prompt);
        prompt.getAnswer().complete(answer);
        this.showNext();
    }

    private void close(@NotNull RunPrompt<?> prompt) {
        View closing = this.view;

        this.shown = null;

        if (closing != null) {
            closing.onPromptClosed(prompt);
        }
    }

    private void showNext() {
        View showing = this.view;
        RunPrompt<?> next = this.shown == null && showing != null ? this.waiting.poll() : null;

        if (next != null) {
            this.shown = next;

            showing.onPromptOpened(next);
        }
    }

    private @NotNull List<@NotNull Permission> withoutProtected(@NotNull List<@NotNull Permission> permissions) {
        List<Permission> open = new ArrayList<>(permissions.size());

        for (Permission permission : permissions) {
            Path place = permission.findPath();

            if (place != null && this.protectedPlaces.isProtected(place)) {
                LOGGER.warning("PERMISSION: refused, SC4J keeps its own files there: {0}", permission);
            } else {
                open.add(permission);
            }
        }

        return open;
    }
}
