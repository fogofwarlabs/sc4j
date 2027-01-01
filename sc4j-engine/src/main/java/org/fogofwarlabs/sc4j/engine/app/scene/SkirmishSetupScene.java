package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.AppTexts;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.*;
import org.fogofwarlabs.sc4j.engine.client.view.ContentNames;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.file.GameFileSummary;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.mod.ModGames;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Shows the engine default game setup, built in code: the map among the mod's maps ({@link ModGames#getMaps()}) and, for each playing slot of
 * the mod's setup of the map ({@link ModGames#createSetup}), who plays it (the local player, a computer player or nobody) and its faction among
 * the content's factions ({@link Faction#KIND}). The local player plays the first playing slot at first and one slot at most; the slots keep
 * the teams and colours of the mod's setup, and its factions until another is chosen, also a faction the content does not list or none, whose
 * list then selects nothing. A line below the lists describes the shown setup ({@link StandardClient#describe}) and follows every change of
 * the map, a player or a faction. Start plays the shown setup ({@link #createSetup(long)}) in a {@link StandardGameScene} after its
 * {@link StandardLoadingScene} and does nothing without a map or a slot of the local player; back returns to the main menu. The game's seed
 * is the client time of the start. The buttons play the look's button sounds ({@link StandardClient#bindSounds}).
 */
public final class SkirmishSetupScene implements ClientScene {
    /**
     * The id of the start button.
     */
    public static final int START_ID = MenuLayerUtils.FIRST_BUTTON_ID;
    /**
     * The id of the back button.
     */
    public static final int BACK_ID = START_ID + 1;
    /**
     * The id of the line that describes the shown setup.
     */
    public static final int DESCRIPTION_ID = 2;

    private static final int MAP_LIST = 0;
    private static final int FIRST_SLOT_LIST = 1;

    private static final long PREVIEW_SEED = 0L;

    private static final int DIALOG_MARGIN = 16;

    /**
     * Names who plays a playing slot, in the order of the slot's controller list.
     */
    private enum SlotController {
        /**
         * The local player.
         */
        PERSON(AppText.SETUP_YOU, ControllerKind.HUMAN),
        /**
         * A computer player.
         */
        COMPUTER(AppText.SETUP_COMPUTER, ControllerKind.COMPUTER),
        /**
         * Nobody: the game has no player in the slot.
         */
        CLOSED(AppText.SETUP_CLOSED, null);

        private final @NotNull AppText text;
        private final @Nullable ControllerKind kind;

        SlotController(@NotNull AppText text, @Nullable ControllerKind kind) {
            this.text = text;
            this.kind = kind;
        }
    }

    /**
     * Creates the setup of a game of the local player from a setup of computer players: the first computer slot becomes a human slot.
     *
     * @param setup the setup of computer players
     * @return the created {@link GameSetup} instance, with the setup's map, seed, options and capacities
     */
    public static @NotNull GameSetup createPersonSetup(@NotNull GameSetup setup) {
        GameSetup.Builder builder = new GameSetup.Builder(setup.getMap());
        boolean personPlaced = false;

        for (PlayerSlot slot : setup.getPlayers()) {
            if (!personPlaced && slot.getControllerKind() == ControllerKind.COMPUTER) {
                personPlaced = true;

                builder.addPlayer(new PlayerSlot(slot.getSlotIndex(), ControllerKind.HUMAN, slot.getTeam(), slot.getColorIndex(), slot.findFaction()));
            } else {
                builder.addPlayer(slot);
            }
        }

        return builder.setPlayerCount(setup.getPlayerCount())
                      .setSeed(setup.getSeed())
                      .setOptions(setup.getOptions())
                      .setPoolCapacities(setup.getPoolCapacities())
                      .build();
    }

    /**
     * Creates the setup of a game from a mod's setup and a choice for each of its human and computer slots ({@link ControllerKind#isPlaying()}),
     * in slot order: who plays the slot, or nobody, and its faction. The other slots stay as they are, and a slot nobody plays is left out.
     *
     * @param offered     the mod's setup
     * @param controllers who plays each playing slot, {@code null} for nobody
     * @param factions    the faction of each playing slot, {@code null} for none
     * @param seed        the seed of the game's random generator
     * @return the created {@link GameSetup} instance, with the offered setup's map, player count, options and capacities, or {@code null} if
     *         nobody plays a human slot
     * @throws IllegalArgumentException if the lists do not hold one choice for each playing slot
     */
    public static @Nullable GameSetup createSetup(@NotNull GameSetup offered, @NotNull List<@Nullable ControllerKind> controllers,
                                                  @NotNull List<@Nullable Faction> factions, long seed) {
        int playingCount = GameFileSummary.findPlayingSlots(offered.getPlayers()).size();

        if (controllers.size() != playingCount || factions.size() != playingCount) {
            throw Exceptions.newIllegalArgumentException("The setup has {0} playing slots, not {1} players and {2} factions.", playingCount,
                                                         controllers.size(), factions.size());
        }

        GameSetup.Builder builder = new GameSetup.Builder(offered.getMap());
        boolean personPlaced = false;
        int row = 0;

        for (PlayerSlot slot : offered.getPlayers()) {
            if (!slot.getControllerKind().isPlaying()) {
                builder.addPlayer(slot);

                continue;
            }

            ControllerKind kind = controllers.get(row);
            Faction faction = factions.get(row);

            row++;

            if (kind == null) {
                continue;
            }

            personPlaced |= kind == ControllerKind.HUMAN;

            builder.addPlayer(new PlayerSlot(slot.getSlotIndex(), kind, slot.getTeam(), slot.getColorIndex(), faction));
        }

        if (!personPlaced) {
            return null;
        }

        return builder.setPlayerCount(offered.getPlayerCount())
                      .setSeed(seed)
                      .setOptions(offered.getOptions())
                      .setPoolCapacities(offered.getPoolCapacities())
                      .build();
    }


    private final @NotNull StandardClient standard;
    private final @NotNull List<@NotNull Faction> factions;

    private @Nullable GameSetup offered;
    private @NotNull List<@NotNull PlayerSlot> slots;
    private @NotNull UiLayer layer;

    /**
     * Creates a {@link SkirmishSetupScene} instance.
     *
     * @param standard the shared services of the default scenes
     */
    public SkirmishSetupScene(@NotNull StandardClient standard) {
        this.standard = standard;
        this.factions = standard.getClient().getRun().getGameDefinition().getContentDefinition().getTypes(Faction.KIND).getTypes();

        this.offered = null;
        this.slots   = List.of();
        this.layer   = this.createLayer(0);
    }

    /**
     * @return the dialog of the setup; choosing another map replaces it
     */
    public @NotNull UiLayer getLayer() {
        return this.layer;
    }


    /**
     * Opens the scene and loads what it shows. A switcher calls it before the next {@link #update} each time it switches to the scene or covers a
     * scene with it, also when the scene is already open.
     * <p>
     * Shows the first map with the playing slots of the mod's setup of it and binds the lists, start and back.
     *
     * @param context the client's shared services
     */
    @Override
    public void open(@NotNull SceneClient context) {
        this.showMap(context, 0);
    }

    /**
     * Creates the setup the dialog shows ({@link #createSetup(GameSetup, List, List, long)}): the mod's setup of the chosen map with the chosen
     * player and faction of each playing slot, without the closed slots.
     *
     * @param seed the seed of the game's random generator
     * @return the created {@link GameSetup} instance, or {@code null} if the mod has no maps or no slot is the local player's
     */
    public @Nullable GameSetup createSetup(long seed) {
        GameSetup setup = this.offered;

        if (setup == null) {
            return null;
        }

        List<ControllerKind> controllers = new ArrayList<>(this.slots.size());
        List<Faction> chosen = new ArrayList<>(this.slots.size());

        for (int row = 0; row < this.slots.size(); row++) {
            controllers.add(this.readController(row).kind);
            chosen.add(this.readFaction(row));
        }

        return createSetup(setup, controllers, chosen, seed);
    }

    private void showMap(@NotNull SceneClient context, int mapIndex) {
        List<MapReference> maps = this.standard.getGames().getMaps();
        GameSetup setup = maps.isEmpty() ? null : this.standard.getGames().createSetup(maps.get(mapIndex), 0L);

        this.offered = setup;
        this.slots   = setup != null ? GameFileSummary.findPlayingSlots(setup.getPlayers()) : List.of();
        this.layer   = this.createLayer(this.slots.size());

        this.fillLists(maps, mapIndex);
        this.bindLists(context);
        this.updateSetup();
    }

    private @NotNull UiLayer createLayer(int slotCount) {
        AppTexts texts = this.standard.getTexts();
        MenuLayerBuilder builder = new MenuLayerBuilder("game-setup", this.standard.getLook().getTheme(), false, texts.get(AppText.SETUP_TITLE));

        builder.addList(texts.get(AppText.SETUP_MAP));

        for (int row = 0; row < slotCount; row++) {
            builder.addList(texts.format(AppText.SETUP_SLOT, row + 1));

            if (!this.factions.isEmpty()) {
                builder.addList(texts.get(AppText.SETUP_FACTION));
            }
        }

        builder.addText("").setId(DESCRIPTION_ID);
        builder.addButton(texts.get(AppText.SETUP_START));
        builder.addButton(texts.get(AppText.BACK));

        UiLayer created = builder.build();

        created.setMargin(DIALOG_MARGIN);
        this.standard.bindSounds(created);

        return created;
    }

    /**
     * Fills the lists: a faction list selects the slot's faction, or nothing for a faction the content does not list.
     */
    private void fillLists(@NotNull List<@NotNull MapReference> maps, int mapIndex) {
        AppTexts texts = this.standard.getTexts();
        ContentNames names = this.standard.getLook().getNames();
        List<String> mapNames = new ArrayList<>();
        List<String> controllers = new ArrayList<>();
        List<String> factionNames = new ArrayList<>();

        for (MapReference map : maps) {
            mapNames.add(map.getName());
        }

        for (SlotController controller : SlotController.values()) {
            controllers.add(texts.get(controller.text));
        }

        for (Faction faction : this.factions) {
            factionNames.add(names.getName(faction));
        }

        MenuLayerUtils.fill(this.layer, MAP_LIST, mapNames, mapIndex);

        for (int row = 0; row < this.slots.size(); row++) {
            SlotController controller = row == 0 ? SlotController.PERSON : SlotController.COMPUTER;

            MenuLayerUtils.fill(this.layer, this.findControllerList(row), controllers, controller.ordinal());

            if (!this.factions.isEmpty()) {
                ComboBox list = this.findList(this.findFactionList(row));

                list.setEntries(factionNames);
                list.setSelection(this.factions.indexOf(this.slots.get(row).findFaction()));
            }
        }
    }

    private void bindLists(@NotNull SceneClient context) {
        LayerController controller = this.layer.getController();

        controller.bind(MenuLayerUtils.FIRST_LIST_ID + MAP_LIST).onChanged(list -> this.onMapChanged(context));

        for (int row = 0; row < this.slots.size(); row++) {
            int changedRow = row;

            controller.bind(MenuLayerUtils.FIRST_LIST_ID + this.findControllerList(row)).onChanged(list -> this.onControllerChanged(changedRow));

            if (!this.factions.isEmpty()) {
                controller.bind(MenuLayerUtils.FIRST_LIST_ID + this.findFactionList(row)).onChanged(list -> this.updateSetup());
            }
        }

        controller.bind(START_ID).onActivated(button -> this.start(context));
        controller.bind(BACK_ID).onActivated(button -> this.standard.showMenu());
    }

    /**
     * Shows the chosen map in a new dialog whose map list keeps the focus.
     */
    private void onMapChanged(@NotNull SceneClient context) {
        this.showMap(context, MenuLayerUtils.readSelection(this.layer, MAP_LIST));

        this.layer.setFocused(this.findList(MAP_LIST));
    }

    /**
     * Keeps the local player in one slot: a slot that becomes the local player's turns the other slot of the local player into a computer
     * player's.
     */
    private void onControllerChanged(int changedRow) {
        if (this.readController(changedRow) == SlotController.PERSON) {
            for (int row = 0; row < this.slots.size(); row++) {
                if (row != changedRow && this.readController(row) == SlotController.PERSON) {
                    this.findList(this.findControllerList(row)).setSelection(SlotController.COMPUTER.ordinal());
                }
            }
        }

        this.updateSetup();
    }

    /**
     * Shows the setup start would play: enables start and describes the setup, or disables start and shows no description without a setup.
     */
    private void updateSetup() {
        GameSetup setup = this.createSetup(PREVIEW_SEED);
        LayerController controller = this.layer.getController();

        controller.get(START_ID, Widget.class).setEnabled(setup != null);
        controller.get(DESCRIPTION_ID, Label.class).setText(setup != null ? this.standard.describe(setup) : "");
    }

    private @NotNull SlotController readController(int row) {
        return SlotController.values()[MenuLayerUtils.readSelection(this.layer, this.findControllerList(row))];
    }

    /**
     * Reads the chosen faction of a slot: the slot's faction while its faction list selects nothing.
     */
    private @Nullable Faction readFaction(int row) {
        if (this.factions.isEmpty()) {
            return this.slots.get(row).findFaction();
        }

        int selection = this.findList(this.findFactionList(row)).getSelection();

        return selection != ComboBox.NO_SELECTION ? this.factions.get(selection) : this.slots.get(row).findFaction();
    }

    private @NotNull ComboBox findList(int index) {
        return this.layer.getController().get(MenuLayerUtils.FIRST_LIST_ID + index, ComboBox.class);
    }

    private int findControllerList(int row) {
        return this.factions.isEmpty() ? FIRST_SLOT_LIST + row : FIRST_SLOT_LIST + 2 * row;
    }

    private int findFactionList(int row) {
        return this.findControllerList(row) + 1;
    }

    private void start(@NotNull SceneClient context) {
        GameSetup setup = this.createSetup(context.getTime());

        if (setup == null) {
            return;
        }

        context.getScenes().replace(new StandardLoadingScene(this.standard, setup, new StandardGameScene(this.standard, setup)));
    }

    /**
     * Updates the scene at the supplied time. The setup changes only on input.
     *
     * @param time the client time in milliseconds
     */
    @Override
    public void update(long time) {
    }

    /**
     * Returns the logical width the scene needs to show whole: the dialog's width with a margin on each side.
     *
     * @return the logical width the scene needs
     */
    @Override
    public int getMinimumWidth() {
        return this.layer.getMinimumWidth();
    }

    /**
     * Returns the logical height the scene needs to show whole: the dialog's height with a margin on each side.
     *
     * @return the logical height the scene needs
     */
    @Override
    public int getMinimumHeight() {
        return this.layer.getMinimumHeight();
    }

    /**
     * Draws the scene: the setup, centered.
     *
     * @param surface the surface
     */
    @Override
    public void draw(@NotNull Canvas surface) {
        this.layer.place(surface.getWidth(), surface.getHeight());
        this.layer.draw(surface);
    }

    /**
     * Handles an input event the scene's stack hands to it: the setup takes it.
     *
     * @param event the event
     * @return {@code true} if the scene used the event, {@code false} otherwise
     */
    @Override
    public boolean handleInput(@NotNull InputEvent event) {
        return this.layer.handleInput(event);
    }

    /**
     * Returns whether an edit control of the scene has the focus.
     *
     * @return {@code true} if a text input of the setup's layer has the focus, {@code false} otherwise
     */
    @Override
    public boolean isTakingText() {
        return this.layer.isTakingText();
    }

    /**
     * Closes the scene and releases what it holds. A switcher closes a scene it opened when the scene is left or the switcher closes, and the
     * retained scene only when the switcher closes, also if it never opened it. It closes no other scene it never opened.
     * <p>
     * The dialog holds nothing to release.
     */
    @Override
    public void close() {
    }
}
