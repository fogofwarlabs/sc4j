package org.fogofwarlabs.sc4j.launcher.translation;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.work.WorkLane;
import org.fogofwarlabs.sc4j.translate.service.PresetInstallation;
import org.fogofwarlabs.sc4j.translate.service.model.TranslationPreset;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.concurrent.CancellationException;

/**
 * Downloads the missing files of one translation preset in a task of a work lane ({@link PresetInstallation#install}) and holds its progress
 * and outcome, readable from any thread.
 */
public final class PresetDownload {
    private static final @NotNull Logger LOGGER = Logger.of(PresetDownload.class);

    private static final @NotNull String TASK_LABEL = "launcher-translation-download";

    private final @NotNull PresetInstallation installation;
    private final @NotNull Runnable finished;

    private volatile long installedBytes;
    private volatile long totalBytes;

    private volatile boolean running;
    private volatile boolean cancelled;
    private volatile @Nullable String failure;

    /**
     * Creates a {@link PresetDownload} instance that has not started.
     *
     * @param installation the installation of the preset
     * @param finished     the callback run in the download's task when the download completes, is cancelled or fails
     */
    PresetDownload(@NotNull PresetInstallation installation, @NotNull Runnable finished) {
        this.installation = installation;
        this.finished     = finished;

        this.installedBytes = 0L;
        this.totalBytes     = installation.getTotalSize();

        this.running   = false;
        this.cancelled = false;
        this.failure   = null;
    }

    /**
     * @return the preset
     */
    public @NotNull TranslationPreset getPreset() {
        return this.installation.getPreset();
    }

    /**
     * @return the bytes of the preset's files installed so far, including files that were already present
     */
    public long getInstalledBytes() {
        return this.installedBytes;
    }

    /**
     * @return the size of all files of the preset in bytes
     */
    public long getTotalBytes() {
        return this.totalBytes;
    }

    /**
     * @return {@code true} if the download runs, {@code false} otherwise
     */
    public boolean isRunning() {
        return this.running;
    }

    /**
     * @return {@code true} if the download was cancelled, {@code false} otherwise
     */
    public boolean isCancelled() {
        return this.cancelled;
    }

    /**
     * @return the reason the download failed, or {@code null} while it runs or if it completed or was cancelled
     */
    public @Nullable String findFailure() {
        return this.failure;
    }

    /**
     * Starts the download in a task of a work lane.
     *
     * @param lane the lane that runs the download
     * @throws IllegalStateException if the lane's scope is closed
     */
    void start(@NotNull WorkLane lane) {
        this.running = true;

        try {
            lane.execute(TASK_LABEL, this::run);
        } catch (IllegalStateException exception) {
            this.running = false;

            throw exception;
        }
    }

    /**
     * Stops the download after the current part. The partial file is deleted; the complete files stay.
     */
    public void cancel() {
        this.cancelled = true;
        this.installation.cancel();
    }

    private void run() {
        try {
            this.installation.install((installed, total) -> {
                this.installedBytes = installed;
                this.totalBytes     = total;

                // Passes on a cancel requested before the installation started.
                if (this.cancelled) {
                    this.installation.cancel();
                }
            });

            LOGGER.info("TRANSLATION: the preset {0} is installed", this.getPreset().getId());
        } catch (CancellationException exception) {
            this.cancelled = true;
        } catch (IOException exception) {
            this.failure = String.valueOf(exception.getMessage());

            LOGGER.warning("TRANSLATION: the download of {0} failed: {1}", this.getPreset().getId(), exception.getMessage());
        } finally {
            this.running = false;
            this.finished.run();
        }
    }
}
