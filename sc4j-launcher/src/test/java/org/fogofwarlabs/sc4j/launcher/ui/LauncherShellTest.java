package org.fogofwarlabs.sc4j.launcher.ui;

import javafx.application.Platform;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.records.InstallationRecords;
import org.fogofwarlabs.sc4j.launcher.catalog.ModCatalog;
import org.fogofwarlabs.sc4j.launcher.catalog.ModEntry;
import org.fogofwarlabs.sc4j.launcher.i18n.LauncherTexts;
import org.fogofwarlabs.sc4j.launcher.i18n.UiLanguage;
import org.fogofwarlabs.sc4j.launcher.ui.mods.ModsScreen;
import org.fogofwarlabs.sc4j.manifest.ModFolder;
import org.fogofwarlabs.sc4j.manifest.settings.form.SettingsForm;
import org.fogofwarlabs.sc4j.manifest.test.TestJarUtils;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tests the launcher shell: the app bar before and after the login, the layout at display scales, the scrolling screen area and the Mods
 * screen's list.
 */
final class LauncherShellTest {
    private static final @NotNull String MANIFEST = """
                                                    {
                                                      "format": 1,
                                                      "id": "example",
                                                      "name": {"en": "Example mod"},
                                                      "version": "1.0.0",
                                                      "engine": "%s",
                                                      "entry": "org.example.ExampleMod",
                                                      "description": {"en": "A mod with an icon."},
                                                      "images": {"icon": "meta/icon.png"}
                                                    }
                                                    """.formatted(EngineVersion.CURRENT);
    private static final @NotNull String ICON_ENTRY = "meta/icon.png";
    private static final @NotNull String JAR_NAME = "example.jar";
    private static final @NotNull String SECOND_JAR_NAME = "second.jar";
    private static final @NotNull String SECOND_MANIFEST = """
                                                           {
                                                             "format": 1,
                                                             "id": "second",
                                                             "name": {"en": "Second mod"},
                                                             "version": "2.1.0",
                                                             "engine": "%s",
                                                             "entry": "org.example.SecondMod"
                                                           }
                                                           """.formatted(EngineVersion.CURRENT);
    private static final @NotNull String LONG_FOLDER_NAME = "a-folder-with-a-rather-long-name-for-the-launcher-install";
    private static final @NotNull String TAGGED_NAME = "Rachel#60bf07";

    private static final @NotNull String APP_BAR_SELECTOR = ".app-bar";
    private static final @NotNull String NAVIGATION_SELECTOR = ".nav-button";
    private static final @NotNull String DOT_BADGE_SELECTOR = ".dot-badge";
    private static final @NotNull String TEXT_SELECTOR = ".text";
    private static final @NotNull String ACCOUNT_SELECTOR = ".account-button";
    private static final @NotNull String STATUS_BAR_SELECTOR = ".status-bar";
    private static final @NotNull String COMPACT_LIST_STYLE_CLASS = "compact";

    private static final double SCENE_WIDTH = 1280;
    private static final double SCENE_HEIGHT = 800;
    private static final double MINIMUM_SCENE_WIDTH = 1100;
    private static final double MINIMUM_SCENE_HEIGHT = 720;
    private static final double TALL_SCREEN_HEIGHT = 2000;
    private static final double REGULAR_CELL_PADDING = 10;
    private static final double DOT_DISTANCE = 4;
    private static final double TOLERANCE = 1;
    private static final long FX_TIMEOUT_SECONDS = 60;

    /**
     * Ignores every action of the Mods screen.
     */
    private static final class NoActions implements ModsScreen.Actions {
        /**
         * Called when the user selects a mod.
         *
         * @param entry the mod
         */
        @Override
        public void onSelect(@NotNull ModEntry entry) {
        }

        /**
         * Called when the user opens the mods folder.
         */
        @Override
        public void onOpenModsFolder() {
        }

        /**
         * Called when the user asks to scan the mods folder again.
         */
        @Override
        public void onRefresh() {
        }

        /**
         * Called when the user presses Run with a valid form.
         *
         * @param entry the mod
         * @param form  the mod's settings form, to be saved before the start
         */
        @Override
        public void onRun(@NotNull ModEntry entry, @NotNull SettingsForm form) {
        }

        /**
         * Called when the user copies text, such as the problems of a mod.
         *
         * @param text the text for the clipboard
         */
        @Override
        public void onCopy(@NotNull String text) {
        }

        /**
         * Called when the user opens the mod's website.
         *
         * @param address the website address of the manifest
         */
        @Override
        public void onOpenWebsite(@NotNull String address) {
        }

        /**
         * Called when the user opens a folder of the mod's storage that its manifest declares.
         *
         * @param entry  the mod
         * @param folder the folder, an entry of the manifest's folders
         */
        @Override
        public void onOpenFolder(@NotNull ModEntry entry, @NotNull ModFolder folder) {
        }

        /**
         * Called when the user opens what the mod is allowed for always.
         *
         * @param entry the mod
         */
        @Override
        public void onOpenPermissions(@NotNull ModEntry entry) {
        }

        /**
         * Called when the user updates the mod to its newer release.
         *
         * @param entry the mod
         */
        @Override
        public void onUpdate(@NotNull ModEntry entry) {
        }

        /**
         * Called when the user installs another release of the mod, or the installed one again.
         *
         * @param entry the mod
         */
        @Override
        public void onChangeVersion(@NotNull ModEntry entry) {
        }

        /**
         * Called when the user removes the mod.
         *
         * @param entry the mod
         */
        @Override
        public void onRemove(@NotNull ModEntry entry) {
        }

        /**
         * Called when the user installs a mod.
         */
        @Override
        public void onInstall() {
        }
    }

    @BeforeAll
    static void startToolkit() {
        LauncherFxScenario.startToolkit();
    }

    private static @NotNull ModsScreen createModsScreen(@NotNull InstallLayout install, @NotNull ModCatalog catalog, @NotNull LauncherTexts texts,
                                                        double scale) {
        return new ModsScreen(install, catalog, texts, scale, new SimpleBooleanProperty(false), new NoActions());
    }

    /**
     * Checks that the account button is the app bar's last item and ends at the bar's right padding.
     */
    private static void assertAtRightEnd(@NotNull HBox bar, @NotNull Button account) {
        Assertions.assertSame(account, bar.getChildren().getLast(), "the account button ends the app bar");
        Assertions.assertEquals(bar.getWidth() - bar.getPadding().getRight(), account.getBoundsInParent().getMaxX(), TOLERANCE);
    }

    /**
     * Checks that a navigation entry's text is centered in the entry and that the entry is as wide as its text and padding.
     */
    private static void assertTextCentered(@NotNull ToggleButton button) {
        Bounds text = button.lookup(TEXT_SELECTOR).getBoundsInParent();
        Insets insets = button.getInsets();

        Assertions.assertEquals(insets.getLeft() + (button.getWidth() - insets.getLeft() - insets.getRight()) / 2, text.getCenterX(), TOLERANCE,
                                button.getText() + " is centered horizontally");
        Assertions.assertEquals(insets.getTop() + (button.getHeight() - insets.getTop() - insets.getBottom()) / 2, text.getCenterY(), TOLERANCE,
                                button.getText() + " is centered vertically");
        Assertions.assertEquals(text.getWidth() + insets.getLeft() + insets.getRight(), button.getWidth(), TOLERANCE,
                                button.getText() + " has no room for the dot");
    }

    /**
     * Checks that the shown dot of a navigation entry sits at the top right corner of the entry's text, at most {@link #DOT_DISTANCE} away.
     */
    private static void assertDotAtTextCorner(@NotNull ToggleButton button) {
        Node textNode = button.lookup(TEXT_SELECTOR);
        Region dotNode = (Region) button.lookup(DOT_BADGE_SELECTOR);
        Bounds text = textNode.localToScene(textNode.getLayoutBounds());
        Bounds dot = dotNode.localToScene(dotNode.getLayoutBounds());
        double outsideX = Math.max(0, Math.max(dot.getMinX() - text.getMaxX(), text.getMaxX() - dot.getMaxX()));
        double outsideY = Math.max(0, Math.max(dot.getMinY() - text.getMinY(), text.getMinY() - dot.getMaxY()));

        Assertions.assertTrue(dotNode.getWidth() > 0 && dotNode.getHeight() > 0, "the dot has its size");
        Assertions.assertTrue(outsideX <= DOT_DISTANCE && outsideY <= DOT_DISTANCE, () -> "the dot " + dot + " sits at the text corner of " + text);
    }

    @Test
    void app_bar_has_no_accounts_tab_and_its_account_button_opens_the_account_menu(@TempDir @NotNull Path directory) throws Exception {
        LauncherTexts texts = LauncherTexts.of(UiLanguage.ENGLISH);
        InstallLayout install = InstallLayout.of(directory);
        List<LauncherShell.Section> navigated = new ArrayList<>();
        AtomicInteger menuOpened = new AtomicInteger();

        LauncherFxScenario.run(() -> {
            LauncherShell shell = new LauncherShell(texts, install, 1, navigated::add, () -> {
            }, menuOpened::incrementAndGet);
            Scene scene = new Scene(shell.getRoot(), SCENE_WIDTH, SCENE_HEIGHT);
            HBox bar = (HBox) shell.getRoot().lookup(APP_BAR_SELECTOR);
            Button account = (Button) bar.lookup(ACCOUNT_SELECTOR);
            List<String> sections = new ArrayList<>();

            ThemeUtils.apply(scene, UiLanguage.ENGLISH);

            // The login step: no navigation and no account in the app bar.
            shell.showLogin(new Region());
            shell.getRoot().applyCss();
            shell.getRoot().layout();

            for (Node button : bar.lookupAll(NAVIGATION_SELECTOR)) {
                Assertions.assertFalse(LauncherFxScenario.isShown(button), "no navigation before the login");
            }

            Assertions.assertFalse(LauncherFxScenario.isShown(account), "no account before the login");

            // Logged in: Mods, Run log, Chat and Settings, and the account with its status at the right end.
            shell.show(LauncherShell.Section.MODS, new Region());
            shell.setAccount(TAGGED_NAME, Tone.SUCCESS);
            shell.getRoot().applyCss();
            shell.getRoot().layout();

            for (Node button : bar.lookupAll(NAVIGATION_SELECTOR)) {
                sections.add(((ToggleButton) button).getText());
            }

            Assertions.assertEquals(List.of(texts.get("nav.mods"), texts.get("nav.run"), texts.get("nav.chat"), texts.get("nav.settings")), sections,
                                    "no Accounts tab");
            Assertions.assertSame(account, LauncherFxScenario.findButton(bar, TAGGED_NAME));
            Assertions.assertNotNull(account.getGraphic(), "the account shows its status");

            assertAtRightEnd(bar, account);

            for (Node button : bar.lookupAll(NAVIGATION_SELECTOR)) {
                assertTextCentered((ToggleButton) button);
            }

            // The dot of the Chat entry: shown on that entry only, and the entries keep their place.
            List<Double> places = bar.lookupAll(NAVIGATION_SELECTOR).stream().map(Node::getLayoutX).toList();

            shell.setNavigationDotShown(LauncherShell.Section.CHAT, true);
            shell.getRoot().applyCss();
            shell.getRoot().layout();

            for (Node button : bar.lookupAll(NAVIGATION_SELECTOR)) {
                boolean chat = ((ToggleButton) button).getText().equals(texts.get("nav.chat"));

                Assertions.assertEquals(chat, button.lookup(DOT_BADGE_SELECTOR).isVisible(), ((ToggleButton) button).getText());
                assertTextCentered((ToggleButton) button);

                if (chat) {
                    assertDotAtTextCorner((ToggleButton) button);
                }
            }

            Assertions.assertEquals(places, bar.lookupAll(NAVIGATION_SELECTOR).stream().map(Node::getLayoutX).toList(), "the entries do not move");

            account.fire();

            return null;
        });

        Assertions.assertEquals(1, menuOpened.get(), "the account button opens the account menu");
        Assertions.assertTrue(navigated.isEmpty());
    }

    @ParameterizedTest
    @ValueSource(doubles = {1.5, 2.0})
    void launcher_content_keeps_its_layout_at_the_display_scale(double scale, @TempDir @NotNull Path directory) throws Exception {
        InstallLayout install = InstallLayout.of(directory);
        Map<String, byte[]> entries = new LinkedHashMap<>();

        try (InputStream icon = ThemeUtils.class.getResourceAsStream(ThemeUtils.SC4J_LOGO)) {
            Assertions.assertNotNull(icon);

            entries.put(TestJarUtils.MANIFEST_ENTRY, MANIFEST.getBytes(StandardCharsets.UTF_8));
            entries.put(ICON_ENTRY, icon.readAllBytes());
        }

        Files.createDirectories(install.getModsDirectory());
        TestJarUtils.write(install.getModsDirectory().resolve(JAR_NAME), entries);

        ModCatalog catalog = ModCatalog.scan(install, InstallationRecords.NONE, Locale.ENGLISH);
        CompletableFuture<Void> result = new CompletableFuture<>();

        Platform.runLater(() -> {
            try {
                LauncherTexts texts = LauncherTexts.of(UiLanguage.ENGLISH);
                LauncherShell shell = new LauncherShell(texts, install, scale, section -> {
                }, () -> {
                }, () -> {
                });
                ModsScreen screen = createModsScreen(install, catalog, texts, scale);
                Scene scene = new Scene(shell.getRoot(), SCENE_WIDTH, SCENE_HEIGHT);
                ModEntry entry = catalog.findByJarName(JAR_NAME);

                Assertions.assertNotNull(entry);

                shell.show(LauncherShell.Section.MODS, screen.getRoot());
                screen.select(entry);
                ThemeUtils.apply(scene, UiLanguage.ENGLISH);
                shell.getRoot().applyCss();
                shell.getRoot().layout();

                Assertions.assertEquals(SCENE_WIDTH, shell.getRoot().getWidth(), "the layout is in logical units at every scale");

                result.complete(null);
            } catch (RuntimeException | Error exception) {
                result.completeExceptionally(exception);
            }
        });

        result.get(FX_TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void screen_scrolls_between_the_bars_when_it_is_taller_than_the_window(boolean tall, @TempDir @NotNull Path directory) throws Exception {
        InstallLayout install = InstallLayout.of(directory);

        LauncherFxScenario.run(() -> {
            LauncherShell shell = new LauncherShell(LauncherTexts.of(UiLanguage.ENGLISH), install, 1, section -> {
            }, () -> {
            }, () -> {
            });
            Scene scene = new Scene(shell.getRoot(), MINIMUM_SCENE_WIDTH, MINIMUM_SCENE_HEIGHT);
            Region screen = new Region();

            if (tall) {
                screen.setMinHeight(TALL_SCREEN_HEIGHT);
            }

            ThemeUtils.apply(scene, UiLanguage.ENGLISH);
            shell.show(LauncherShell.Section.SETTINGS, screen);
            shell.getRoot().applyCss();
            shell.getRoot().layout();

            Node appBar = shell.getRoot().lookup(APP_BAR_SELECTOR);
            Node statusBar = shell.getRoot().lookup(STATUS_BAR_SELECTOR);
            ScrollPane scroll = (ScrollPane) shell.getRoot().lookup(".scroll-pane");

            Assertions.assertEquals(0, appBar.localToScene(appBar.getBoundsInLocal()).getMinY(), TOLERANCE, "the app bar starts at the top");
            Assertions.assertEquals(MINIMUM_SCENE_HEIGHT, statusBar.localToScene(statusBar.getBoundsInLocal()).getMaxY(), TOLERANCE,
                                    "the status bar ends at the bottom");
            Assertions.assertNotNull(scroll);

            double viewport = scroll.getViewportBounds().getHeight();
            double content = scroll.getContent().getLayoutBounds().getHeight();

            if (tall) {
                Assertions.assertTrue(content > viewport + TOLERANCE, "a taller screen scrolls");
            } else {
                Assertions.assertEquals(viewport, content, TOLERANCE, "a shorter screen fills the space");
            }

            return null;
        });
    }

    @Test
    void mods_list_keeps_the_regular_list_item(@TempDir @NotNull Path directory) throws Exception {
        InstallLayout install = InstallLayout.of(directory);
        Map<String, byte[]> entries = new LinkedHashMap<>();

        try (InputStream icon = ThemeUtils.class.getResourceAsStream(ThemeUtils.SC4J_LOGO)) {
            Assertions.assertNotNull(icon);

            entries.put(TestJarUtils.MANIFEST_ENTRY, MANIFEST.getBytes(StandardCharsets.UTF_8));
            entries.put(ICON_ENTRY, icon.readAllBytes());
        }

        Files.createDirectories(install.getModsDirectory());
        TestJarUtils.write(install.getModsDirectory().resolve(JAR_NAME), entries);
        TestJarUtils.write(install.getModsDirectory().resolve(SECOND_JAR_NAME),
                           Map.of(TestJarUtils.MANIFEST_ENTRY, SECOND_MANIFEST.getBytes(StandardCharsets.UTF_8)));

        ModCatalog catalog = ModCatalog.scan(install, InstallationRecords.NONE, Locale.ENGLISH);

        LauncherFxScenario.run(() -> {
            LauncherTexts texts = LauncherTexts.of(UiLanguage.ENGLISH);
            LauncherShell shell = new LauncherShell(texts, install, 1, section -> {
            }, () -> {
            }, () -> {
            });
            ModsScreen screen = createModsScreen(install, catalog, texts, 1);
            Scene scene = new Scene(shell.getRoot(), SCENE_WIDTH, SCENE_HEIGHT);
            ModEntry entry = catalog.findByJarName(JAR_NAME);

            Assertions.assertNotNull(entry);

            shell.show(LauncherShell.Section.MODS, screen.getRoot());
            screen.select(entry);
            ThemeUtils.apply(scene, UiLanguage.ENGLISH);
            shell.getRoot().applyCss();
            shell.getRoot().layout();

            ListView<?> list = (ListView<?>) shell.getRoot().lookup(".list-view");
            ListCell<?> cell = (ListCell<?>) list.lookup(".list-cell");

            Assertions.assertFalse(list.getStyleClass().contains(COMPACT_LIST_STYLE_CLASS));
            Assertions.assertEquals(REGULAR_CELL_PADDING, cell.getPadding().getTop(), TOLERANCE);
            Assertions.assertTrue(LauncherFxScenario.assertFooterInsets(shell.getRoot()) >= 2, "the list and the detail footers are checked");

            return null;
        });
    }

    @Test
    void empty_mod_list_centers_its_wrapped_text(@TempDir @NotNull Path directory) throws Exception {
        InstallLayout install = InstallLayout.of(directory.resolve(LONG_FOLDER_NAME).resolve(LONG_FOLDER_NAME));

        Files.createDirectories(install.getModsDirectory());

        ModCatalog catalog = ModCatalog.scan(install, InstallationRecords.NONE, Locale.ENGLISH);

        LauncherFxScenario.run(() -> {
            LauncherTexts texts = LauncherTexts.of(UiLanguage.ENGLISH);
            LauncherShell shell = new LauncherShell(texts, install, 1, section -> {
            }, () -> {
            }, () -> {
            });
            ModsScreen screen = createModsScreen(install, catalog, texts, 1);
            Scene scene = new Scene(shell.getRoot(), SCENE_WIDTH, SCENE_HEIGHT);

            shell.show(LauncherShell.Section.MODS, screen.getRoot());
            ThemeUtils.apply(scene, UiLanguage.ENGLISH);
            shell.getRoot().applyCss();
            shell.getRoot().layout();

            LauncherFxScenario.assertPlaceholderCentered((ListView<?>) shell.getRoot().lookup(".list-view"));
            Assertions.assertTrue(LauncherFxScenario.assertFooterInsets(shell.getRoot()) >= 1, "the list footer is checked");

            return null;
        });
    }
}
