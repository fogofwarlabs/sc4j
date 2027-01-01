package org.fogofwarlabs.sc4j.launcher.ui;

import org.fogofwarlabs.sc4j.beaconlink.protocol.file.ConfiguredNode;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseProblem;
import org.fogofwarlabs.sc4j.launcher.app.LauncherController;
import org.fogofwarlabs.sc4j.launcher.app.LauncherServices;
import org.fogofwarlabs.sc4j.launcher.app.LauncherUpdates;
import org.fogofwarlabs.sc4j.launcher.i18n.LauncherTexts;
import org.fogofwarlabs.sc4j.launcher.i18n.UiLanguage;
import org.fogofwarlabs.sc4j.launcher.nodelist.NodePingResult;
import org.fogofwarlabs.sc4j.launcher.settings.LauncherSettings;
import org.fogofwarlabs.sc4j.launcher.ui.options.OptionsScreen;
import org.fogofwarlabs.sc4j.launcher.ui.options.UpdateView;
import org.fogofwarlabs.sc4j.launcher.update.LauncherRelease;
import org.fogofwarlabs.sc4j.translate.service.model.TranslationDevice;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;

/**
 * Shows the Settings screen of a {@link LauncherWindow} and runs its actions: the UI language, the chat sound, the high-performance GPU, the
 * node list, the chat translation and the checks for a newer launcher version, whose status the screen shows. Opens the Update dialog
 * ({@link LauncherUpdateDialog}) of a newer launcher version.
 */
final class SettingsPresenter {
    private final @NotNull LauncherWindow window;
    private final @NotNull LauncherController controller;
    private final @NotNull LauncherServices services;

    private @Nullable UpdateView updateView;

    /**
     * Creates a {@link SettingsPresenter} instance; the Settings screen is created by {@link #createScreen}.
     *
     * @param window     the launcher window
     * @param controller the launcher's state and actions
     */
    SettingsPresenter(@NotNull LauncherWindow window, @NotNull LauncherController controller) {
        this.window     = window;
        this.controller = controller;
        this.services   = controller.getServices();

        this.updateView = null;
    }

    /**
     * Creates the Settings screen, in the window's current shell and texts, with the status of the checks for a newer launcher version.
     *
     * @return the created Settings screen
     */
    @NotNull OptionsScreen createScreen() {
        OptionsScreen.Actions actions = new OptionsScreen.Actions() {
            /**
             * Called when the user chooses another UI language.
             *
             * @param language the chosen language, or {@code null} to follow the operating system
             */
            @Override
            public void onLanguageChanged(@Nullable UiLanguage language) {
                SettingsPresenter.this.controller.changeLanguage(language);
                SettingsPresenter.this.window.rebuildViews();
            }

            /**
             * Called when the user mutes the chat notification sound or turns it on again.
             *
             * @param muted whether the chat notification sound is muted
             */
            @Override
            public void onChatSoundMutedChanged(boolean muted) {
                SettingsPresenter.this.controller.setChatSoundMuted(muted);
            }

            /**
             * Called when the user turns the high-performance GPU of games on or off; turning it off removes the graphics preference that
             * the runs wrote.
             *
             * @param highPerformanceGpu whether games run on the high-performance GPU
             */
            @Override
            public void onHighPerformanceGpuChanged(boolean highPerformanceGpu) {
                SettingsPresenter.this.controller.setHighPerformanceGpu(highPerformanceGpu);
            }

            /**
             * Called when the user changes the node list; the launcher saves it.
             *
             * @param nodes the new node list
             * @return the reason the list could not be saved, or {@code null} when it was saved
             */
            @Override
            public @Nullable String onNodesChanged(@NotNull List<@NotNull ConfiguredNode> nodes) {
                String problem = SettingsPresenter.this.controller.saveNodes(nodes);

                if (problem == null) {
                    SettingsPresenter.this.window.updateStatus();
                }

                return problem;
            }

            /**
             * Called when the user pings the listed nodes; the launcher pings them away from the user interface thread and delivers
             * the results on it.
             *
             * @param nodes   the nodes to ping
             * @param results receives one result per node, in the order of the nodes, on the user interface thread
             */
            @Override
            public void onPingNodes(@NotNull List<@NotNull ConfiguredNode> nodes, @NotNull Consumer<@NotNull List<@NotNull NodePingResult>> results) {
                SettingsPresenter.this.controller.pingNodes(nodes, results);
            }

            /**
             * Called when the user chooses the model the chat is translated with, and when the chosen model is deleted.
             *
             * @param presetId the id of the chosen preset, or {@code null} for Off
             */
            @Override
            public void onTranslationPresetChanged(@Nullable String presetId) {
                SettingsPresenter.this.controller.setTranslationPreset(presetId);
            }

            /**
             * Called when the user chooses the device the translation model runs on.
             *
             * @param device the chosen device
             */
            @Override
            public void onTranslationDeviceChanged(@NotNull TranslationDevice device) {
                SettingsPresenter.this.controller.setTranslationDevice(device);
            }

            /**
             * Called when the user opens a web address, such as the licence of a translation preset.
             *
             * @param address the {@code http} or {@code https} address
             */
            @Override
            public void onOpenWebsite(@NotNull String address) {
                SettingsPresenter.this.services.getShowDocument().accept(address);
            }
        };
        UpdateView.Actions updateActions = new UpdateView.Actions() {
            /**
             * Called when the user checks for a newer version.
             *
             * @param source the update source as typed
             */
            @Override
            public void onCheck(@NotNull String source) {
                SettingsPresenter.this.controller.getUpdates().check(source);
            }

            /**
             * Called when the user updates to the newer version.
             */
            @Override
            public void onUpdate() {
                SettingsPresenter.this.controller.getUpdates().open();
            }
        };
        LauncherTexts texts = this.window.getTexts();
        LauncherSettings settings = this.controller.getSettings();
        UpdateView shownUpdate = new UpdateView(texts, this.services.getVersion(), settings.getUpdateRepository(), updateActions);

        this.updateView = shownUpdate;
        this.showUpdateStatus();

        return new OptionsScreen(this.window.getShell(), texts, settings.findLanguage(), settings.isChatSoundMuted(),
                                 settings.isHighPerformanceGpu(), this.services.getGraphicsPreference().isSupported(), shownUpdate,
                                 this.controller.getNodes(), this.controller.findNodesProblem(), this.services.getNodeRunner(),
                                 this.services.getTranslation(), this.services.getBackgroundLane(), actions);
    }

    /**
     * Forgets the Settings screen after the window shows another view.
     */
    void hideScreen() {
        this.updateView = null;
    }

    /**
     * Shows the status of the checks for a newer launcher version on the Settings screen, if it is shown.
     */
    void showUpdateStatus() {
        UpdateView shown = this.updateView;
        LauncherTexts texts = this.window.getTexts();
        LauncherUpdates updates = this.controller.getUpdates();
        LauncherRelease available = updates.findAvailable();
        ReleaseProblem problem = updates.findProblem();

        if (shown == null) {
            return;
        }

        if (updates.isChecking()) {
            shown.showChecking();
        } else if (available != null) {
            shown.showStatus(texts.format("update.available", available.getVersion()), Tone.ACCENT, true);
        } else if (problem != null) {
            shown.showStatus(texts.format("update.failed", texts.describeReleaseProblem(problem)), Tone.DANGER, false);
        } else if (updates.isCurrent()) {
            shown.showStatus(texts.get("update.current"), Tone.SUCCESS, false);
        } else {
            shown.showStatus(null, Tone.NEUTRAL, false);
        }
    }

    /**
     * Opens the Update dialog of a newer launcher version, whose Skip skips the version and whose update closes the launcher for the updater.
     *
     * @param available the newer version
     */
    void openLauncherUpdate(@NotNull LauncherRelease available) {
        new LauncherUpdateDialog(this.window.getShell(), this.window.getTexts(), this.window.getImageScale(), this.services.getLauncherUpdater(),
                                 available, this.services.getVersion(), this.window.getRunning(),
                                 () -> this.controller.getUpdates().skip(available), this.window::closeForUpdate,
                                 this.services.getBackgroundLane()).open();
    }
}
