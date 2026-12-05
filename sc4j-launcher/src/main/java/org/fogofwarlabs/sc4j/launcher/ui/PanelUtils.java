package org.fogofwarlabs.sc4j.launcher.ui;

import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Creates the panels of the launcher theme: raised metal panels with a header ({@link PanelHeader}), their bodies and footers, the red panel
 * of a blocking error and menus.
 */
public final class PanelUtils {
    private static final @NotNull String PANEL_STYLE_CLASS = "panel";
    private static final @NotNull String BODY_STYLE_CLASS = "panel-body";
    private static final @NotNull String FLUSH_STYLE_CLASS = "flush";
    private static final @NotNull String FOOTER_STYLE_CLASS = "panel-footer";
    private static final @NotNull String INPUT_ROW_STYLE_CLASS = "input-row";
    private static final @NotNull String INPUT_FOOTER_STYLE_CLASS = "input-footer";
    private static final @NotNull String DANGER_STYLE_CLASS = "panel-danger";
    private static final @NotNull String MENU_STYLE_CLASS = "menu-panel";
    private static final @NotNull String MENU_HEADER_STYLE_CLASS = "menu-header";

    /**
     * Creates a raised metal panel without a header.
     *
     * @param body the body
     * @return the created panel
     */
    public static @NotNull VBox createPanel(@NotNull Node body) {
        VBox panel = new VBox(body);

        VBox.setVgrow(body, Priority.ALWAYS);
        panel.getStyleClass().add(PANEL_STYLE_CLASS);

        return panel;
    }

    /**
     * Creates a raised metal panel with a title header; the body grows to fill the panel.
     *
     * @param title          the title, shown in capitals by the stylesheet
     * @param body           the body
     * @param headerTrailing the nodes at the right end of the header
     * @return the created panel
     */
    public static @NotNull VBox createPanel(@NotNull String title, @NotNull Node body, @NotNull Node @NotNull ... headerTrailing) {
        return createPanel(LabelUtils.createLabel(title), body, headerTrailing);
    }

    /**
     * Creates a raised metal panel with a title header whose title label the caller keeps to change its text; the body grows to fill the
     * panel.
     *
     * @param title          the title label, shown in capitals by the stylesheet
     * @param body           the body
     * @param headerTrailing the nodes at the right end of the header
     * @return the created panel
     */
    public static @NotNull VBox createPanel(@NotNull Label title, @NotNull Node body, @NotNull Node @NotNull ... headerTrailing) {
        VBox panel = new VBox(new PanelHeader(title, headerTrailing), body);

        VBox.setVgrow(body, Priority.ALWAYS);
        panel.getStyleClass().add(PANEL_STYLE_CLASS);

        return panel;
    }

    /**
     * Creates a raised metal panel with a title header, a body that grows to fill the panel and a footer strip ({@link #createPanelFooter}).
     *
     * @param title          the title, shown in capitals by the stylesheet
     * @param body           the body
     * @param footer         the footer
     * @param headerTrailing the nodes at the right end of the header
     * @return the created panel
     */
    public static @NotNull VBox createPanelWithFooter(@NotNull String title, @NotNull Node body, @NotNull HBox footer,
                                                      @NotNull Node @NotNull ... headerTrailing) {
        return createPanelWithFooter(LabelUtils.createLabel(title), body, footer, headerTrailing);
    }

    /**
     * Creates a raised metal panel with a title header whose title label the caller keeps to change its text, a body that grows to fill the
     * panel and a footer strip ({@link #createPanelFooter}).
     *
     * @param title          the title label, shown in capitals by the stylesheet
     * @param body           the body
     * @param footer         the footer
     * @param headerTrailing the nodes at the right end of the header
     * @return the created panel
     */
    public static @NotNull VBox createPanelWithFooter(@NotNull Label title, @NotNull Node body, @NotNull HBox footer,
                                                      @NotNull Node @NotNull ... headerTrailing) {
        VBox panel = createPanel(title, body, headerTrailing);

        panel.getChildren().add(footer);

        return panel;
    }

    /**
     * Creates a padded panel body holding its children in a column.
     *
     * @param children the children
     * @return the created body
     */
    public static @NotNull VBox createPanelBody(@NotNull Node @NotNull ... children) {
        VBox body = new VBox(children);

        body.getStyleClass().add(BODY_STYLE_CLASS);

        return body;
    }

    /**
     * Creates a panel body for a list that runs edge to edge.
     *
     * @param children the children
     * @return the created body
     */
    public static @NotNull VBox createFlushPanelBody(@NotNull Node @NotNull ... children) {
        VBox body = createPanelBody(children);

        body.getStyleClass().add(FLUSH_STYLE_CLASS);

        return body;
    }

    /**
     * Creates the footer strip of a panel, usually holding the panel's actions.
     *
     * @param children the children
     * @return the created footer
     */
    public static @NotNull HBox createPanelFooter(@NotNull Node @NotNull ... children) {
        HBox footer = new HBox(children);

        footer.getStyleClass().add(FOOTER_STYLE_CLASS);

        return footer;
    }

    /**
     * Creates the footer strip of a panel that holds a text input and its action, such as a chat line and Send: the room around the input row
     * is the same on every side and equals the gap between the input and the action. The input takes the free width.
     *
     * @param input  the input, such as a text field
     * @param action the action
     * @param below  the nodes under the input row, such as the input's message
     * @return the created footer
     */
    public static @NotNull HBox createInputFooter(@NotNull Region input, @NotNull Button action, @NotNull Node @NotNull ... below) {
        HBox row = new HBox(input, action);
        VBox column = LayoutUtils.createColumn(Spacing.XS, row);
        HBox footer = createPanelFooter(column);

        row.getStyleClass().add(INPUT_ROW_STYLE_CLASS);
        row.setAlignment(Pos.CENTER_LEFT);
        column.getChildren().addAll(below);
        footer.getStyleClass().add(INPUT_FOOTER_STYLE_CLASS);
        HBox.setHgrow(input, Priority.ALWAYS);
        HBox.setHgrow(column, Priority.ALWAYS);

        return footer;
    }

    /**
     * Creates the red panel of a failure report or another blocking error, holding its children in a column.
     *
     * @param children the children, such as a headline and the details
     * @return the created panel
     */
    public static @NotNull VBox createDangerPanel(@NotNull Node @NotNull ... children) {
        VBox panel = new VBox(children);

        panel.getStyleClass().add(DANGER_STYLE_CLASS);

        return panel;
    }

    /**
     * Creates a menu: a panel of flat entries ({@link ButtonUtils#createMenuButton}) under a header, such as a {@link ListItem} of the player
     * the menu is about.
     *
     * @param header  the header, or {@code null} for a menu of entries only
     * @param entries the entries and the separators between their groups
     * @return the created menu
     */
    public static @NotNull VBox createMenuPanel(@Nullable Region header, @NotNull Node @NotNull ... entries) {
        VBox menu = new VBox();

        if (header != null) {
            header.getStyleClass().add(MENU_HEADER_STYLE_CLASS);
            menu.getChildren().add(header);
        }

        menu.getChildren().addAll(entries);
        menu.getStyleClass().addAll(PANEL_STYLE_CLASS, MENU_STYLE_CLASS);

        return menu;
    }


    private PanelUtils() {
    }
}
