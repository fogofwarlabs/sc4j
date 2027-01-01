package org.fogofwarlabs.sc4j.example.client;

import org.fogofwarlabs.sc4j.base.text.TextCatalog;
import org.fogofwarlabs.sc4j.engine.app.scene.ClientMusic;
import org.fogofwarlabs.sc4j.engine.app.scene.CommandCardSetup;
import org.fogofwarlabs.sc4j.engine.app.scene.StandardLook;
import org.fogofwarlabs.sc4j.engine.client.audio.MusicPlaylist;
import org.fogofwarlabs.sc4j.engine.client.hud.CommandButton;
import org.fogofwarlabs.sc4j.engine.client.hud.CommandCardSource;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.mod.ModGames;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.fogofwarlabs.sc4j.engine.resource.ResourceProvider;
import org.fogofwarlabs.sc4j.example.order.PauseProductionCommandType;
import org.fogofwarlabs.sc4j.example.rules.ProductionPause;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Holds the look of the example's scenes: the engine default look with the example's names, keys and team colours, the menu music, and a
 * command card with a pause button for the local player's producers ({@link PauseProductionAction}). The button pauses the selected producers,
 * or resumes them when the first selected unit is paused; its labels are the texts of the catalog {@value #CATALOG_NAME}. The menu plays the
 * pack's track {@link #MENU_THEME} in a loop; a game fades it out.
 */
public final class ExampleLook extends StandardLook {
    /**
     * The base name of the catalog of the command labels, {@code example/texts/commands.properties} and its translations.
     */
    public static final @NotNull String CATALOG_NAME = "example.texts.commands";
    /**
     * The key of the label of the button that pauses a queue.
     */
    public static final @NotNull String PAUSE_LABEL = "pause-production";
    /**
     * The key of the label of the button that resumes a queue.
     */
    public static final @NotNull String RESUME_LABEL = "resume-production";
    /**
     * The pack sound of the menu music.
     */
    public static final @NotNull ResourceKey MENU_THEME = ResourceKey.of("menu-theme");

    private static final @NotNull TextCatalog CATALOG = new TextCatalog(CATALOG_NAME, ExampleLook.class.getClassLoader());

    private final @NotNull PauseProductionCommandType pauseCommand;
    private final @NotNull MusicPlaylist music;
    private final @NotNull ResourceProvider sounds;

    /**
     * Creates an {@link ExampleLook} instance with the settings of a builder.
     *
     * @param builder      the builder
     * @param pauseCommand the pause command of the example's command stream
     * @param music        the client's music
     * @param sounds       the provider of the music tracks, the example's pack
     */
    public ExampleLook(@NotNull Builder builder, @NotNull PauseProductionCommandType pauseCommand, @NotNull MusicPlaylist music,
                       @NotNull ResourceProvider sounds) {
        super(builder);

        this.pauseCommand = pauseCommand;
        this.music        = music;
        this.sounds       = sounds;
    }

    /**
     * Plays the menu track for the menu and fades the music out for a game.
     *
     * @param music the music
     */
    @Override
    public void playMusic(@NotNull ClientMusic music) {
        this.music.play(this.sounds, music == ClientMusic.MENU ? List.of(MENU_THEME) : List.of());
    }

    /**
     * Creates how a game screen commands: the engine command card of the game with a pause button.
     *
     * @param game   the game
     * @param games  the mod's games, with their command types
     * @param locale the run's locale
     * @return the created {@link CommandCardSetup} instance, or {@code null} for a game without command card
     */
    @Override
    public @Nullable CommandCardSetup createCommandCard(@NotNull Game game, @NotNull ModGames games, @NotNull Locale locale) {
        CommandCardSetup card = super.createCommandCard(game, games, locale);

        if (card == null) {
            return null;
        }

        CommandCardSource standard = card.getSource();
        ProductionPause pause = game.getSystem(ProductionPause.KEY);
        PauseProductionAction pauseAction = new PauseProductionAction(game, this.pauseCommand, true);
        PauseProductionAction resumeAction = new PauseProductionAction(game, this.pauseCommand, false);
        String pauseLabel = CATALOG.get(PAUSE_LABEL, locale);
        String resumeLabel = CATALOG.get(RESUME_LABEL, locale);
        CommandCardSource source = (player, selection, capacity) -> {
            List<CommandButton> buttons = standard.createButtons(player, selection, capacity);
            Unit first = selection.get(0);

            if (buttons.size() >= capacity || !pauseAction.isProducer(player, first)) {
                return buttons;
            }

            List<CommandButton> withPause = new ArrayList<>(buttons);

            withPause.add(pause.isPaused(first) ? new CommandButton.Builder(resumeLabel, resumeAction).build()
                                                : new CommandButton.Builder(pauseLabel, pauseAction).build());

            return withPause;
        };

        return new CommandCardSetup(source, card.findDefaultAction(), card.findCancelAction(), card.findOrderTexts());
    }
}
