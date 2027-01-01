package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.animation.effect.SoundPlayback;
import org.fogofwarlabs.sc4j.engine.client.audio.PlayingSound;
import org.fogofwarlabs.sc4j.engine.client.hud.CommandHotkeys;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.view.ContentNames;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.StandardGameView;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.PlayerOutcome;
import org.fogofwarlabs.sc4j.engine.mod.ModGames;
import org.fogofwarlabs.sc4j.engine.rules.StandardRuleset;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

/**
 * Holds how the engine's default scenes look and sound for a mod: the font and theme of the menus, the shown names of the content, the team
 * colours of the players, the world of a game screen ({@link GameWorld}) and its command card ({@link CommandCardSetup}), the sounds and
 * the music of the menus and the game, and the pictures behind the loading and outcome scenes. The engine default is {@link StandardLook}; a
 * mod that keeps the default scenes but has its own look implements this contract.
 */
public interface ClientLook extends AutoCloseable {
    /**
     * @return the font of the menus and the HUD texts
     */
    @NotNull Font getFont();

    /**
     * Returns the theme of the menus and popups. The default is a theme of the font alone.
     *
     * @return the theme
     */
    default @NotNull Theme getTheme() {
        return new Theme.Builder().set(Widget.FONT, this.getFont()).build();
    }

    /**
     * Returns the shown names of the content. The default is the name of each content id.
     *
     * @return the shown names
     */
    default @NotNull ContentNames getNames() {
        return type -> type.getId().getName();
    }

    /**
     * Returns the team colours of the players by colour index. The default is {@link StandardGameView#DEFAULT_TEAM_COLORS}.
     *
     * @return the colours, packed {@code 0xRRGGBB}
     */
    default @NotNull List<@NotNull Integer> getTeamColors() {
        return StandardGameView.DEFAULT_TEAM_COLORS;
    }

    /**
     * Creates how a game screen shows a game's world. The default is the {@link StandardGameWorld} without pictures.
     *
     * @param canvas the canvas the world draws on
     * @param view   the view of the shown game
     * @return the created {@link GameWorld} instance, closed by the screen
     */
    default @NotNull GameWorld createWorld(@NotNull Canvas canvas, @NotNull GameView view) {
        return new StandardGameWorld(canvas, view);
    }

    /**
     * Creates how a game screen commands. The default is the engine command card of a game of the
     * {@link StandardRuleset} ({@link CommandCardUtils}).
     *
     * @param game   the game
     * @param games  the mod's games, with their command types
     * @param locale the run's locale
     * @return the created {@link CommandCardSetup} instance, or {@code null} for a game without command card
     */
    default @Nullable CommandCardSetup createCommandCard(@NotNull Game game, @NotNull ModGames games, @NotNull Locale locale) {
        return CommandCardUtils.create(game, games.getCommands(), this.getNames(), locale, this.createHotkeys());
    }

    /**
     * Creates the hotkeys of the default command card. The default has the rally key only.
     *
     * @return the created {@link CommandHotkeys} instance
     */
    default @NotNull CommandHotkeys createHotkeys() {
        return CommandCardUtils.createHotkeys();
    }

    /**
     * Plays a sound of the scenes. The default plays nothing.
     * <p>
     * A notification of a game tick stops the returned playback when a rollback removes the notification ({@link StandardNotifications}).
     *
     * @param sound the sound
     * @return the playback of the started sound, such as a {@link PlayingSound}, or {@code null} if no sound started
     */
    default @Nullable SoundPlayback play(@NotNull ClientSound sound) {
        return null;
    }

    /**
     * Plays the music of a part of the client: {@link ClientMusic#MENU} each time the main menu shows and {@link ClientMusic#GAME} each time a
     * game or a replay shows. A look keeps music that already plays. The default plays nothing.
     *
     * @param music the music
     */
    default void playMusic(@NotNull ClientMusic music) {
    }

    /**
     * Draws the picture behind the text of the loading scene ({@link StandardLoadingScene}) over the whole surface, for example a picture of
     * the local player's faction. The default draws none.
     *
     * @param surface the surface
     * @param faction the faction of the local player, or {@code null} for a game without one
     * @throws IOException if the picture cannot be read
     */
    default void drawLoadingPicture(@NotNull Canvas surface, @Nullable Faction faction) throws IOException {
    }

    /**
     * Draws the picture behind the dialog of the outcome scene ({@link StandardOutcomeScene}) over the whole surface, for example a victory or
     * defeat backdrop. The default draws none.
     *
     * @param surface the surface
     * @param outcome the outcome of the local player, {@link PlayerOutcome#VICTORY}, {@link PlayerOutcome#DEFEAT} or {@link PlayerOutcome#DRAW}
     * @param faction the faction of the local player, or {@code null} for a slot without one
     * @throws IOException if the picture cannot be read
     */
    default void drawOutcomePicture(@NotNull Canvas surface, @NotNull PlayerOutcome outcome, @Nullable Faction faction) throws IOException {
    }

    /**
     * Disposes resources: releases the font and the pictures of the look.
     */
    @Override
    void close();
}
