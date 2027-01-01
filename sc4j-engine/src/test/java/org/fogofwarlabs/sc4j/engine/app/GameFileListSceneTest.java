package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentityMismatch;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.text.BitmapFont;
import org.fogofwarlabs.sc4j.engine.client.ui.*;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.file.GameFileEntry;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.file.GameFileSummary;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.game.Team;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Tests the engine scene of stored games: it lists the replays of a storage folder that the mod's replay format reads (newest first, unreadable and
 * foreign files left out) as table rows of map, players, game time, date and file name, gives its dialog a centered title and buttons, opens the
 * selected entry with Enter or a double press and goes back with Escape; a replay of another version does not open; two playing slots read as
 * {@code A vs B} in the mod's names.
 */
final class GameFileListSceneTest {
    private static final @NotNull AppTexts TEXTS = new AppTexts(Locale.ENGLISH);

    private static final @NotNull String MAGIC = "TESTREP ";
    /**
     * The tick rate of the test replays: one second per tick; a file of 14 bytes runs {@code 0:14}.
     */
    private static final @NotNull TickRate TICK_RATE = TickRate.ofMillis(1000);
    /**
     * The tick rate of the described entry.
     */
    private static final @NotNull TickRate DESCRIBED_TICK_RATE = TickRate.ofMillis(50);

    private static final long OLDER_TIME = 1_700_000_000_000L;
    private static final long NEWER_TIME = 1_700_000_600_000L;
    private static final @NotNull DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT);

    /**
     * The map name prefix of a test replay of another version.
     */
    private static final @NotNull String OTHER_VERSION_PREFIX = "~";

    /**
     * Reads test replays: the magic, then the map name; the length is the file size. A map name with {@link #OTHER_VERSION_PREFIX} marks a
     * replay of another mod version.
     */
    private static final class TestReplayFormat implements GameFileFormat<GameFileSummary> {
        @Override
        public @NotNull String getName() {
            return "test replay";
        }

        @Override
        public @NotNull String getFileExtension() {
            return "sc4r";
        }

        @Override
        public boolean matches(byte @NotNull [] contents) {
            return new String(contents, StandardCharsets.UTF_8).startsWith(MAGIC);
        }

        @Override
        public @NotNull GameFileSummary readSummary(byte @NotNull [] contents) throws IOException {
            String map = new String(contents, StandardCharsets.UTF_8).substring(MAGIC.length());

            if (map.isBlank()) {
                throw Exceptions.newIOException("The test replay has no map.");
            }

            if (map.startsWith(OTHER_VERSION_PREFIX)) {
                return new GameFileSummary(map.substring(OTHER_VERSION_PREFIX.length()), contents.length, List.of(), List.of(),
                                           GameFileSummary.NO_RECORDING_TIME, SessionIdentityMismatch.MOD_VERSION);
            }

            return new GameFileSummary(map, contents.length, 2);
        }
    }

    /**
     * Records the choices.
     */
    private static final class RecordingListener implements GameFileListScene.Listener {
        private final @NotNull List<@NotNull String> choices;

        private RecordingListener() {
            this.choices = new ArrayList<>();
        }

        @Override
        public void onChosen(@NotNull GameFileEntry entry) {
            this.choices.add(entry.getFile().getName() + " " + entry.getSummary().getMapName());
        }

        @Override
        public void onCancelled() {
            this.choices.add("back");
        }
    }

    private static void press(@NotNull SceneClient client, @NotNull Key key) {
        client.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, key, 0));
    }

    private static void pressRow(@NotNull GameFileListScene scene, int row, boolean doublePress) {
        TableBox table = scene.getTable();
        float x = scene.getLayer().getX() + table.getLeft() + 1;
        float y = scene.getLayer().getY() + table.getTop() + table.getRowHeight() * (row + 1) + 1;

        scene.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, x, y, doublePress));
        scene.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, x, y));
    }

    private static @NotNull String formatDate(long time) {
        return DATE_FORMAT.format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()));
    }


    @Test
    void game_file_list_scene_lists_the_readable_replays_and_reports_the_choice(@TempDir @NotNull Path storage) throws IOException,
                                                                                                                       ManifestException,
                                                                                                                       ModException {
        ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
        RecordingListener listener = new RecordingListener();

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of(new TestReplayFormat()));
             BitmapFont font = ClientLaunchScenario.createFont(canvas);
             SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
            Path folder = Files.createDirectories(Path.of(host.getRun().getContext().getFiles().getReplaysFolder().getLocation()));

            Files.writeString(folder.resolve("b-second.sc4r"), MAGIC + "Ford", StandardCharsets.UTF_8);
            Files.writeString(folder.resolve("a-first.sc4r"), MAGIC + "Hollow", StandardCharsets.UTF_8);
            Files.setLastModifiedTime(folder.resolve("a-first.sc4r"), FileTime.fromMillis(NEWER_TIME));
            Files.setLastModifiedTime(folder.resolve("b-second.sc4r"), FileTime.fromMillis(OLDER_TIME));
            Files.writeString(folder.resolve("c-damaged.sc4r"), MAGIC + " ", StandardCharsets.UTF_8);
            Files.writeString(folder.resolve("notes.txt"), "not a replay", StandardCharsets.UTF_8);

            GameFileListScene scene = GameFileListScene.createReplayList(new Theme.Builder().set(Widget.FONT, font).build(), TEXTS, TICK_RATE,
                                                                         listener);

            client.start(started -> scene);
            client.runFrame(0, ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);

            Assertions.assertEquals(List.of(List.of("Hollow", "2 players", "0:14", formatDate(NEWER_TIME), "a-first.sc4r"),
                                            List.of("Ford", "2 players", "0:12", formatDate(OLDER_TIME), "b-second.sc4r")),
                                    scene.getTable().getRows().stream().map(TableRow::getCells).toList(), "newest first");
            Assertions.assertEquals("test replay", scene.getEntries().getFirst().getFormatName());

            for (int id : new int[]{GameFileListScene.TITLE_ID, GameFileListScene.OPEN_ID, GameFileListScene.BACK_ID}) {
                TextWidget widget = scene.getLayer().getController().get(id, TextWidget.class);

                Assertions.assertEquals(TextAlignment.CENTER, widget.getTextAlignment(), "widget " + id + " is centered");
            }

            press(client, Key.ENTER);
            pressRow(scene, 1, false);
            Assertions.assertEquals(List.of("a-first.sc4r Hollow"), listener.choices, "a press on a row only selects it");

            pressRow(scene, 1, true);
            press(client, Key.ESCAPE);
        }

        Assertions.assertEquals(List.of("a-first.sc4r Hollow", "b-second.sc4r Ford", "back"), listener.choices);
    }

    @Test
    void game_file_list_scene_does_not_open_a_replay_of_another_version(@TempDir @NotNull Path storage) throws IOException, ManifestException,
                                                                                                               ModException {
        ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
        RecordingListener listener = new RecordingListener();

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of(new TestReplayFormat()));
             BitmapFont font = ClientLaunchScenario.createFont(canvas);
             SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
            Path folder = Files.createDirectories(Path.of(host.getRun().getContext().getFiles().getReplaysFolder().getLocation()));

            Files.writeString(folder.resolve("old.sc4r"), MAGIC + OTHER_VERSION_PREFIX + "Ford", StandardCharsets.UTF_8);

            GameFileListScene scene = GameFileListScene.createReplayList(new Theme.Builder().set(Widget.FONT, font).build(), TEXTS, TICK_RATE,
                                                                         listener);

            client.start(started -> scene);
            client.runFrame(0, ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
            press(client, Key.ENTER);

            Assertions.assertEquals("Made by another version.",
                                    scene.getLayer().getController().get(GameFileListScene.STATUS_ID, Label.class).getText());

            press(client, Key.ESCAPE);
        }

        Assertions.assertEquals(List.of("back"), listener.choices);
    }

    @Test
    void describe_should_name_two_playing_slots_as_one_against_the_other_with_the_game_time() {
        GameFileSummary summary = new GameFileSummary("Ford", 5667, List.of(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null),
                                                                            new PlayerSlot(1, ControllerKind.COMPUTER, Team.NONE, 1, null)));
        GameFileEntry entry = new GameFileEntry(LocalFile.of(Path.of("game-7.sc4r")), "test replay", Instant.ofEpochMilli(OLDER_TIME), summary);

        Assertions.assertEquals(List.of("Ford", "First vs Second", "4:43", formatDate(OLDER_TIME), "game-7.sc4r"),
                                GameFileListScene.describe(entry, DESCRIBED_TICK_RATE, slot -> slot.getSlotIndex() == 0 ? "First" : "Second", TEXTS));
    }

    @Test
    void describe_should_mark_the_map_of_a_file_of_another_version() {
        GameFileSummary summary = new GameFileSummary("Ford", 5667, List.of(), List.of(), GameFileSummary.NO_RECORDING_TIME,
                                                      SessionIdentityMismatch.MOD_VERSION);
        GameFileEntry entry = new GameFileEntry(LocalFile.of(Path.of("game-8.sc4r")), "test replay", Instant.ofEpochMilli(OLDER_TIME), summary);

        Assertions.assertEquals("Ford (other version)", GameFileListScene.describe(entry, DESCRIBED_TICK_RATE, slot -> "", TEXTS).getFirst());
    }
}
