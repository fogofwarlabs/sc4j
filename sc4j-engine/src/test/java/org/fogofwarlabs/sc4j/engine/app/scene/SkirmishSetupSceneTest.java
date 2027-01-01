package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.ui.ComboBox;
import org.fogofwarlabs.sc4j.engine.client.ui.Label;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.mod.*;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyMaps;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/**
 * Tests that the engine default game setup offers a player and a faction for each playing slot of the chosen map, describes the shown setup
 * and starts only a game of the local player.
 */
final class SkirmishSetupSceneTest {
    private static final long SEED = 7L;

    private static final int MAP_LIST = 0;
    private static final int FIRST_CONTROLLER_LIST = 1;
    private static final int FIRST_FACTION_LIST = 2;
    private static final int LISTS_PER_SLOT = 2;

    private static final int DUEL_SLOT_COUNT = 3;
    private static final int DUEL_PLAYER_COUNT = 4;
    private static final int NEUTRAL_SLOT = 2;
    private static final int THIRD_SLOT = 2;

    private static final int DIALOG_MARGIN = 16;

    /**
     * Offers a duel of the two factions with a neutral slot and a game of three computer players, and creates no games.
     */
    private static final class SlotGames implements ModGames {
        private final @NotNull Faction wardens;
        private final @NotNull Faction raiders;

        private final @NotNull MapReference duel;
        private final @NotNull MapReference trio;

        private SlotGames(@NotNull Faction wardens, @NotNull Faction raiders) {
            this.wardens = wardens;
            this.raiders = raiders;

            this.duel = MapReference.create("Duel", "duel".getBytes(StandardCharsets.UTF_8));
            this.trio = MapReference.create("Trio", "trio".getBytes(StandardCharsets.UTF_8));
        }

        @Override
        public @NotNull List<@NotNull MapReference> getMaps() {
            return List.of(this.duel, this.trio);
        }

        @Override
        public @NotNull LobbyMaps getLobbyMaps() {
            throw Exceptions.newUnsupportedOperationException("The test games have no lobby maps.");
        }

        @Override
        public @NotNull GameSetupCodec getSetupCodec() {
            throw Exceptions.newUnsupportedOperationException("The test games have no setup codec.");
        }

        @Override
        public @NotNull Game createGame(@NotNull GameSetup setup) {
            throw Exceptions.newUnsupportedOperationException("The test games create no game.");
        }

        @Override
        public @NotNull CommandRegistry<? extends CommandType<?>> getCommands() {
            throw Exceptions.newUnsupportedOperationException("The test games have no commands.");
        }

        @Override
        public @NotNull GameSetup createSetup(@NotNull MapReference map, long seed) {
            GameSetup.Builder builder = new GameSetup.Builder(map).addPlayer(new PlayerSlot(0, ControllerKind.COMPUTER, Team.NONE, 0, this.wardens))
                                                                  .addPlayer(new PlayerSlot(1, ControllerKind.COMPUTER, Team.NONE, 1, this.raiders));

            if (map.isSameMap(this.trio)) {
                builder.addPlayer(new PlayerSlot(THIRD_SLOT, ControllerKind.COMPUTER, Team.NONE, THIRD_SLOT, null));
            } else {
                builder.addPlayer(new PlayerSlot(NEUTRAL_SLOT, ControllerKind.NEUTRAL, Team.NONE, NEUTRAL_SLOT, null))
                       .setPlayerCount(DUEL_PLAYER_COUNT);
            }

            return builder.setSeed(seed).build();
        }
    }

    /**
     * Registers the given factions and nothing else.
     */
    private static final class FactionsMod implements Mod {
        private final @NotNull List<@NotNull Faction> factions;

        private FactionsMod(@NotNull List<@NotNull Faction> factions) {
            this.factions = factions;
        }

        @Override
        public void load(@NotNull ModContext context, @NotNull ModRegistration registration) {
            for (Faction faction : this.factions) {
                registration.getContent().register(faction, new TypeDefinition.Builder<>(Faction.KIND).build());
            }
        }

        @Override
        public void close() {
            // The test mod opened nothing.
        }
    }

    /**
     * Checks an open setup scene of the two factions and the slot games.
     */
    @FunctionalInterface
    private interface SetupCheck {
        void check(@NotNull SceneClient client, @NotNull StandardClient standard, @NotNull SkirmishSetupScene scene, @NotNull Faction wardens,
                   @NotNull Faction raiders);
    }

    private static void runSetup(@NotNull Path storage, @NotNull SetupCheck check) throws IOException, ModException {
        Faction wardens = new Faction(ContentId.of("test", "wardens"));
        Faction raiders = new Faction(ContentId.of("test", "raiders"));

        try (StandardClientScenario scenario = new StandardClientScenario(storage, new FactionsMod(List.of(wardens, raiders)),
                                                                          new SlotGames(wardens, raiders))) {
            SkirmishSetupScene scene = new SkirmishSetupScene(scenario.getStandard());

            scenario.start(scene);

            check.check(scenario.getClient(), scenario.getStandard(), scene, wardens, raiders);
        }
    }

    /**
     * Moves the selection of a list of the setup by the given steps with the arrow keys, down for a positive count.
     */
    private static void choose(@NotNull SceneClient client, @NotNull SkirmishSetupScene scene, int list, int steps) {
        UiLayer layer = scene.getLayer();

        layer.setFocused(layer.getController().get(MenuLayerUtils.FIRST_LIST_ID + list, ComboBox.class));

        for (int step = 0; step < Math.abs(steps); step++) {
            client.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, steps > 0 ? Key.DOWN : Key.UP, 0));
        }
    }

    private static void assertSlot(@NotNull PlayerSlot slot, int slotIndex, @NotNull ControllerKind kind, @Nullable Faction faction) {
        Assertions.assertEquals(slotIndex, slot.getSlotIndex());
        Assertions.assertEquals(kind, slot.getControllerKind());
        Assertions.assertSame(faction, slot.findFaction());
    }

    private static boolean isStartEnabled(@NotNull SkirmishSetupScene scene) {
        return scene.getLayer().getController().get(SkirmishSetupScene.START_ID, Widget.class).isEnabled();
    }

    private static @NotNull String readDescription(@NotNull SkirmishSetupScene scene) {
        return scene.getLayer().getController().get(SkirmishSetupScene.DESCRIPTION_ID, Label.class).getText();
    }

    @Test
    void skirmish_setup_scene_starts_no_game_without_maps(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (StandardClientScenario scenario = new StandardClientScenario(storage)) {
            SceneClient client = scenario.getClient();
            SkirmishSetupScene scene = new SkirmishSetupScene(scenario.getStandard());

            scenario.start(scene);
            client.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.ENTER, 0));

            Assertions.assertNull(scene.createSetup(SEED));
            Assertions.assertEquals("", readDescription(scene));
            Assertions.assertNull(client.getScenes().findPendingScene());
            Assertions.assertSame(scene, client.getScenes().findScene());
        }
    }

    @Test
    void create_setup_should_give_the_first_playing_slot_to_the_person(@TempDir @NotNull Path storage) throws IOException, ModException {
        runSetup(storage, (client, standard, scene, wardens, raiders) -> {
            GameSetup setup = scene.createSetup(SEED);

            Assertions.assertNotNull(setup);
            Assertions.assertEquals(SEED, setup.getSeed());
            Assertions.assertEquals(DUEL_PLAYER_COUNT, setup.getPlayerCount());
            Assertions.assertEquals(DUEL_SLOT_COUNT, setup.getPlayers().size());
            assertSlot(setup.getPlayers().get(0), 0, ControllerKind.HUMAN, wardens);
            assertSlot(setup.getPlayers().get(1), 1, ControllerKind.COMPUTER, raiders);
            assertSlot(setup.getPlayers().get(2), NEUTRAL_SLOT, ControllerKind.NEUTRAL, null);
            Assertions.assertEquals("Duel: wardens against raiders", standard.describe(setup));
        });
    }

    @Test
    void skirmish_setup_scene_keeps_the_person_in_one_slot(@TempDir @NotNull Path storage) throws IOException, ModException {
        runSetup(storage, (client, standard, scene, wardens, raiders) -> {
            choose(client, scene, FIRST_CONTROLLER_LIST + LISTS_PER_SLOT, -1);
            choose(client, scene, FIRST_FACTION_LIST + LISTS_PER_SLOT, -1);
            choose(client, scene, FIRST_FACTION_LIST, 1);

            GameSetup setup = scene.createSetup(SEED);

            Assertions.assertNotNull(setup);
            assertSlot(setup.getPlayers().get(0), 0, ControllerKind.COMPUTER, raiders);
            assertSlot(setup.getPlayers().get(1), 1, ControllerKind.HUMAN, wardens);
            Assertions.assertTrue(isStartEnabled(scene));
        });
    }

    @Test
    void skirmish_setup_scene_leaves_closed_slots_out_of_the_game(@TempDir @NotNull Path storage) throws IOException, ModException {
        runSetup(storage, (client, standard, scene, wardens, raiders) -> {
            choose(client, scene, FIRST_CONTROLLER_LIST + LISTS_PER_SLOT, 1);

            GameSetup setup = scene.createSetup(SEED);

            Assertions.assertNotNull(setup);
            Assertions.assertEquals(DUEL_PLAYER_COUNT, setup.getPlayerCount());
            Assertions.assertEquals(DUEL_SLOT_COUNT - 1, setup.getPlayers().size());
            assertSlot(setup.getPlayers().get(0), 0, ControllerKind.HUMAN, wardens);
            assertSlot(setup.getPlayers().get(1), NEUTRAL_SLOT, ControllerKind.NEUTRAL, null);
            Assertions.assertEquals("Duel: wardens", standard.describe(setup));
        });
    }

    @Test
    void skirmish_setup_scene_starts_no_game_without_the_person(@TempDir @NotNull Path storage) throws IOException, ModException {
        runSetup(storage, (client, standard, scene, wardens, raiders) -> {
            choose(client, scene, FIRST_CONTROLLER_LIST, 1);
            scene.getLayer().setFocused(null);
            client.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.ENTER, 0));

            Assertions.assertNull(scene.createSetup(SEED));
            Assertions.assertFalse(isStartEnabled(scene));
            Assertions.assertNull(client.getScenes().findPendingScene());
        });
    }

    @Test
    void skirmish_setup_scene_starts_the_game_of_the_shown_setup(@TempDir @NotNull Path storage) throws IOException, ModException {
        runSetup(storage, (client, standard, scene, wardens, raiders) -> {
            client.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.ENTER, 0));

            StandardLoadingScene loading = Assertions.assertInstanceOf(StandardLoadingScene.class, client.getScenes().findPendingScene());

            Assertions.assertInstanceOf(StandardGameScene.class, loading.getNext(), "the game shows after the loading scene");
        });
    }

    @Test
    void skirmish_setup_scene_shows_the_slots_of_the_chosen_map(@TempDir @NotNull Path storage) throws IOException, ModException {
        runSetup(storage, (client, standard, scene, wardens, raiders) -> {
            UiLayer duel = scene.getLayer();

            Assertions.assertEquals((int) duel.getWidth() + 2 * DIALOG_MARGIN, scene.getMinimumWidth());
            Assertions.assertEquals((int) duel.getHeight() + 2 * DIALOG_MARGIN, scene.getMinimumHeight());

            choose(client, scene, MAP_LIST, 1);

            GameSetup setup = scene.createSetup(SEED);

            Assertions.assertNotSame(duel, scene.getLayer());
            Assertions.assertTrue(scene.getMinimumHeight() > (int) duel.getHeight() + 2 * DIALOG_MARGIN);
            Assertions.assertNotNull(setup);
            Assertions.assertEquals("Trio", setup.getMap().getName());
            assertSlot(setup.getPlayers().get(0), 0, ControllerKind.HUMAN, wardens);
            assertSlot(setup.getPlayers().get(1), 1, ControllerKind.COMPUTER, raiders);
            assertSlot(setup.getPlayers().get(2), THIRD_SLOT, ControllerKind.COMPUTER, null);
            Assertions.assertEquals("Trio: wardens against raiders against Player 3", standard.describe(setup));
        });
    }

    @Test
    void skirmish_setup_scene_keeps_an_unlisted_faction_until_one_is_chosen(@TempDir @NotNull Path storage) throws IOException, ModException {
        runSetup(storage, (client, standard, scene, wardens, raiders) -> {
            int thirdFactionList = FIRST_FACTION_LIST + THIRD_SLOT * LISTS_PER_SLOT;

            choose(client, scene, MAP_LIST, 1);

            ComboBox thirdFactions = scene.getLayer().getController().get(MenuLayerUtils.FIRST_LIST_ID + thirdFactionList, ComboBox.class);

            Assertions.assertEquals(ComboBox.NO_SELECTION, thirdFactions.getSelection());

            choose(client, scene, thirdFactionList, 2);

            GameSetup setup = scene.createSetup(SEED);

            Assertions.assertNotNull(setup);
            assertSlot(setup.getPlayers().get(2), THIRD_SLOT, ControllerKind.COMPUTER, raiders);
        });
    }

    @Test
    void skirmish_setup_scene_describes_the_shown_setup(@TempDir @NotNull Path storage) throws IOException, ModException {
        runSetup(storage, (client, standard, scene, wardens, raiders) -> {
            Assertions.assertEquals("Duel: wardens against raiders", readDescription(scene));

            choose(client, scene, FIRST_FACTION_LIST, 1);

            Assertions.assertEquals("Duel: raiders against raiders", readDescription(scene), "A changed faction shows at once.");

            choose(client, scene, FIRST_CONTROLLER_LIST + LISTS_PER_SLOT, 1);

            Assertions.assertEquals("Duel: raiders", readDescription(scene), "A closed slot leaves the description.");

            choose(client, scene, FIRST_CONTROLLER_LIST, 1);

            Assertions.assertEquals("", readDescription(scene), "A setup without the local player has no description.");

            choose(client, scene, MAP_LIST, 1);

            Assertions.assertEquals("Trio: wardens against raiders against Player 3", readDescription(scene), "Another map shows its setup.");
        });
    }

    @Test
    void create_setup_should_apply_the_choice_of_each_playing_slot() {
        Faction wardens = new Faction(ContentId.of("test", "wardens"));
        Faction raiders = new Faction(ContentId.of("test", "raiders"));
        SlotGames games = new SlotGames(wardens, raiders);
        GameSetup offered = games.createSetup(games.getMaps().get(0), 0L);
        List<ControllerKind> controllers = Arrays.asList(ControllerKind.COMPUTER, ControllerKind.HUMAN);

        GameSetup setup = SkirmishSetupScene.createSetup(offered, controllers, Arrays.asList(raiders, null), SEED);

        Assertions.assertNotNull(setup);
        Assertions.assertEquals(SEED, setup.getSeed());
        Assertions.assertEquals(DUEL_PLAYER_COUNT, setup.getPlayerCount());
        Assertions.assertEquals(DUEL_SLOT_COUNT, setup.getPlayers().size());
        assertSlot(setup.getPlayers().get(0), 0, ControllerKind.COMPUTER, raiders);
        assertSlot(setup.getPlayers().get(1), 1, ControllerKind.HUMAN, null);
        assertSlot(setup.getPlayers().get(2), NEUTRAL_SLOT, ControllerKind.NEUTRAL, null);
    }

    @Test
    void create_setup_should_create_no_setup_without_a_human_slot() {
        Faction wardens = new Faction(ContentId.of("test", "wardens"));
        Faction raiders = new Faction(ContentId.of("test", "raiders"));
        SlotGames games = new SlotGames(wardens, raiders);
        GameSetup offered = games.createSetup(games.getMaps().get(0), 0L);

        Assertions.assertNull(SkirmishSetupScene.createSetup(offered, Arrays.asList(ControllerKind.COMPUTER, null), List.of(wardens, raiders), SEED));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> SkirmishSetupScene.createSetup(offered, List.of(ControllerKind.HUMAN), List.of(wardens), SEED));
    }
}
