package org.fogofwarlabs.sc4j.base.permission;

import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.work.NoWaitSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;

/**
 * Keeps what the user decided in one run and asks about the rest. The engine creates it, checks with it before it opens a file or a socket
 * ({@link #check}) and adds what the user chose himself ({@link #grant}); the mod gets only {@link #getPermissions()}. It writes no file.
 * <p>
 * The mod's own folder is granted from the start. A grant wins over a refusal, so a folder the user refused and then picks in a file window is
 * allowed. Questions for the same or a narrower permission share one window. SC4J's own files ({@link ProtectedPlaces}) are never granted, whoever
 * names them: this class is the only one that decides it.
 */
@ClosedToMods("Ask with ModContext.getPermissions().")
public final class PermissionStore {
    private static final @NotNull Logger LOGGER = Logger.of(PermissionStore.class);

    /**
     * Holds the permissions of one open window and completes when the user answered.
     */
    private static final class Question {
        private final @NotNull List<@NotNull Permission> permissions;
        private final @NotNull CompletableFuture<Void> answered;

        private Question(@NotNull List<@NotNull Permission> permissions) {
            this.permissions = permissions;
            this.answered    = new CompletableFuture<>();
        }
    }


    private final @NotNull Path ownFolder;
    private final @NotNull ProtectedPlaces protectedPlaces;
    private final @NotNull PermissionPrompt prompt;
    private final @NotNull Executor executor;
    private final @NotNull Permissions permissions;

    private final @NotNull Object lock;
    private final @NotNull List<@NotNull PermissionGrant> grants;
    private final @NotNull List<@NotNull Permission> refusals;
    private final @NotNull Set<@NotNull Permission> closed;
    private final @NotNull List<@NotNull Question> questions;
    private final @NotNull Set<@NotNull Permission> notAsked;

    /**
     * Creates a {@link PermissionStore} instance of a test or tool that runs without an install. A mod host refuses it.
     *
     * @param ownFolder the mod's own folder, whose contents need no answer
     * @param prompt    asks the user
     * @param executor  completes the futures of {@link Permissions#request}
     */
    public PermissionStore(@NotNull Path ownFolder, @NotNull PermissionPrompt prompt, @NotNull Executor executor) {
        this(ownFolder, ProtectedPlaces.ofNone(), prompt, executor);
    }

    /**
     * Creates a {@link PermissionStore} instance.
     *
     * @param ownFolder       the mod's own folder, whose contents need no answer
     * @param protectedPlaces SC4J's own files, which are never granted
     * @param prompt          asks the user
     * @param executor        completes the futures of {@link Permissions#request}
     */
    public PermissionStore(@NotNull Path ownFolder, @NotNull ProtectedPlaces protectedPlaces, @NotNull PermissionPrompt prompt,
                           @NotNull Executor executor) {
        this.ownFolder       = ownFolder.toAbsolutePath().normalize();
        this.protectedPlaces = protectedPlaces;
        this.prompt          = prompt;
        this.executor        = executor;
        this.permissions     = new RunPermissions(this);

        this.lock      = new Object();
        this.grants    = new ArrayList<>();
        this.refusals  = new ArrayList<>();
        this.closed    = new HashSet<>();
        this.questions = new ArrayList<>();
        this.notAsked  = new HashSet<>();

        this.grants.add(new PermissionGrant(Permission.ofWriteFolder(this.ownFolder.toString())));
    }

    /**
     * @return the absolute, normalized folder of the mod
     */
    public @NotNull Path getOwnFolder() {
        return this.ownFolder;
    }

    /**
     * @return SC4J's own files, which are never granted
     */
    public @NotNull ProtectedPlaces getProtectedPlaces() {
        return this.protectedPlaces;
    }

    /**
     * @return the part a mod gets: status and requests, without the grants
     */
    public @NotNull Permissions getPermissions() {
        return this.permissions;
    }

    /**
     * Returns the grants of the run so far, without the mod's own folder, for a run that continues this one.
     *
     * @return the granted permissions
     */
    public @NotNull List<@NotNull Permission> getGrants() {
        synchronized (this.lock) {
            return this.grants.stream().skip(1).map(PermissionGrant::getPermission).toList();
        }
    }

    /**
     * Returns what is decided about a permission. Compares texts only.
     *
     * @param permission the permission
     * @return the status
     */
    public @NotNull PermissionStatus getStatus(@NotNull Permission permission) {
        synchronized (this.lock) {
            if (this.closed.contains(permission)) {
                return PermissionStatus.DENIED;
            }

            for (PermissionGrant grant : this.grants) {
                if (grant.getPermission().covers(permission)) {
                    return PermissionStatus.GRANTED;
                }
            }

            for (Permission refusal : this.refusals) {
                if (refusal.refuses(permission)) {
                    return PermissionStatus.DENIED;
                }
            }

            return PermissionStatus.UNDECIDED;
        }
    }

    /**
     * Checks whether a grant covers the permission of a real place, one without links. The place of each grant is followed too. A place without a
     * grant is not looked at.
     *
     * @param permission the permission of the real place
     * @return {@code true} if it is granted, {@code false} otherwise, also for SC4J's own files
     */
    public boolean isRealGranted(@NotNull Permission permission) {
        return this.isRealCovered(permission) && !this.isRealProtected(permission);
    }

    private boolean isRealCovered(@NotNull Permission permission) {
        if (this.getStatus(permission) == PermissionStatus.GRANTED) {
            return true;
        }

        List<PermissionGrant> current;

        synchronized (this.lock) {
            current = List.copyOf(this.grants);
        }

        // The disk is read outside the lock, so a slow drive holds up no other thread.
        for (PermissionGrant grant : current) {
            if (grant.coversReal(permission)) {
                return true;
            }
        }

        return false;
    }


    /**
     * Grants a permission for the run because the user did so himself: allowed it in the window, picked the file, dropped it, typed it on the command
     * line, or allowed it for always in an earlier run. Refuses SC4J's own files, whatever the user did.
     *
     * @param permission the permission
     * @return {@code true} if the permission is granted, {@code false} if it would open SC4J's own files
     */
    public boolean grant(@NotNull Permission permission) {
        boolean isProtected = this.isProtected(permission);

        synchronized (this.lock) {
            if (isProtected) {
                this.closed.add(permission);
            } else if (this.getStatus(permission) != PermissionStatus.GRANTED) {
                this.grants.add(new PermissionGrant(permission));
            }
        }

        if (isProtected) {
            LOGGER.warning("PERMISSION: refused, SC4J keeps its own files there: {0}", permission);
        }

        return !isProtected;
    }

    /**
     * Makes sure that permissions are granted before the engine uses what they name. Undecided ones are asked for in one window, and the thread waits
     * for the answer.
     *
     * @param permissions the permissions
     * @throws PermissionDeniedException if one is refused, or is undecided and the thread must not wait ({@link NoWaitSection}) or is interrupted
     */
    public void check(@NotNull Permission @NotNull ... permissions) throws PermissionDeniedException {
        List<Permission> needed = List.of(permissions);
        Permission undecided = null;

        for (Permission permission : needed) {
            PermissionStatus status = this.getStatus(permission);

            if (status == PermissionStatus.DENIED) {
                throw this.createDenied(permission);
            }

            if (status == PermissionStatus.UNDECIDED && undecided == null) {
                undecided = permission;
            }
        }

        if (undecided == null) {
            return;
        }

        if (NoWaitSection.isActive()) {
            this.logNotAsked(undecided);

            throw PermissionDeniedException.create(undecided, "The user was not asked for {0} yet and this thread must not wait. " +
                                                              "Ask ahead with Permissions.request.", undecided);
        }

        CompletableFuture<Void> decided = this.decide(needed);

        try {
            if (decided != null) {
                decided.get();
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();

            throw PermissionDeniedException.create(undecided, "The wait for the answer to {0} was interrupted.", undecided);
        } catch (ExecutionException exception) {
            LOGGER.exception(LogLevel.WARNING, exception, "PERMISSION: the question for {0} failed", needed);
        }

        for (Permission permission : needed) {
            if (this.getStatus(permission) != PermissionStatus.GRANTED) {
                throw this.createDenied(permission);
            }
        }
    }

    /**
     * Makes sure that a real place, one without links, that is not granted ({@link #isRealGranted}) may be used: refuses SC4J's own files, to which a
     * link or a share leads, and asks for any other place.
     *
     * @param permission the permission of the real place
     * @param question   the permission to ask for, the same or a wider one
     * @throws PermissionDeniedException if the place belongs to SC4J's own files or {@link #check} refuses the question
     */
    public void checkReal(@NotNull Permission permission, @NotNull Permission question) throws PermissionDeniedException {
        if (this.isRealProtected(permission)) {
            synchronized (this.lock) {
                this.closed.add(permission);
            }

            throw this.createDenied(permission);
        }

        this.check(question);
    }

    /**
     * Asks for the undecided permissions without waiting ({@link Permissions#request}).
     *
     * @param permissions the permissions
     * @return the future of the common status, completed by the executor or at once
     */
    @NotNull CompletableFuture<@NotNull PermissionStatus> request(@NotNull List<@NotNull Permission> permissions) {
        CompletableFuture<Void> decided = this.decide(permissions);

        return decided == null ? CompletableFuture.completedFuture(this.summarize(permissions))
                               : decided.thenApplyAsync(ignored -> this.summarize(permissions), this.executor);
    }

    private @NotNull PermissionStatus summarize(@NotNull List<@NotNull Permission> permissions) {
        for (Permission permission : permissions) {
            if (this.getStatus(permission) != PermissionStatus.GRANTED) {
                return PermissionStatus.DENIED;
            }
        }

        return PermissionStatus.GRANTED;
    }

    /**
     * Asks until each permission is granted or refused: opens one window for those nobody asked for yet and joins the open windows that decide the
     * others.
     *
     * @param permissions the permissions
     * @return the future of the end, or {@code null} if all are decided now
     */
    private @Nullable CompletableFuture<Void> decide(@NotNull List<@NotNull Permission> permissions) {
        Set<CompletableFuture<Void>> answers = new LinkedHashSet<>();
        Set<Permission> open = new LinkedHashSet<>();
        Question question = null;

        synchronized (this.lock) {
            for (Permission permission : permissions) {
                if (this.getStatus(permission) != PermissionStatus.UNDECIDED) {
                    continue;
                }

                Question pending = this.findQuestion(permission);

                if (pending != null) {
                    answers.add(pending.answered);
                } else {
                    open.add(permission);
                }
            }

            if (!open.isEmpty()) {
                question = new Question(List.copyOf(open));

                this.questions.add(question);
                answers.add(question.answered);
            }
        }

        if (answers.isEmpty()) {
            return null;
        }

        if (question != null) {
            this.ask(question);
        }

        // A refused wider permission can leave the narrower one undecided, so the rest is looked at again.
        return CompletableFuture.allOf(answers.toArray(CompletableFuture[]::new)).thenCompose(ignored -> {
            CompletableFuture<Void> rest = this.decide(permissions);

            return rest == null ? CompletableFuture.completedFuture(null) : rest;
        });
    }

    private @Nullable Question findQuestion(@NotNull Permission permission) {
        for (Question question : this.questions) {
            for (Permission asked : question.permissions) {
                if (asked.covers(permission)) {
                    return question;
                }
            }
        }

        return null;
    }

    private void ask(@NotNull Question question) {
        CompletableFuture<List<Permission>> answer;

        try {
            answer = this.prompt.ask(question.permissions).thenApply(List::copyOf);
        } catch (RuntimeException exception) {
            answer = CompletableFuture.failedFuture(exception);
        }

        answer.whenComplete((allowed, failure) -> {
            if (failure != null) {
                LOGGER.warning("PERMISSION: nobody answered, refused: {0} ({1})", question.permissions, failure.getMessage());
            }

            for (Permission permission : question.permissions) {
                if (failure == null && allowed.contains(permission)) {
                    this.grant(permission);
                } else {
                    this.refuse(permission);
                }
            }

            synchronized (this.lock) {
                this.questions.remove(question);
            }

            question.answered.complete(null);
        });
    }

    /**
     * Keeps a refusal. One of SC4J's own files refuses that place only: the user did not refuse the other folders beside it.
     */
    private void refuse(@NotNull Permission permission) {
        boolean isProtected = this.isProtected(permission);

        synchronized (this.lock) {
            if (isProtected) {
                this.closed.add(permission);
            } else {
                this.refusals.add(permission);
            }
        }
    }

    private boolean isProtected(@NotNull Permission permission) {
        Path path = permission.findPath();

        return path != null && this.protectedPlaces.isProtected(path);
    }

    private boolean isRealProtected(@NotNull Permission permission) {
        Path path = permission.findPath();

        return path != null && this.protectedPlaces.isRealProtected(path);
    }

    /**
     * Logs once per permission that nobody asked for it ahead, since a caller may treat the exception as a missing file.
     */
    private void logNotAsked(@NotNull Permission permission) {
        synchronized (this.lock) {
            if (!this.notAsked.add(permission)) {
                return;
            }
        }

        LOGGER.warning("PERMISSION: {0} was used on the thread {1}, which must not wait, before anyone asked for it", permission,
                       Thread.currentThread().getName());
    }

    private @NotNull PermissionDeniedException createDenied(@NotNull Permission permission) {
        synchronized (this.lock) {
            if (this.closed.contains(permission)) {
                return PermissionDeniedException.create(permission, "SC4J keeps its own files there, so no mod may use {0}.", permission);
            }
        }

        return PermissionDeniedException.create(permission, "The user did not allow {0}.", permission);
    }
}
