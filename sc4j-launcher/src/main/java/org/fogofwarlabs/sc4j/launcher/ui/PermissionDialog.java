package org.fogofwarlabs.sc4j.launcher.ui;

import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.layout.VBox;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.permission.PermissionKind;
import org.fogofwarlabs.sc4j.launcher.app.RunPrompt;
import org.fogofwarlabs.sc4j.launcher.i18n.LauncherTexts;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Asks whether a mod may have permissions: the mod, one line for each permission and the box to allow them for always. Several permissions
 * have a box each. Enter and Escape deny ({@link QuestionDialog}).
 */
public final class PermissionDialog {
    /**
     * Receives the user's answer.
     */
    @FunctionalInterface
    public interface Answer {
        /**
         * Called once when the user chose a button.
         *
         * @param allowed the allowed permissions, empty for Deny
         * @param always  whether they are allowed for always
         */
        void onAnswer(@NotNull List<@NotNull Permission> allowed, boolean always);
    }


    private final @NotNull List<@NotNull CheckBox> choices;
    private final @NotNull CheckBox always;
    private final @NotNull QuestionDialog dialog;

    /**
     * Creates a {@link PermissionDialog} instance. Its buttons work a moment after {@link QuestionDialog#start}.
     *
     * @param texts  the launcher texts of the display language
     * @param prompt the question
     * @param answer receives the answer
     */
    public PermissionDialog(@NotNull LauncherTexts texts, @NotNull RunPrompt.Permissions prompt, @NotNull Answer answer) {
        List<Permission> permissions = prompt.getPermissions();
        VBox lines = LayoutUtils.createColumn(Spacing.M);
        List<Node> below = new ArrayList<>();
        Button deny = ButtonUtils.createButton(texts.get("prompt.deny"), ButtonRole.SECONDARY);
        Button allow = ButtonUtils.createButton(texts.get("prompt.allow"), ButtonRole.PRIMARY);

        this.choices = new ArrayList<>(permissions.size());
        this.always  = new CheckBox(texts.get("prompt.always"));

        for (Permission permission : permissions) {
            String name = PromptViewUtils.describe(texts, permission);

            if (permissions.size() > 1) {
                CheckBox choice = new CheckBox(name);

                choice.setSelected(true);
                this.choices.add(choice);
                lines.getChildren().add(LayoutUtils.createColumn(Spacing.XS, choice, PromptViewUtils.createDetail(texts, permission)));
            } else {
                lines.getChildren().add(LayoutUtils.createColumn(Spacing.XS, LabelUtils.createLabel(name, "text-body"),
                                                                 PromptViewUtils.createDetail(texts, permission)));
            }
        }

        // The mod may use the engine's own network, which it needs no permission for.
        if (permissions.stream().anyMatch(permission -> permission.getKind() != PermissionKind.NETWORK)) {
            below.add(LabelUtils.createParagraph(texts.get("prompt.shared"), "text-caption"));
        }

        below.add(this.always);

        this.dialog = new QuestionDialog(texts.get("prompt.permission.title"), prompt.getRequester(), lines, below, deny, allow);

        deny.setOnAction(event -> answer.onAnswer(List.of(), false));
        allow.setOnAction(event -> answer.onAnswer(this.getAllowed(permissions), this.always.isSelected()));
    }

    /**
     * @return the dialog
     */
    public @NotNull QuestionDialog getDialog() {
        return this.dialog;
    }

    private @NotNull List<@NotNull Permission> getAllowed(@NotNull List<@NotNull Permission> permissions) {
        List<Permission> allowed = new ArrayList<>(permissions.size());

        for (int index = 0; index < permissions.size(); index++) {
            if (this.choices.isEmpty() || this.choices.get(index).isSelected()) {
                allowed.add(permissions.get(index));
            }
        }

        return allowed;
    }
}
