package org.fogofwarlabs.sc4j.launcher.ui;

import javafx.application.Platform;
import javafx.beans.Observable;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.StackPane;
import javafx.stage.FileChooser;
import javafx.stage.Screen;
import javafx.stage.Stage;
import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkConnectivity;
import org.fogofwarlabs.sc4j.beaconlink.peer.account.Account;
import org.fogofwarlabs.sc4j.beaconlink.peer.account.AccountBackup;
import org.fogofwarlabs.sc4j.launcher.app.*;
import org.fogofwarlabs.sc4j.launcher.catalog.ModCatalog;
import org.fogofwarlabs.sc4j.launcher.catalog.ModEntry;
import org.fogofwarlabs.sc4j.launcher.catalog.ModStatus;
import org.fogofwarlabs.sc4j.launcher.i18n.LauncherTexts;
import org.fogofwarlabs.sc4j.launcher.install.ModReleaseState;
import org.fogofwarlabs.sc4j.launcher.launch.RuntimeRun;
import org.fogofwarlabs.sc4j.launcher.session.LauncherSessionView;
import org.fogofwarlabs.sc4j.launcher.settings.WindowState;
import org.fogofwarlabs.sc4j.launcher.translation.LauncherTranslation;
import org.fogofwarlabs.sc4j.launcher.ui.accounts.LoginScreen;
import org.fogofwarlabs.sc4j.launcher.ui.mods.ModReleaseDialogs;
import org.fogofwarlabs.sc4j.launcher.ui.run.RunScreen;
import org.fogofwarlabs.sc4j.launcher.ui.session.ChatAlerts;
import org.fogofwarlabs.sc4j.launcher.ui.session.ChatTranslations;
import org.fogofwarlabs.sc4j.launcher.ui.session.Conversations;
import org.fogofwarlabs.sc4j.launcher.update.LauncherRelease;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.net.nat.firewall.FirewallState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Shows the launcher window for a {@link LauncherController}: the login step and, once logged in, the screens in the shell, the launcher's
 * notices above every screen ({@link LauncherNotices}) and the dialogs of the window; the controller holds the state and runs the actions.
 * The Mods screen ({@link ModsPresenter}), the Settings screen ({@link SettingsPresenter}) and the views of the logged-in session
 * ({@link SessionPresenter}) are shown by parts of the window.
 * <p>
 * The launcher starts on the login step, with the most recently used account selected; without any account it opens the New account dialog
 * there. Logging in opens the account's session ({@link LauncherSessionView}), whose chat runs from then on whichever screen is shown, and
 * the Chat screen; the account and its menu are at the right end of the app bar, and the Chat screen shows the session's channels and
 * whispers; Whisper in the menu's Friends opens the friend's conversation there. The Chat entry of the navigation shows a dot while a line or
 * a whisper is unread ({@link Conversations#hasUnread()}), and a line or whisper that arrives in a conversation the user is not looking at
 * plays the chat sound unless the launcher settings mute it ({@link ChatAlerts}). While the preset chosen in the launcher settings is
 * installed, the chat lines of other players are translated ({@link LauncherTranslation}, {@link ChatTranslations}). The network warning
 * ({@link LinkConnectivity#RESTRICTED}) shows with its Close button, and the firewall warning ({@link FirewallState#NO_RULE},
 * {@link FirewallState#BLOCKED}) with Allow, which asks the user's approval to allow the launcher, and Close. Log out, from the account menu,
 * closes the session and returns to the login step. Closing the window asks first: Minimize, the default, minimizes the window and keeps the
 * session and its chat running; Quit closes the session and the launcher; Cancel keeps the window. A running game keeps running after a log
 * out or a quit.
 * <p>
 * While the runtime runs, the window is minimized; it comes back when the runtime ends and shows the run's report. Closing the launcher does
 * not stop a running runtime.
 * <p>
 * The Update dialog ({@link LauncherUpdateDialog}) of a newer launcher version opens when the controller offers it, and the version is shown
 * in a notice above every screen, unless the player skipped it, and on the Settings screen, which also checks on demand. Mods are installed,
 * updated, reinstalled and switched to another release from the Mods screen ({@link ModReleaseDialogs}); starting a mod that is not known to
 * be its latest release asks first ({@link ModReleaseState}).
 * <p>
 * Sizes are JavaFX logical units, which grow with the display scale. The window opens at its saved bounds when they are on a screen, else
 * centred on the primary screen; its size and smallest size are cut to the free area of that screen, so that it fits at any display scale.
 * Images are decoded for the largest display scale of the screens ({@link ThemeUtils#getImageScale}). When the display changes while the
 * window is open (a monitor is plugged in or out, a screen's scale changes, or the window moves to a screen of another scale), the images are
 * decoded again for the new scale and the window is fitted to the screen it is on, without a restart ({@link #fitDisplay}).
 */
public final class LauncherWindow {
    private static final @NotNull LauncherShell.Section FIRST_SECTION = LauncherShell.Section.CHAT;

    private static final double DEFAULT_WIDTH = 1280;
    private static final double DEFAULT_HEIGHT = 800;
    private static final double MINIMUM_WIDTH = 1100;
    private static final double MINIMUM_HEIGHT = 720;
    private static final double WINDOW_ICON_SIZE = 64;
    /**
     * The height of the strip along the top of a saved window that must be on a screen for the saved bounds to be used: the title bar.
     */
    private static final double TITLE_BAR_HEIGHT = 32;
    private static final double HALF = 2;

    private static final @NotNull String BACKUP_FILE_PATTERN = "*" + AccountBackup.FILE_EXTENSION;
    private static final @NotNull String KEY_FILE_PATTERN = "*.key";
    private static final @NotNull String ALL_FILES_PATTERN = "*.*";

    /**
     * Shows the controller's changes in the window.
     */
    private final class ControllerEvents implements LauncherController.Listener {
        /**
         * Called after the session of the logged-in account published new views.
         */
        @Override
        public void onSessionChanged() {
            SessionPresenter shown = LauncherWindow.this.session;

            if (shown != null) {
                shown.showChange();
            } else {
                LauncherWindow.this.updateChatDot();
            }
        }

        /**
         * Called when the launcher's notices changed: a settings file problem, why the last update failed, a newer launcher version, the
         * network warning or the firewall warning.
         */
        @Override
        public void onNoticesChanged() {
            LauncherWindow.this.updateNotices();
        }

        /**
         * Called after the mods folder was scanned again ({@link InstalledMods#getCatalog}).
         */
        @Override
        public void onCatalogChanged() {
            LauncherWindow.this.showCatalog();
        }

        /**
         * Called when the newer releases of the installed mods changed ({@link InstalledMods#getUpdateTags}).
         */
        @Override
        public void onModUpdatesChanged() {
            LauncherWindow.this.mods.showUpdates();
        }

        /**
         * Called when a look for a newer launcher version started or ended ({@link LauncherUpdates#isChecking}).
         */
        @Override
        public void onUpdateStatusChanged() {
            LauncherWindow.this.settings.showUpdateStatus();
        }

        /**
         * Called when the launcher opens the Update dialog of a newer launcher version.
         *
         * @param release the newer version
         */
        @Override
        public void onLauncherUpdateOpened(@NotNull LauncherRelease release) {
            LauncherWindow.this.settings.openLauncherUpdate(release);
        }

        /**
         * Called when a game started or ended ({@link RunControl#isRunning}).
         */
        @Override
        public void onRunningChanged() {
            LauncherWindow.this.running.set(LauncherWindow.this.controller.getRuns().isRunning());
        }

        /**
         * Called when the runtime of a run printed a line, after the run recorded it.
         *
         * @param run  the run
         * @param line the line without its line terminator
         */
        @Override
        public void onRunOutput(@NotNull RuntimeRun run, @NotNull String line) {
            RunScreen shown = LauncherWindow.this.runScreen;

            if (shown != null && LauncherWindow.this.controller.getRuns().getRun() == run) {
                shown.appendOutput(line);
            }
        }

        /**
         * Called when the runtime of a run ended, after the run recorded its end.
         *
         * @param run the run
         */
        @Override
        public void onRunFinished(@NotNull RuntimeRun run) {
            LauncherWindow.this.showRunEnd(run);
        }
    }


    /**
     * Finds the screen whose free area (the visual bounds) the title bar of a saved window touches.
     *
     * @param saved   the saved window state
     * @param screens the visual bounds of the screens, in JavaFX screen coordinates
     * @return the visual bounds of the first such screen, or {@code null} when the saved window is on no screen
     */
    static @Nullable Rectangle2D findScreen(@NotNull WindowState saved, @NotNull List<@NotNull Rectangle2D> screens) {
        for (Rectangle2D screen : screens) {
            if (screen.intersects(saved.getX(), saved.getY(), saved.getWidth(), TITLE_BAR_HEIGHT)) {
                return screen;
            }
        }

        return null;
    }

    /**
     * Places the window on a screen: at the saved bounds, or at the default size centred, cut to the screen's free area and moved inside it.
     *
     * @param saved  the saved window state on this screen, or {@code null} for the default bounds
     * @param screen the free area (visual bounds) of the screen, in JavaFX screen coordinates
     * @return the window bounds
     */
    static @NotNull Rectangle2D placeWindow(@Nullable WindowState saved, @NotNull Rectangle2D screen) {
        double width = Math.min(saved == null ? DEFAULT_WIDTH : Math.max(MINIMUM_WIDTH, saved.getWidth()), screen.getWidth());
        double height = Math.min(saved == null ? DEFAULT_HEIGHT : Math.max(MINIMUM_HEIGHT, saved.getHeight()), screen.getHeight());
        double x = saved == null ? screen.getMinX() + (screen.getWidth() - width) / HALF : saved.getX();
        double y = saved == null ? screen.getMinY() + (screen.getHeight() - height) / HALF : saved.getY();

        return new Rectangle2D(Math.clamp(x, screen.getMinX(), screen.getMaxX() - width), Math.clamp(y, screen.getMinY(), screen.getMaxY() - height),
                               width, height);
    }


    private final @NotNull Stage stage;
    private final @NotNull Scene scene;

    private final @NotNull LauncherController controller;
    private final @NotNull LauncherServices services;

    private final @NotNull SimpleBooleanProperty running;

    private double imageScale;

    private @NotNull LauncherTexts texts;
    private @NotNull LauncherShell shell;
    private @NotNull LoginScreen loginScreen;

    private @NotNull LauncherShell.Section section;
    private @Nullable RunScreen runScreen;
    private @Nullable ModalDialog closeDialog;

    private final @NotNull LauncherNotices notices;
    private final @NotNull ModsPresenter mods;
    private final @NotNull SettingsPresenter settings;
    private @Nullable SessionPresenter session;

    /**
     * Creates a {@link LauncherWindow} instance, follows the controller's changes and lays out the login step in the window's scene.
     *
     * @param stage      the primary stage
     * @param controller the launcher's state and actions
     */
    public LauncherWindow(@NotNull Stage stage, @NotNull LauncherController controller) {
        this.stage = stage;
        this.scene = new Scene(new StackPane(), DEFAULT_WIDTH, DEFAULT_HEIGHT);

        this.controller = controller;
        this.services   = controller.getServices();

        this.running = new SimpleBooleanProperty(controller.getRuns().isRunning());

        this.imageScale = ThemeUtils.getImageScale();

        this.texts       = controller.getTexts();
        this.shell       = this.createShell();
        this.loginScreen = this.createLoginScreen();

        this.section     = LauncherShell.Section.MODS;
        this.runScreen   = null;
        this.closeDialog = null;

        this.notices  = new LauncherNotices(controller);
        this.mods     = new ModsPresenter(this, controller);
        this.settings = new SettingsPresenter(this, controller);
        this.session  = null;

        this.controller.setListener(new ControllerEvents());
        this.stage.setScene(this.scene);
        this.stage.setOnCloseRequest(event -> {
            event.consume();
            this.openCloseDialog();
        });
        this.installViews();
    }

    /**
     * @return the primary stage
     */
    @NotNull Stage getStage() {
        return this.stage;
    }

    /**
     * @return whether a game runs, which the views that start or update follow
     */
    @NotNull SimpleBooleanProperty getRunning() {
        return this.running;
    }

    /**
     * @return the screen pixels per logical unit the images are decoded for
     */
    double getImageScale() {
        return this.imageScale;
    }

    /**
     * @return the texts of the shown views
     */
    @NotNull LauncherTexts getTexts() {
        return this.texts;
    }

    /**
     * @return the shell of the shown views
     */
    @NotNull LauncherShell getShell() {
        return this.shell;
    }

    /**
     * @return the section shown last
     */
    @NotNull LauncherShell.Section getSection() {
        return this.section;
    }


    /**
     * Shows the window with the saved window state.
     */
    public void show() {
        WindowState saved = this.controller.getSettings().getWindow();
        List<Rectangle2D> screens = new ArrayList<>();

        for (Screen screen : Screen.getScreens()) {
            screens.add(screen.getVisualBounds());
        }

        Rectangle2D savedScreen = saved == null ? null : findScreen(saved, screens);
        WindowState placed = savedScreen == null ? null : saved;
        Rectangle2D area = savedScreen != null ? savedScreen : Screen.getPrimary().getVisualBounds();
        Rectangle2D bounds = placeWindow(placed, area);

        this.stage.getIcons().setAll(ThemeUtils.loadImage(ThemeUtils.SC4J_LOGO, WINDOW_ICON_SIZE, this.imageScale));
        this.stage.setMinWidth(Math.min(MINIMUM_WIDTH, area.getWidth()));
        this.stage.setMinHeight(Math.min(MINIMUM_HEIGHT, area.getHeight()));
        this.stage.setX(bounds.getMinX());
        this.stage.setY(bounds.getMinY());
        this.stage.setWidth(bounds.getWidth());
        this.stage.setHeight(bounds.getHeight());

        if (placed != null) {
            this.stage.setMaximized(placed.isMaximized());
        }

        this.stage.show();

        Screen.getScreens().addListener((Observable changed) -> this.onDisplayChanged());
        this.stage.outputScaleXProperty().addListener((property, oldScale, newScale) -> this.onDisplayChanged());
        this.stage.outputScaleYProperty().addListener((property, oldScale, newScale) -> this.onDisplayChanged());
    }

    /**
     * Fits the window to a changed display: images are decoded again when the image scale changed, and the window's smallest size and,
     * when the window does not fit, its bounds are cut to the free area of the screen it is on.
     *
     * @param imageScale the screen pixels per logical unit the images are decoded for ({@link ThemeUtils#getImageScale})
     * @param screen     the free area (visual bounds) of the screen the window is on, in JavaFX screen coordinates
     */
    void fitDisplay(double imageScale, @NotNull Rectangle2D screen) {
        this.stage.setMinWidth(Math.min(MINIMUM_WIDTH, screen.getWidth()));
        this.stage.setMinHeight(Math.min(MINIMUM_HEIGHT, screen.getHeight()));

        if (!this.stage.isMaximized() && (this.stage.getWidth() > screen.getWidth() || this.stage.getHeight() > screen.getHeight())) {
            WindowState current = new WindowState((int) this.stage.getX(), (int) this.stage.getY(),
                                                  (int) this.stage.getWidth(), (int) this.stage.getHeight(),
                                                  false);
            Rectangle2D bounds = placeWindow(current, screen);

            this.stage.setX(bounds.getMinX());
            this.stage.setY(bounds.getMinY());
            this.stage.setWidth(bounds.getWidth());
            this.stage.setHeight(bounds.getHeight());
        }

        if (imageScale != this.imageScale) {
            this.imageScale = imageScale;
            this.stage.getIcons().setAll(ThemeUtils.loadImage(ThemeUtils.SC4J_LOGO, WINDOW_ICON_SIZE, imageScale));
            this.rebuildViews();
        }
    }

    private void onDisplayChanged() {
        double centerX = this.stage.getX() + this.stage.getWidth() / HALF;
        double centerY = this.stage.getY() + this.stage.getHeight() / HALF;
        List<Screen> screens = Screen.getScreensForRectangle(centerX, centerY, 1, 1);
        Screen screen = screens.isEmpty() ? Screen.getPrimary() : screens.getFirst();

        this.fitDisplay(ThemeUtils.getImageScale(), screen.getVisualBounds());
    }

    private @NotNull List<@NotNull Account> listAccounts() {
        try {
            return this.services.getAccountStore().list();
        } catch (IOException exception) {
            return List.of();
        }
    }

    private @NotNull LauncherShell createShell() {
        return new LauncherShell(this.texts, this.services.getInstall(), this.imageScale, this::showSection, this::showAbout, this::openAccountMenu);
    }

    private @NotNull LoginScreen createLoginScreen() {
        return new LoginScreen(this.services.getAccountStore(), this.texts, new LoginScreen.Actions() {
            /**
             * Called when the user logs in to an account.
             *
             * @param account the account, with its use recorded
             */
            @Override
            public void onLogIn(@NotNull Account account) {
                LauncherWindow.this.logIn(account);
            }

            /**
             * Asks the user for the file to import.
             *
             * @return the chosen file, or {@code null} if the user cancelled
             */
            @Override
            public @Nullable Path chooseImportFile() {
                FileChooser chooser = LauncherWindow.this.createAccountFileChooser(LauncherWindow.this.texts.get("accounts.import.title"));
                String allFiles = LauncherWindow.this.texts.get("accounts.file.all");

                chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(allFiles, ALL_FILES_PATTERN));

                File file = chooser.showOpenDialog(LauncherWindow.this.stage);

                return file == null ? null : file.toPath();
            }

            /**
             * Asks the user where to save a backup.
             *
             * @param fileName the suggested file name
             * @return the chosen file, or {@code null} if the user cancelled
             */
            @Override
            public @Nullable Path chooseExportFile(@NotNull String fileName) {
                FileChooser chooser = LauncherWindow.this.createAccountFileChooser(LauncherWindow.this.texts.get("accounts.export.title"));

                chooser.setInitialFileName(fileName);

                File file = chooser.showSaveDialog(LauncherWindow.this.stage);

                return file == null ? null : file.toPath();
            }
        });
    }

    private @NotNull FileChooser createAccountFileChooser(@NotNull String title) {
        FileChooser chooser = new FileChooser();

        chooser.setTitle(title);
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(this.texts.get("accounts.file.backup"),
                                                                          BACKUP_FILE_PATTERN, KEY_FILE_PATTERN));

        return chooser;
    }

    /**
     * Logs in: opens the account's session with the views of its chat, shows the account and its menu in the app bar and opens the Chat
     * screen with the mod selected last on the Mods screen.
     */
    private void logIn(@NotNull Account loggedIn) {
        this.controller.logIn(loggedIn, opened -> {
            this.session = new SessionPresenter(this, this.controller, loggedIn, opened);
            this.section = FIRST_SECTION;
        });
        this.showSection(FIRST_SECTION);
        this.mods.selectLastMod();
        this.controller.getUpdates().offer();
    }

    /**
     * Shows the dot of the Chat entry while a line or a whisper is unread.
     */
    void updateChatDot() {
        SessionPresenter shown = this.session;

        this.shell.setNavigationDotShown(LauncherShell.Section.CHAT, shown != null && shown.hasUnread());
    }

    /**
     * Logs out: closes the account's session and returns to the login step.
     */
    void logOut() {
        this.closeSession();
        this.showLogin();
    }

    private void closeSession() {
        SessionPresenter closed = this.session;

        this.session = null;

        if (closed != null) {
            closed.close();
        }

        this.controller.closeSession();
    }

    private void openAccountMenu() {
        SessionPresenter shown = this.session;

        if (shown != null) {
            shown.openAccountMenu();
        }
    }

    /**
     * Shows the mods scanned again: the Mods screen is built again, with the mod selected last, and the status bar counts them.
     */
    private void showCatalog() {
        this.mods.rebuild();

        this.updateStatus();

        if (this.controller.getAccount() != null && this.section == LauncherShell.Section.MODS) {
            this.showSection(LauncherShell.Section.MODS);
        }

        this.mods.selectLastMod();
    }

    /**
     * Closes the launcher for the updater: quits ({@link #quit}) and ends the application.
     */
    void closeForUpdate() {
        this.quit();
        Platform.exit();
    }

    /**
     * Quits the launcher: stops the automatic update looks, saves the window state, closes the session and closes the window.
     */
    private void quit() {
        this.controller.stopChecks();
        this.controller.saveWindow(new WindowState((int) this.stage.getX(), (int) this.stage.getY(),
                                                   (int) this.stage.getWidth(), (int) this.stage.getHeight(),
                                                   this.stage.isMaximized()));
        this.closeSession();
        this.stage.close();
    }

    /**
     * Opens the dialog of a close request over the window, brought back from the task bar: Minimize, the default action, minimizes the
     * window and keeps the session and its chat running; Quit quits ({@link #quit}); Cancel or Escape keeps the window. A request while the
     * dialog is shown does nothing.
     */
    private void openCloseDialog() {
        ModalDialog shown = this.closeDialog;

        if (shown != null && shown.getRoot().getScene() != null) {
            return;
        }

        ModalDialog dialog = new ModalDialog(this.texts.get("close.title"));
        Button minimize = ButtonUtils.createButton(this.texts.get("close.minimize"), ButtonRole.PRIMARY);
        Button quit = ButtonUtils.createButton(this.texts.get("close.quit"), ButtonRole.TEXT_ONLY);
        Button cancel = ButtonUtils.createButton(this.texts.get("close.cancel"), ButtonRole.SECONDARY);

        dialog.addContent(LabelUtils.createParagraph(this.texts.get("close.text")));
        dialog.setButtons(List.of(quit), cancel, minimize);
        minimize.setOnAction(event -> {
            this.shell.closeDialog(dialog);
            this.stage.setIconified(true);
        });
        quit.setOnAction(event -> {
            this.shell.closeDialog(dialog);
            this.quit();
        });
        cancel.setOnAction(event -> this.shell.closeDialog(dialog));

        this.closeDialog = dialog;
        this.stage.setIconified(false);
        this.shell.showDialog(dialog);
        minimize.requestFocus();
    }

    /**
     * Builds the views again in the current texts and image scale and shows the current view.
     */
    void rebuildViews() {
        SessionPresenter shown = this.session;

        this.texts       = this.controller.getTexts();
        this.shell       = this.createShell();
        this.loginScreen = this.createLoginScreen();

        this.mods.rebuild();

        if (shown != null) {
            shown.rebuildAccountMenu();
        }

        this.installViews();
    }

    /**
     * Puts the shell into the scene and shows the current view: the login step, or the current screen with the mod selected last.
     */
    private void installViews() {
        this.scene.setRoot(this.shell.getRoot());
        ThemeUtils.apply(this.scene, this.texts.getLanguage());
        this.stage.setTitle(this.texts.get("app.title"));
        this.updateStatus();

        if (this.controller.getAccount() == null) {
            this.showLogin();
        } else {
            this.showSection(this.section);
            this.mods.selectLastMod();
        }
    }

    /**
     * Shows the number of mods, mods with errors and nodes in the status bar.
     */
    void updateStatus() {
        ModCatalog catalog = this.controller.getMods().getCatalog();
        String catalogText = this.texts.formatCount("status.mods", catalog.getEntries().size());
        int errors = catalog.countStatus(ModStatus.ERROR);

        if (errors > 0) {
            catalogText = catalogText + ", " + this.texts.formatCount("status.errors", errors);
        }

        this.shell.setStatus(catalogText, this.texts.formatCount("status.nodes", this.controller.getNodes().size()));
    }

    /**
     * Shows the login step; without any account it opens the New account dialog there.
     */
    private void showLogin() {
        this.runScreen = null;
        this.loginScreen.refresh();
        this.shell.showLogin(this.notices.addTo(this.loginScreen.getRoot(), this.texts, this.section == LauncherShell.Section.MODS));

        if (this.listAccounts().isEmpty()) {
            this.loginScreen.openNewAccount();
        }
    }

    /**
     * Shows a section of the shell with the launcher's notices above it.
     *
     * @param shown the section
     */
    void showSection(@NotNull LauncherShell.Section shown) {
        Node content = switch (shown) {
            case MODS -> this.mods.getScreen().getRoot();
            case RUN -> this.createRunScreen().getRoot();
            case CHAT -> this.requireSession().createChatScreen().getRoot();
            case SETTINGS -> this.settings.createScreen().getRoot();
        };
        SessionPresenter openedSession = this.session;

        this.section = shown;

        if (shown != LauncherShell.Section.RUN) {
            this.runScreen = null;
        }

        if (shown != LauncherShell.Section.CHAT && openedSession != null) {
            openedSession.hideChatScreen();
        }

        if (shown != LauncherShell.Section.SETTINGS) {
            this.settings.hideScreen();
        }

        this.shell.show(shown, this.notices.addTo(content, this.texts, shown == LauncherShell.Section.MODS));
        this.updateChatDot();
    }

    private @NotNull SessionPresenter requireSession() {
        SessionPresenter shown = this.session;

        if (shown == null) {
            throw Exceptions.newIllegalStateException("The Chat screen needs a logged-in account.");
        }

        return shown;
    }

    private void updateNotices() {
        this.notices.update(this.texts, this.section == LauncherShell.Section.MODS);
    }

    private @NotNull RunScreen createRunScreen() {
        RunScreen screen = new RunScreen(this.controller.getRuns().getRun(), this.texts, new RunScreen.Actions() {
            /**
             * Called when the user opens the run's log folder.
             *
             * @param run the run
             */
            @Override
            public void onOpenLogFolder(@NotNull RuntimeRun run) {
                LauncherWindow.this.services.getOpenFolder().accept(run.getCommandLine().getLogDirectory());
            }

            /**
             * Called when the user copies the run's report.
             *
             * @param text the report text
             */
            @Override
            public void onCopy(@NotNull String text) {
                LauncherWindow.this.copy(text);
            }

            /**
             * Called when the user stops the running runtime.
             *
             * @param run the run
             */
            @Override
            public void onStop(@NotNull RuntimeRun run) {
                LauncherWindow.this.controller.getRuns().stop(run);
            }

            /**
             * Called when the user wants to run the mod again; the launcher shows its settings.
             *
             * @param run the run
             */
            @Override
            public void onRunAgain(@NotNull RuntimeRun run) {
                LauncherWindow.this.showSection(LauncherShell.Section.MODS);
            }
        });

        this.runScreen = screen;

        return screen;
    }

    private void showAbout() {
        List<ModManifest> manifests = new ArrayList<>();

        for (ModEntry entry : this.controller.getMods().getCatalog().getEntries()) {
            ModManifest manifest = entry.getManifest();

            if (manifest != null) {
                manifests.add(manifest);
            }
        }

        new AboutDialog(this.shell, this.texts, this.services.getVersion(), this.imageScale, manifests, this.services.getShowDocument()).open();
    }

    /**
     * Brings the window back when the runtime of a run ended and shows the run's report, unless the user logged out.
     */
    private void showRunEnd(@NotNull RuntimeRun target) {
        this.stage.setIconified(false);
        this.stage.toFront();

        if (this.controller.getAccount() == null) {
            this.loginScreen.refresh();
        } else if (this.controller.getRuns().getRun() == target) {
            this.showSection(LauncherShell.Section.RUN);
        }
    }

    /**
     * Puts a text on the clipboard.
     *
     * @param text the text for the clipboard
     */
    void copy(@NotNull String text) {
        ClipboardContent content = new ClipboardContent();

        content.putString(text);
        Clipboard.getSystemClipboard().setContent(content);
    }
}
