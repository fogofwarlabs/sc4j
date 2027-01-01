package org.fogofwarlabs.sc4j.launcher.ui;

import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.fogofwarlabs.sc4j.launcher.app.LauncherController;
import org.fogofwarlabs.sc4j.launcher.i18n.LauncherTexts;
import org.fogofwarlabs.sc4j.launcher.update.LauncherRelease;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Shows the launcher's notices above the content of every view: a settings file problem, an install folder path too long for the link to the
 * games, the last update failure, an available launcher update with its Update button, the network warning with its Close button, the
 * firewall warning with its Allow and Close buttons and, on the Mods screen, a mods folder problem.
 */
final class LauncherNotices {
    private final @NotNull LauncherController controller;
    private final @NotNull VBox column;

    /**
     * Creates a {@link LauncherNotices} instance without notices.
     *
     * @param controller the launcher's state and actions
     */
    LauncherNotices(@NotNull LauncherController controller) {
        this.controller = controller;
        this.column     = LayoutUtils.createColumn(Spacing.M);
    }

    /**
     * Puts the notices above a view's content and shows them ({@link #update}).
     *
     * @param content   the view's content
     * @param texts     the launcher's texts
     * @param modsShown whether the content is the Mods screen
     * @return the notices and the content in one column
     */
    @NotNull Node addTo(@NotNull Node content, @NotNull LauncherTexts texts, boolean modsShown) {
        VBox shown = LayoutUtils.createColumn(Spacing.M, this.column, content);

        VBox.setVgrow(content, Priority.ALWAYS);
        this.update(texts, modsShown);

        return shown;
    }

    /**
     * Shows the current notices.
     *
     * @param texts     the launcher's texts
     * @param modsShown whether the Mods screen is shown
     */
    void update(@NotNull LauncherTexts texts, boolean modsShown) {
        List<Node> shown = new ArrayList<>();
        String settingsProblem = this.controller.findSettingsProblem();
        String updateFailure = this.controller.getUpdates().findFailure();
        LauncherRelease available = this.controller.getUpdates().findNotified();
        String catalogProblem = this.controller.getMods().findProblem();

        if (settingsProblem != null) {
            shown.add(new Notice(Tone.WARNING, texts.format("notice.settings", settingsProblem)));
        }

        if (this.controller.isLinkPathWarningShown()) {
            shown.add(new Notice(Tone.WARNING, texts.get("notice.link.path")));
        }

        if (updateFailure != null) {
            shown.add(new Notice(Tone.DANGER, texts.format("notice.update.failed", updateFailure)));
        }

        if (available != null) {
            Button update = ButtonUtils.createSmallButton(texts.get("update.start"), ButtonRole.PRIMARY);

            update.setOnAction(event -> this.controller.getUpdates().open());
            shown.add(new Notice(Tone.ACCENT, texts.format("update.available", available.getVersion()), update));
        }

        if (this.controller.isNetworkWarningShown()) {
            Button close = ButtonUtils.createSmallButton(texts.get("notice.network.close"), ButtonRole.SECONDARY);

            close.setOnAction(event -> this.controller.closeNetworkWarning());
            shown.add(new Notice(Tone.WARNING, texts.get("notice.network"), close));
        }

        if (this.controller.isFirewallWarningShown()) {
            Button allow = ButtonUtils.createSmallButton(texts.get("notice.firewall.allow"), ButtonRole.PRIMARY);
            Button close = ButtonUtils.createSmallButton(texts.get("notice.firewall.close"), ButtonRole.SECONDARY);

            allow.setOnAction(event -> this.controller.requestFirewallAllow());
            close.setOnAction(event -> this.controller.closeFirewallWarning());
            shown.add(new Notice(Tone.WARNING, texts.get("notice.firewall"), allow, close));
        }

        if (catalogProblem != null && this.controller.findAccount() != null && modsShown) {
            shown.add(new Notice(Tone.DANGER, texts.format("notice.catalog", catalogProblem)));
        }

        this.column.getChildren().setAll(shown);
        this.column.setVisible(!shown.isEmpty());
        this.column.setManaged(!shown.isEmpty());
    }
}
