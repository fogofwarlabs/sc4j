package org.fogofwarlabs.sc4j.launcher.ui;

import javafx.application.Platform;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import org.fogofwarlabs.sc4j.base.io.LocalPathUtils;
import org.fogofwarlabs.sc4j.base.prompt.FileChoice;
import org.fogofwarlabs.sc4j.launcher.app.LauncherController;
import org.fogofwarlabs.sc4j.launcher.app.RunPrompt;
import org.fogofwarlabs.sc4j.launcher.app.RunPrompts;
import org.fogofwarlabs.sc4j.launcher.i18n.LauncherTexts;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * Shows the questions of the running mod ({@link RunPrompts}) in a window of its own above every other window, since the launcher's window is
 * minimized while a mod runs. Closing the window refuses.
 */
final class PromptPresenter implements RunPrompts.View {
    private static final double ICON_SIZE = 64;

    private static final @NotNull String PATTERN_PREFIX = "*.";
    private static final @NotNull String ALL_FILES_PATTERN = "*.*";
    private static final @NotNull String PATTERN_SEPARATOR = "; ";

    private static @NotNull FileChooser createChooser(@NotNull LauncherTexts texts, @NotNull String title, @NotNull FileChoice choice,
                                                      @Nullable File startFolder) {
        FileChooser chooser = new FileChooser();
        List<String> patterns = choice.getExtensions().stream().map(extension -> PATTERN_PREFIX + extension).toList();

        chooser.setTitle(title);
        chooser.setInitialDirectory(startFolder);

        if (patterns.isEmpty()) {
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(texts.get("prompt.files.all"), ALL_FILES_PATTERN));
        } else if (patterns.size() > 1) {
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(String.join(PATTERN_SEPARATOR, patterns), patterns));
        }

        for (String pattern : patterns) {
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(pattern, pattern));
        }

        return chooser;
    }

    /**
     * Returns the start folder if this computer has it. A share of another computer is not looked at: Windows would sign in there.
     */
    private static @Nullable File findStartFolder(@NotNull FileChoice choice) {
        Path folder = choice.findStartFolder() == null ? null : Path.of(choice.findStartFolder());

        return folder != null && !LocalPathUtils.isNetworkShare(folder) && Files.isDirectory(folder) ? folder.toFile() : null;
    }

    private static @NotNull List<@NotNull Path> toPaths(@Nullable File file) {
        return file == null ? List.of() : List.of(file.toPath());
    }

    /**
     * Adds the first extension to a name without one of the offered ones. The system asked before it replaced the typed name only, so a longer
     * name that exists already counts as cancelled.
     */
    private static @NotNull List<@NotNull Path> toSavePaths(@Nullable File file, @NotNull FileChoice choice) {
        if (file == null || choice.accepts(file.getName())) {
            return toPaths(file);
        }

        Path completed = file.toPath().resolveSibling(file.getName() + "." + choice.getExtensions().getFirst());

        return Files.exists(completed) ? List.of() : List.of(completed);
    }


    private final @NotNull LauncherController controller;
    private final @NotNull RunPrompts prompts;

    private @Nullable Stage stage;

    /**
     * Creates a {@link PromptPresenter} instance.
     *
     * @param controller the launcher's state and actions
     */
    PromptPresenter(@NotNull LauncherController controller) {
        this.controller = controller;
        this.prompts    = controller.getPrompts();

        this.stage = null;
    }

    /**
     * Called when a question comes to its turn; its window ends in one of the answer methods.
     *
     * @param prompt the question
     */
    @Override
    public void onPromptOpened(@NotNull RunPrompt<?> prompt) {
        switch (prompt) {
            case RunPrompt.Permissions question -> this.openPermissions(question);
            case RunPrompt.Files question -> this.openFiles(question);
            case RunPrompt.Website question -> this.openWebsite(question);
        }
    }

    /**
     * Called when the shown question is answered or refused.
     *
     * @param prompt the question
     */
    @Override
    public void onPromptClosed(@NotNull RunPrompt<?> prompt) {
        Stage open = this.stage;

        this.stage = null;

        if (open != null) {
            open.close();
        }
    }

    private void openPermissions(@NotNull RunPrompt.Permissions question) {
        PermissionDialog view = new PermissionDialog(this.controller.getTexts(), question,
                                                     (allowed, always) -> this.prompts.answerPermissions(question, allowed, always));

        this.openQuestion(view.getDialog(), () -> this.prompts.answerPermissions(question, List.of(), false));
    }

    private void openWebsite(@NotNull RunPrompt.Website question) {
        LauncherTexts texts = this.controller.getTexts();
        Button cancel = ButtonUtils.createButton(texts.get("link.cancel"), ButtonRole.SECONDARY);
        Button open = ButtonUtils.createButton(texts.get("link.open"), ButtonRole.PRIMARY);

        QuestionDialog view = new QuestionDialog(texts.get("prompt.website.title"), question.getRequester(),
                                                 PromptViewUtils.createAddress(question.getAddress()), List.of(), cancel, open);

        cancel.setOnAction(event -> this.prompts.answerWebsite(question, false));
        open.setOnAction(event -> this.prompts.answerWebsite(question, true));

        this.openQuestion(view, () -> this.prompts.answerWebsite(question, false));
    }

    private void openQuestion(@NotNull QuestionDialog dialog, @NotNull Runnable refuse) {
        // Closing the window counts as a button: Alt+F4 may be meant for the game.
        this.openStage(dialog.getTitle(), dialog.getRoot(), () -> {
            if (dialog.isReady()) {
                refuse.run();
            }
        });
        dialog.start();
    }

    /**
     * Opens the file window of the system over a small window that names the mod, which keeps it above a full screen game.
     */
    private void openFiles(@NotNull RunPrompt.Files question) {
        Stage owner = this.openStage(this.controller.getTexts().get("app.title"),
                                     PanelUtils.createPanelBody(PromptViewUtils.createRequester(question.getRequester())),
                                     () -> this.prompts.answerFiles(question, List.of()));

        // The file window blocks this call until it closes; the owner is laid out first, and the run may end meanwhile.
        Platform.runLater(() -> {
            if (this.stage == owner) {
                this.prompts.answerFiles(question, this.pick(question, owner));
            }
        });
    }

    private @NotNull List<@NotNull Path> pick(@NotNull RunPrompt.Files question, @NotNull Stage owner) {
        LauncherTexts texts = this.controller.getTexts();
        String modName = PromptViewUtils.escape(question.getRequester().getModName());
        FileChoice choice = question.getChoice();
        File startFolder = findStartFolder(choice);

        return switch (question.getKind()) {
            case FOLDER -> {
                DirectoryChooser chooser = new DirectoryChooser();

                chooser.setTitle(texts.format("prompt.files.folder", modName));
                chooser.setInitialDirectory(startFolder);

                yield toPaths(chooser.showDialog(owner));
            }
            case FILE -> toPaths(createChooser(texts, texts.format("prompt.files.open", modName), choice, startFolder).showOpenDialog(owner));
            case FILES -> {
                FileChooser chooser = createChooser(texts, texts.format("prompt.files.open", modName), choice, startFolder);
                List<File> files = chooser.showOpenMultipleDialog(owner);

                yield files == null ? List.of() : files.stream().map(File::toPath).toList();
            }
            case SAVE_FILE -> {
                FileChooser chooser = createChooser(texts, texts.format("prompt.files.save", modName), choice, startFolder);

                chooser.setInitialFileName(Objects.requireNonNullElse(choice.findFileName(), ""));

                yield toSavePaths(chooser.showSaveDialog(owner), choice);
            }
        };
    }

    private @NotNull Stage openStage(@NotNull String title, @NotNull Parent root, @NotNull Runnable refuse) {
        Stage opened = new Stage();
        Scene scene = new Scene(root);

        ThemeUtils.apply(scene, this.controller.getTexts().getLanguage());
        opened.setTitle(title);
        opened.getIcons().setAll(ThemeUtils.loadImage(ThemeUtils.SC4J_LOGO, ICON_SIZE, ThemeUtils.getImageScale()));
        opened.setScene(scene);
        opened.setResizable(false);
        opened.setAlwaysOnTop(true);
        opened.setOnCloseRequest(event -> {
            event.consume();
            refuse.run();
        });
        opened.show();
        opened.toFront();
        opened.requestFocus();

        this.stage = opened;

        return opened;
    }
}
