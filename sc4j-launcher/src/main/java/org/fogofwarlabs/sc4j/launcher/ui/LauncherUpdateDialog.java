package org.fogofwarlabs.sc4j.launcher.ui;

import javafx.beans.value.ObservableBooleanValue;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.fogofwarlabs.sc4j.base.system.OperatingSystemUtils;
import org.fogofwarlabs.sc4j.base.work.WorkLane;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseException;
import org.fogofwarlabs.sc4j.launcher.i18n.LauncherTexts;
import org.fogofwarlabs.sc4j.launcher.release.ReleaseNotesUtils;
import org.fogofwarlabs.sc4j.launcher.update.InvalidPackageException;
import org.fogofwarlabs.sc4j.launcher.update.LauncherRelease;
import org.fogofwarlabs.sc4j.launcher.update.LauncherUpdater;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Shows the Update dialog of a newer launcher version. The offer shows the SC4J logo, the running and the new version, the release date, the
 * download size, the release notes as plain text (left out if the release has none) and a note that the launcher restarts; its buttons are
 * Skip this version, Later and Update.
 * <p>
 * Update downloads the user package with its size and progress, checks it and unpacks it; Cancel stops the work and returns to the offer.
 * Restart starts the updater and closes the launcher; the updater starts the launcher again once the programs are replaced. While a game
 * runs, Restart only shows a message. A failed download or unpack shows its reason with Later and Retry.
 */
public final class LauncherUpdateDialog {
    private final @NotNull LauncherShell shell;
    private final @NotNull LauncherTexts texts;

    private final @NotNull LauncherUpdater updater;
    private final @NotNull LauncherRelease release;

    private final @NotNull ObservableBooleanValue running;

    private final @NotNull Runnable skip;
    private final @NotNull Runnable close;
    private final @NotNull WorkLane lane;

    private final @NotNull ModalDialog dialog;
    private final @NotNull Label note;

    private @NotNull AtomicBoolean cancelled;
    private @Nullable Future<?> work;

    /**
     * Creates a {@link LauncherUpdateDialog} instance.
     *
     * @param shell          the shell that shows the dialog
     * @param texts          the launcher texts of the display language
     * @param imageScale     the screen pixels per logical unit the logo is decoded for
     * @param updater        downloads, unpacks and applies the update
     * @param release        the newer version
     * @param runningVersion the running launcher's version
     * @param running        {@code true} while a game runs
     * @param skip           called after Skip this version closed the dialog, to save the skipped version
     * @param close          closes the launcher once the updater runs
     * @param lane           the lane that runs the download and the unpacking
     */
    public LauncherUpdateDialog(@NotNull LauncherShell shell, @NotNull LauncherTexts texts, double imageScale,
                                @NotNull LauncherUpdater updater, @NotNull LauncherRelease release, @NotNull String runningVersion,
                                @NotNull ObservableBooleanValue running, @NotNull Runnable skip, @NotNull Runnable close, @NotNull WorkLane lane) {
        double logoSize = IconSize.L.getSize();
        Label title = LabelUtils.createLabel(texts.get("update.offer"), "text-title");
        Label versions = LabelUtils.createLabel(texts.format("update.versions", runningVersion, release.getVersion()), "text-subtitle");
        HBox header = LayoutUtils.createRow(Spacing.L,
                                            new SquareImageView(ThemeUtils.loadImage(ThemeUtils.SC4J_LOGO, logoSize, imageScale), logoSize),
                                            LayoutUtils.createColumn(Spacing.XS, title, versions));
        MetaGrid facts = new MetaGrid();
        Instant publishedAt = release.findPublishedAt();
        long size = release.getPackageFile().getSize();
        String notes = ReleaseNotesUtils.toPlainText(release.getNotes());

        this.shell = shell;
        this.texts = texts;

        this.updater = updater;
        this.release = release;

        this.running = running;

        this.skip  = skip;
        this.close = close;
        this.lane  = lane;

        this.dialog = new ModalDialog(texts.get("update.title"), ModalDialog.Width.WIDE);
        this.note   = LabelUtils.createParagraph(texts.get("update.note"), "text-caption");

        this.cancelled = new AtomicBoolean(false);
        this.work      = null;

        this.dialog.addContent(header);

        if (publishedAt != null) {
            DateTimeFormatter dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(texts.getLocale());

            facts.addEntry(texts.get("update.date"), dateFormat.format(publishedAt.atZone(ZoneId.systemDefault())));
        }

        if (size > 0) {
            facts.addEntry(texts.get("update.size"), texts.formatSize(size));
        }

        if (!facts.getChildren().isEmpty()) {
            this.dialog.addContent(facts);
        }

        if (!notes.isEmpty()) {
            TextArea notesArea = TextAreaUtils.createTextArea(notes);

            VBox.setVgrow(notesArea, Priority.ALWAYS);
            this.dialog.addGrowingContent(LayoutUtils.createColumn(Spacing.XS, LabelUtils.createLabel(texts.get("update.notes"), "text-heading"),
                                                                   notesArea));
        }

        this.dialog.addContent(this.note);
    }

    /**
     * Opens the dialog with the offer.
     */
    public void open() {
        this.showOffer();
        this.shell.showDialog(this.dialog);
    }

    private void showOffer() {
        Button skipButton = ButtonUtils.createButton(this.texts.get("update.skip"), ButtonRole.SECONDARY);
        Button later = ButtonUtils.createButton(this.texts.get("update.later"), ButtonRole.SECONDARY);
        Button update = ButtonUtils.createButton(this.texts.get("update.start"), ButtonRole.PRIMARY);

        this.dialog.setButtons(List.of(skipButton), later, update);
        skipButton.setOnAction(event -> {
            this.shell.closeDialog(this.dialog);
            this.skip.run();
        });
        later.setOnAction(event -> this.shell.closeDialog(this.dialog));
        update.setOnAction(event -> this.download());
        update.requestFocus();
    }

    private void download() {
        AtomicBoolean downloadCancelled = new AtomicBoolean(false);
        Button cancel = ButtonUtils.createButton(this.texts.get("update.cancel"), ButtonRole.SECONDARY);
        long size = this.release.getPackageFile().getSize();

        this.cancelled = downloadCancelled;
        this.dialog.setButtons(cancel, null);
        cancel.setOnAction(event -> this.cancel());
        this.work = this.dialog.runWork(this.lane, share -> this.describeProgress(share, size), downloadCancelled,
                                        progress -> this.updater.download(this.release, progress),
                                        packageFile -> this.unpack(downloadCancelled, packageFile), this::describe, this::showRetry);
        cancel.requestFocus();
    }

    private @NotNull String describeProgress(double share, long size) {
        if (share < 0 || size <= 0) {
            return this.texts.get("update.downloading");
        }

        return this.texts.format("update.downloading.size", this.texts.formatSize((long) (share * size)), this.texts.formatSize(size));
    }

    private void unpack(@NotNull AtomicBoolean unpackCancelled, @NotNull Path packageFile) {
        this.work = this.dialog.runWork(this.lane, this.texts.get("update.unpacking"), unpackCancelled,
                                        progress -> this.updater.unpack(this.release, packageFile),
                                        this::showReady, this::describe, this::showRetry);
    }

    private void cancel() {
        Future<?> stopped = this.work;

        this.cancelled.set(true);
        this.work = null;

        if (stopped != null) {
            stopped.cancel(true);
        }

        this.dialog.showProgress(null, 0);
        this.showOffer();
    }

    private void showRetry() {
        Button later = ButtonUtils.createButton(this.texts.get("update.later"), ButtonRole.SECONDARY);
        Button retry = ButtonUtils.createButton(this.texts.get("update.retry"), ButtonRole.PRIMARY);

        this.work = null;
        this.dialog.setButtons(later, retry);
        later.setOnAction(event -> this.shell.closeDialog(this.dialog));
        retry.setOnAction(event -> this.download());
        retry.requestFocus();
    }

    private void showReady(@NotNull Path packageRoot) {
        Button later = ButtonUtils.createButton(this.texts.get("update.later"), ButtonRole.SECONDARY);
        Button restart = ButtonUtils.createButton(this.texts.get("update.restart"), ButtonRole.PRIMARY);

        this.work = null;
        this.note.setText(this.texts.format("update.ready", this.release.getVersion()));
        this.dialog.setButtons(later, restart);
        later.setOnAction(event -> this.shell.closeDialog(this.dialog));
        restart.setOnAction(event -> this.restart(packageRoot));
        restart.requestFocus();
    }

    private void restart(@NotNull Path packageRoot) {
        if (this.running.get()) {
            this.dialog.showMessage(this.texts.get("update.running"));

            return;
        }

        try {
            this.updater.startUpdater(packageRoot, ProcessHandle.current().pid(), OperatingSystemUtils.isCurrentSystemWindows());
        } catch (IOException exception) {
            this.dialog.showMessage(this.describe(exception));

            return;
        }

        this.close.run();
    }

    private @NotNull String describe(@NotNull Exception exception) {
        if (exception instanceof InvalidPackageException) {
            return this.texts.get("update.invalid_package");
        }

        return exception instanceof ReleaseException problem ? this.texts.describeReleaseProblem(problem.getProblem())
                                                             : this.texts.format("update.failed", exception.getMessage());
    }
}
