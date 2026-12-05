package org.fogofwarlabs.sc4j.launcher.update;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.catalog.ReleaseCodecUtils;
import org.fogofwarlabs.sc4j.runtime.link.LinkRequestHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Answers the runtimes' requests of the release service {@value ReleaseCodecUtils#SERVICE_NAME} on the launcher link with the launcher's own
 * look for the latest release of its update repository, so a run does not read the release again: the latest version the last look read, no
 * bytes after a look that could not read it, and a failure while the launcher has not looked (a development build looks only when the player
 * asks), so the run reads the release itself. A request while a look runs is answered when the look ends. The launcher tells it when a look
 * starts ({@link #startLook}) and ends ({@link #finishLook}); its methods may be called from any thread.
 */
public final class LauncherReleaseService implements LinkRequestHandler {
    private final @NotNull List<@NotNull CompletableFuture<byte @NotNull []>> waiting;

    private boolean looking;
    private boolean looked;
    private @Nullable SemanticVersion latestVersion;

    /**
     * Creates a {@link LauncherReleaseService} instance before any look.
     */
    public LauncherReleaseService() {
        this.waiting = new ArrayList<>();

        this.looking       = false;
        this.looked        = false;
        this.latestVersion = null;
    }

    /**
     * Tells that a look for the latest release starts: the requests from now on wait for its end.
     */
    public synchronized void startLook() {
        this.looking = true;
    }

    /**
     * Tells that a look for the latest release ended and answers the requests that waited for it.
     *
     * @param latestVersion the version of the latest release the look read, or {@code null} if it could not read it
     */
    public void finishLook(@Nullable SemanticVersion latestVersion) {
        List<CompletableFuture<byte[]>> answered;

        synchronized (this) {
            this.looking       = false;
            this.looked        = true;
            this.latestVersion = latestVersion;

            answered = List.copyOf(this.waiting);
            this.waiting.clear();
        }

        for (CompletableFuture<byte[]> request : answered) {
            request.complete(ReleaseCodecUtils.encodeLatestVersion(latestVersion));
        }
    }

    /**
     * Handles a request. A future that fails, or an exception thrown here, answers the client with a failure that carries the message.
     * <p>
     * The answer is the latest version of the last look, given when the look that runs ends; the future fails while the launcher has not looked.
     *
     * @param payload the request payload
     * @return the future of the response payload
     */
    @Override
    public synchronized @NotNull CompletableFuture<byte @NotNull []> handle(byte @NotNull [] payload) {
        if (this.looking) {
            CompletableFuture<byte[]> answer = new CompletableFuture<>();

            this.waiting.add(answer);

            return answer;
        }

        if (!this.looked) {
            return CompletableFuture.failedFuture(Exceptions.newIllegalStateException("The launcher has not looked for the latest release."));
        }

        return CompletableFuture.completedFuture(ReleaseCodecUtils.encodeLatestVersion(this.latestVersion));
    }
}
