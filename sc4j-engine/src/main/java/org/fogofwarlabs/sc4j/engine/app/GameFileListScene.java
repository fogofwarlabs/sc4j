package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.scene.SceneSwitcher;
import org.fogofwarlabs.sc4j.engine.client.ui.*;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.file.GameFileSummary;
import org.fogofwarlabs.sc4j.engine.game.GameTimeUtils;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.install.ModFiles;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * Shows the stored games of a mod as a table to choose from: the engine default scene of the replay list and the load screen. It lists the folder of
 * the mod storage through the mod's registered formats when it opens ({@link ReplayLibrary}, {@link GameFileListUtils}), newest first, centered on
 * the screen in a layer of toolkit widgets built in code: a centered title, the table ({@link TableBox}) with one row per stored game (its map, its
 * players, its game time ({@link GameTimeUtils}), the date it was recorded ({@link ReplayLibrary#findRecordingTime}) and its file name), a line with
 * the number of entries, an open button (Enter, or a double press on an entry) and a back button (Escape), in the engine texts of the run's locale
 * ({@link AppTexts}). The players column names the playing slots by the mod's names ({@link #setPlayerNames}, by default {@code Player 1},
 * {@code Player 2}), two of them as {@code A vs B}, or shows their number when the format reads only that. A file of another version or content of
 * the mod shows grey, its map marked as another version; the scene does not open it and says so in the line under the table. Opening another selected
 * entry or going back is the mod's {@link Listener}'s choice; what shows behind the dialog, for example the mod's menu picture, is the mod's
 * {@link Backdrop} ({@link #setBackdrop}).
 */
public final class GameFileListScene implements ClientScene {
    /**
     * The id of the title label.
     */
    public static final int TITLE_ID = 1;
    /**
     * The id of the table.
     */
    public static final int LIST_ID = 2;
    /**
     * The id of the line with the number of entries.
     */
    public static final int STATUS_ID = 3;
    /**
     * The id of the open button.
     */
    public static final int OPEN_ID = 4;
    /**
     * The id of the back button.
     */
    public static final int BACK_ID = 5;

    /**
     * The headers of the table's columns: map, players, length, date, file.
     */
    public static final @NotNull List<@NotNull AppText> HEADERS = List.of(AppText.FILES_MAP, AppText.FILES_PLAYERS, AppText.FILES_LENGTH,
                                                                          AppText.FILES_DATE, AppText.FILES_FILE);

    private static final int WIDTH = 880;
    private static final int HEIGHT = 440;
    private static final int MARGIN = 16;
    private static final int LINE_HEIGHT = 24;
    private static final int BUTTON_WIDTH = 140;
    private static final int BUTTON_HEIGHT = 32;

    private static final int HALF = 2;
    /**
     * The margins left and right of the inner width.
     */
    private static final int HORIZONTAL_MARGIN_COUNT = 2;
    /**
     * The buttons of the bottom row, each with a margin to its right.
     */
    private static final int BUTTON_COUNT = 2;

    /**
     * The share of the table's width of each column: map, players, length, date, file.
     */
    private static final float @NotNull [] COLUMN_SHARES = {0.16f, 0.30f, 0.10f, 0.23f, 0.21f};
    private static final @NotNull DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT);
    private static final int TEXT_COLOR = 0xFFFFFFFF;
    private static final int OTHER_VERSION_COLOR = 0x909090FF;

    /**
     * Receives the choice made in a {@link GameFileListScene}.
     */
    public interface Listener {
        /**
         * Called when the user opens an entry.
         *
         * @param entry the entry
         */
        void onChosen(@NotNull GameFileEntry entry);

        /**
         * Called when the user leaves the list without choosing.
         */
        void onCancelled();
    }

    /**
     * Draws what shows behind the dialog of a {@link GameFileListScene}, for example the mod's menu picture.
     */
    @FunctionalInterface
    public interface Backdrop {
        /**
         * Draws the backdrop over the whole surface.
         *
         * @param surface the surface
         * @throws IOException if a picture cannot be read
         */
        void draw(@NotNull Canvas surface) throws IOException;
    }

    /**
     * Lists the entries of a {@link GameFileListScene} when it opens.
     */
    @FunctionalInterface
    public interface Source {
        /**
         * Lists the entries.
         *
         * @param client the client the scene runs on
         * @return the entries in their shown order
         * @throws IOException if the stored games cannot be listed
         */
        @NotNull List<@NotNull GameFileEntry> list(@NotNull SceneClient client) throws IOException;
    }

    /**
     * Creates a {@link GameFileListScene} instance of the replays in the mod's replay folder ({@link ModFiles#getReplaysDirectory()}), read
     * through the run's replay formats, newest recording first ({@link ReplayLibrary#list}).
     *
     * @param theme    the theme of the widgets
     * @param texts    the engine texts of the run's locale
     * @param tickRate the nominal duration of one tick of the mod's games, for the game time
     * @param listener the receiver of the choice
     * @return the created {@link GameFileListScene} instance
     */
    public static @NotNull GameFileListScene createReplayList(@NotNull Theme theme, @NotNull AppTexts texts, @NotNull TickRate tickRate,
                                                              @NotNull Listener listener) {
        return new GameFileListScene(texts.get(AppText.FILES_REPLAYS), theme, texts,
                                     client -> new ReplayLibrary(client.getRun()).list(), tickRate, listener);
    }

    /**
     * Creates a {@link GameFileListScene} instance of the saved games in the mod's save folder ({@link ModFiles#getSavesDirectory()}), read
     * through the run's save formats.
     *
     * @param theme    the theme of the widgets
     * @param texts    the engine texts of the run's locale
     * @param tickRate the nominal duration of one tick of the mod's games, for the game time
     * @param listener the receiver of the choice
     * @return the created {@link GameFileListScene} instance
     */
    public static @NotNull GameFileListScene createSaveList(@NotNull Theme theme, @NotNull AppTexts texts, @NotNull TickRate tickRate,
                                                            @NotNull Listener listener) {
        return new GameFileListScene(texts.get(AppText.FILES_SAVES), theme, texts,
                                     client -> GameFileListUtils.list(client.getRun().getContext().getFiles().getSavesDirectory(),
                                                                      client.getRun().getSaveFormats()),
                                     tickRate, listener);
    }

    /**
     * Describes an entry as the cells of its table row: the map, the players, the game time, the date it was recorded
     * ({@link ReplayLibrary#findRecordingTime}) and the file name. The map of a file of another version or content of the mod
     * ({@link GameFileSummary#findMismatch()}) says so.
     *
     * @param entry       the entry
     * @param tickRate    the nominal duration of one tick of the mod's games
     * @param playerNames the shown name of each playing slot
     * @param texts       the engine texts of the run's locale
     * @return the cells in column order
     */
    public static @NotNull List<@NotNull String> describe(@NotNull GameFileEntry entry, @NotNull TickRate tickRate,
                                                          @NotNull Function<@NotNull PlayerSlot, @NotNull String> playerNames,
                                                          @NotNull AppTexts texts) {
        GameFileSummary summary = entry.getSummary();
        List<PlayerSlot> players = summary.getPlayers();
        String shownPlayers;

        if (players.isEmpty()) {
            shownPlayers = texts.format(AppText.PLAYER_COUNT, summary.getPlayerCount());
        } else {
            List<String> names = new ArrayList<>(players.size());

            for (PlayerSlot player : players) {
                names.add(playerNames.apply(player));
            }

            shownPlayers = texts.joinPlayers(names);
        }

        String shownMap = summary.findMismatch() == null ? summary.getMapName() : texts.format(AppText.FILES_OTHER_VERSION, summary.getMapName());
        Instant recordingTime = ReplayLibrary.findRecordingTime(entry);

        return List.of(shownMap, shownPlayers, GameTimeUtils.format(summary.getTick(), tickRate),
                       DATE_FORMAT.format(recordingTime.atZone(ZoneId.systemDefault())), entry.getPath().getFileName().toString());
    }

    private static @NotNull Widget place(@NotNull Widget widget, int id, int x, int y, int width, int height) {
        widget.setId(id);
        widget.setBounds(x, y, width, height);

        return widget;
    }


    private final @NotNull AppTexts texts;
    private final @NotNull Source source;
    private final @NotNull TickRate tickRate;
    private final @NotNull Listener listener;

    private final @NotNull UiLayer layer;
    private final @NotNull TableBox table;
    private final @NotNull List<@NotNull GameFileEntry> entries;

    private @Nullable Backdrop backdrop;
    private @NotNull Function<@NotNull PlayerSlot, @NotNull String> playerNames;

    /**
     * Creates a {@link GameFileListScene} instance; it lists nothing until it opens.
     *
     * @param title    the title
     * @param theme    the theme of the widgets
     * @param texts    the engine texts of the run's locale
     * @param source   lists the entries when the scene opens
     * @param tickRate the nominal duration of one tick of the mod's games, for the game time
     * @param listener the receiver of the choice
     */
    public GameFileListScene(@NotNull String title, @NotNull Theme theme, @NotNull AppTexts texts, @NotNull Source source,
                             @NotNull TickRate tickRate, @NotNull Listener listener) {
        int rowHeight = theme.get(Widget.FONT).getLineHeight();
        int listTop = MARGIN + LINE_HEIGHT + MARGIN;
        int buttonTop = HEIGHT - MARGIN - BUTTON_HEIGHT;
        int statusTop = buttonTop - MARGIN - LINE_HEIGHT;
        int innerWidth = WIDTH - MARGIN * HORIZONTAL_MARGIN_COUNT;
        int openLeft = WIDTH - MARGIN * BUTTON_COUNT - BUTTON_WIDTH * BUTTON_COUNT;
        int backLeft = WIDTH - MARGIN - BUTTON_WIDTH;

        List<String> headers = new ArrayList<>(HEADERS.size());
        Panel panel = new Panel();
        Label shownTitle = new Label(title);
        Button open = new Button(texts.get(AppText.FILES_OPEN));
        Button back = new Button(texts.get(AppText.BACK));

        for (AppText header : HEADERS) {
            headers.add(texts.get(header));
        }

        this.texts    = texts;
        this.source   = source;
        this.tickRate = tickRate;
        this.listener = listener;

        this.layer   = new UiLayer(title, theme, false);
        this.table   = new TableBox(rowHeight, COLUMN_SHARES, headers, false);
        this.entries = new ArrayList<>();

        this.backdrop    = null;
        this.playerNames = slot -> texts.format(AppText.PLAYER, slot.getSlotIndex() + 1);

        shownTitle.setTextAlignment(TextAlignment.CENTER);

        open.setTextAlignment(TextAlignment.CENTER);
        open.setDefault(true);

        back.setTextAlignment(TextAlignment.CENTER);
        back.setCancel(true);

        panel.setBounds(0, 0, WIDTH, HEIGHT);
        panel.add(place(shownTitle, TITLE_ID, MARGIN, MARGIN, innerWidth, LINE_HEIGHT));
        panel.add(place(this.table, LIST_ID, MARGIN, listTop, innerWidth, statusTop - MARGIN - listTop));
        panel.add(place(new Label(""), STATUS_ID, MARGIN, statusTop, innerWidth, LINE_HEIGHT));
        panel.add(place(open, OPEN_ID, openLeft, buttonTop, BUTTON_WIDTH, BUTTON_HEIGHT));
        panel.add(place(back, BACK_ID, backLeft, buttonTop, BUTTON_WIDTH, BUTTON_HEIGHT));

        this.layer.setBounds(0, 0, WIDTH, HEIGHT);
        this.layer.add(panel);
        this.layer.getController().bind(this.table).onActivated(shown -> this.openSelected());
        this.layer.getController().bind(open).onActivated(button -> this.openSelected());
        this.layer.getController().bind(back).onActivated(button -> listener.onCancelled());
    }

    /**
     * @return the listed entries in their shown order, empty before the scene opens
     */
    public @NotNull List<@NotNull GameFileEntry> getEntries() {
        return List.copyOf(this.entries);
    }

    /**
     * @return what shows behind the dialog, or {@code null} for the client's black background
     */
    public @Nullable Backdrop getBackdrop() {
        return this.backdrop;
    }

    /**
     * Sets what shows behind the dialog.
     *
     * @param backdrop the backdrop, or {@code null} for the client's black background
     */
    public void setBackdrop(@Nullable Backdrop backdrop) {
        this.backdrop = backdrop;
    }

    /**
     * Sets the shown name of each playing slot in the players column, for example the name of its faction.
     *
     * @param playerNames the shown name of each playing slot
     */
    public void setPlayerNames(@NotNull Function<@NotNull PlayerSlot, @NotNull String> playerNames) {
        this.playerNames = playerNames;
    }

    /**
     * @return the table of the stored games
     */
    public @NotNull TableBox getTable() {
        return this.table;
    }

    /**
     * @return the dialog of the scene
     */
    public @NotNull UiLayer getLayer() {
        return this.layer;
    }

    /**
     * @return the selected entry, or {@code null} for none
     */
    public @Nullable GameFileEntry getSelectedEntry() {
        int selection = this.table.getSelection();

        return selection >= 0 && selection < this.entries.size() ? this.entries.get(selection) : null;
    }


    /**
     * Opens the scene and loads what it shows. A switcher calls it before the next {@link #update} each time it switches to the scene or covers
     * a scene with it, also when the scene is already open.
     * <p>
     * Lists the stored games and selects the first, the newest.
     *
     * @param context the client's shared services
     * @throws IOException if the stored games cannot be listed
     */
    @Override
    public void open(@NotNull SceneClient context) throws IOException {
        List<TableRow> rows = new ArrayList<>();

        this.entries.clear();
        this.entries.addAll(this.source.list(context));

        for (GameFileEntry entry : this.entries) {
            int color = entry.getSummary().findMismatch() == null ? TEXT_COLOR : OTHER_VERSION_COLOR;

            rows.add(new TableRow(describe(entry, this.tickRate, this.playerNames, this.texts), color, null));
        }

        this.table.setRows(rows);
        this.table.setSelection(this.entries.isEmpty() ? TableBox.NO_SELECTION : 0);

        LayerController controller = this.layer.getController();

        controller.get(STATUS_ID, Label.class).setText(this.entries.isEmpty() ? this.texts.get(AppText.FILES_EMPTY)
                                                                              : this.texts.format(AppText.FILES_COUNT, this.entries.size()));
        controller.get(OPEN_ID, Button.class).setEnabled(!this.entries.isEmpty());
    }

    /**
     * Updates the scene at the supplied time. The list changes only on input.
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
        return WIDTH + 2 * MARGIN;
    }

    /**
     * Returns the logical height the scene needs to show whole: the dialog's height with a margin on each side.
     *
     * @return the logical height the scene needs
     */
    @Override
    public int getMinimumHeight() {
        return HEIGHT + 2 * MARGIN;
    }

    /**
     * Draws the scene: the backdrop, then the dialog, centered on the surface.
     *
     * @param surface the surface
     * @throws IOException if the backdrop cannot read a picture it draws
     */
    @Override
    public void draw(@NotNull Canvas surface) throws IOException {
        Backdrop current = this.backdrop;

        if (current != null) {
            current.draw(surface);
        }

        this.layer.setPosition((surface.getWidth() - WIDTH) / (float) HALF, (surface.getHeight() - HEIGHT) / (float) HALF);
        this.layer.draw(surface);
    }

    /**
     * Handles an input event while the scene is current and no layer over it took the event
     * ({@link SceneSwitcher#handleInput}). A covered scene gets only the events the covering scene
     * hands on.
     * <p>
     * The dialog takes the event.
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
     * @return {@code true} if a text input of the list's layer has the focus, {@code false} otherwise
     */
    @Override
    public boolean isTakingText() {
        return this.layer.isTakingText();
    }

    private void openSelected() {
        GameFileEntry entry = this.getSelectedEntry();

        if (entry == null) {
            return;
        }

        if (entry.getSummary().findMismatch() != null) {
            this.layer.getController().get(STATUS_ID, Label.class).setText(this.texts.get(AppText.FILES_OTHER_VERSION_REFUSED));

            return;
        }

        this.listener.onChosen(entry);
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
