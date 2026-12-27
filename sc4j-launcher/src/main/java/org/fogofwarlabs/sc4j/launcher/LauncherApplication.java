package org.fogofwarlabs.sc4j.launcher;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.stage.Stage;
import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.WorkLane;
import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.base.work.WorkSettings;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.launcher.app.LauncherController;
import org.fogofwarlabs.sc4j.launcher.app.LauncherServices;
import org.fogofwarlabs.sc4j.launcher.launch.LauncherLinkHost;
import org.fogofwarlabs.sc4j.launcher.node.LauncherNodeRunner;
import org.fogofwarlabs.sc4j.launcher.session.LauncherSession;
import org.fogofwarlabs.sc4j.launcher.translation.LauncherTranslation;
import org.fogofwarlabs.sc4j.launcher.ui.LauncherWindow;
import org.fogofwarlabs.sc4j.launcher.ui.session.ChatTone;
import org.fogofwarlabs.sc4j.translate.link.TranslationLinkService;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * Runs the launcher window as a JavaFX application. {@link LauncherMain} starts it with the install folder as the named parameter
 * {@code --install=<dir>}.
 * <p>
 * The application opens the launcher's services once ({@link LauncherServices#open}) and closes them when it stops: the launcher's link to
 * the started runtimes ({@link LauncherLinkHost}), on which the translation ({@link LauncherTranslation}) answers the runtimes' requests
 * ({@link TranslationLinkService}), and the launcher's Beacon.Link node ({@link LauncherNodeRunner}). A logged-in account's Beacon.Link
 * session is a {@link LauncherSession} that publishes its changes on the JavaFX thread. The chat sound is the synthesized {@link ChatTone}.
 * Folders open in the system file manager ({@link FolderOpener}), web addresses through the JavaFX host services.
 * <p>
 * The window ({@link LauncherWindow}) shows the launcher's state ({@link LauncherController}). Once it is shown, the launcher runs its start
 * checks ({@link LauncherController#startChecks}).
 */
public final class LauncherApplication extends Application {
    private static final @NotNull String DEVELOPMENT_VERSION = "development";

    private @Nullable LauncherServices services;

    /**
     * Creates a {@link LauncherApplication} instance. Called by JavaFX.
     */
    public LauncherApplication() {
        this.services = null;
    }

    /**
     * The main entry point for all JavaFX applications. The start method is called after the init method has returned,
     * and after the system is ready for the application to begin running.
     *
     * @param primaryStage the primary stage for this application, onto which the application scene can be set
     * @throws IllegalStateException if the launcher was started without the install parameter
     */
    @Override
    public void start(@NotNull Stage primaryStage) {
        String installParameter = this.getParameters().getNamed().get(LauncherMain.INSTALL_PARAMETER);
        String version = LauncherApplication.class.getPackage().getImplementationVersion();

        if (installParameter == null) {
            throw Exceptions.newIllegalStateException("The launcher needs the parameter --{0}=<dir>.", LauncherMain.INSTALL_PARAMETER);
        }

        InstallLayout install = InstallLayout.of(Path.of(installParameter));
        Consumer<String> showDocument = document -> this.getHostServices().showDocument(document);
        WorkService work = WorkService.create(WorkSettings.createDefault());
        WorkLane lane = work.getRoot().getBlocking();
        FolderOpener folderOpener = new FolderOpener(showDocument, lane);
        LauncherServices opened = LauncherServices.open(install, version == null ? DEVELOPMENT_VERSION : version, showDocument, folderOpener::open,
                                                        new ChatTone(lane)::play, Platform::runLater, work);
        LauncherController controller;
        LauncherWindow window;

        this.services = opened;
        controller    = new LauncherController(opened, Platform::runLater);
        window        = new LauncherWindow(primaryStage, controller);

        window.show();
        controller.startChecks();
    }

    /**
     * This method is called when the application should stop, and provides a convenient place to prepare for application exit and destroy
     * resources.
     */
    @Override
    public void stop() {
        LauncherServices closing = this.services;

        this.services = null;

        if (closing != null) {
            closing.close();
        }
    }
}
