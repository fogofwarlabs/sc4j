package org.fogofwarlabs.sc4j.launcher;

import javafx.application.Platform;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.work.WorkLane;
import org.jetbrains.annotations.NotNull;

import java.awt.*;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * Opens folders in the system file manager through the Java desktop API, in a task of a work lane. A missing folder is created first. If the
 * desktop API cannot open files (no desktop, or no open action) or the file manager does not start, the folder's file address goes to the
 * document opener on the JavaFX thread instead.
 */
public final class FolderOpener {
    private static final @NotNull Logger LOGGER = Logger.of(FolderOpener.class);

    private static final @NotNull String TASK_LABEL = "sc4j-launcher-open-folder";

    private final @NotNull Consumer<@NotNull String> showDocument;
    private final @NotNull WorkLane lane;

    /**
     * Creates a {@link FolderOpener} instance.
     *
     * @param showDocument the action that opens a file address with the system's application, called on the JavaFX thread if the desktop API cannot open the folder
     * @param lane         the lane that opens the folders
     */
    public FolderOpener(@NotNull Consumer<@NotNull String> showDocument, @NotNull WorkLane lane) {
        this.showDocument = showDocument;
        this.lane         = lane;
    }

    /**
     * Opens a folder in the system file manager, creating it first if it is missing. Returns before the file manager starts.
     *
     * @param folder the folder
     * @throws IllegalStateException if the lane's scope is closed
     */
    public void open(@NotNull Path folder) {
        this.lane.execute(TASK_LABEL, () -> this.openNow(folder));
    }

    private void openNow(@NotNull Path folder) {
        try {
            Files.createDirectories(folder);
        } catch (IOException exception) {
            // Opens the folder anyway; the file manager reports a missing folder.
        }

        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
            try {
                Desktop.getDesktop().open(folder.toFile());

                return;
            } catch (IOException | IllegalArgumentException exception) {
                LOGGER.warning("The file manager cannot open {0}: {1}", folder, exception.getMessage());
            }
        }

        String address = folder.toUri().toString();

        Platform.runLater(() -> this.showDocument.accept(address));
    }
}
