package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommand;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.engine.client.hud.WaitingDialog;
import org.fogofwarlabs.sc4j.engine.client.text.StyledText;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.GameTimeUtils;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGame;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomChatLine;
import org.fogofwarlabs.sc4j.engine.net.room.GameChat;
import org.fogofwarlabs.sc4j.engine.net.room.RoomSession;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.NetworkSession;
import org.fogofwarlabs.sc4j.engine.session.SimulationEnd;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.UncheckedIOException;
import java.util.Arrays;

/**
 * Plays the started network game of a room ({@link RoomSession}) on the session scene: the engine default network game scene, whose local
 * player plays its member's slot with the look's command card and the production queue panel ({@link #showCommandCard}). The scene owns the
 * room and closes it, also when its open fails.
 * <p>
 * The room creates the game before the scene, so the scene's preparation ({@link #prepare}) queues nothing. Opening, after the preparation,
 * reports that this machine is ready ({@link RoomSession#reportReady()}); the first tick runs once every machine reported it, and the status
 * line shows the game time with {@link AppText#STATUS_WAITING} until then. The ticks run through the pacer of the network game until the game
 * is over ({@link RoomSession#runDueTicks(long)}), each once the other machines' turns for it arrived; while the session waits for an overdue
 * machine, the screen's {@link WaitingDialog} names it by its member's name. The game has no pause and no game speed; {@code /leave} is its
 * session command.
 * <p>
 * A typed line that is no slash command is chat to every other machine ({@link GameChat}), and {@code /whisper} sends a line to the member of a
 * name; received lines show as messages, the name of a line's writer in the team colour of its player.
 * <p>
 * The game is decided once its outcome is final on this machine ({@link RoomSession#isDecided()}): the scene stores the replay the room recorded
 * ({@link RoomSession#findRecording()}), leaves the game and shows the {@link StandardOutcomeScene} of the local player ({@link #showOutcome}), or
 * the main menu for an observer. Leaving the scene also stores the replay and leaves the game; a network failure leaves it. Once left, each
 * update answers the other machines until the departure is complete or its time passed ({@link NetworkGame#isFinished()}), and closing the scene
 * finishes the departure ({@link NetworkGame#finish()}) and closes the room.
 */
public final class NetworkGameScene extends SessionScene {
    private static final int WHISPER_ARGUMENTS = 2;
    private static final @NotNull String WORD_SEPARATOR = " ";
    private static final @NotNull String NAME_SEPARATOR = ": ";

    private static final int OPAQUE_ALPHA = 0xFF;

    private static final @NotNull Logger LOGGER = Logger.of(NetworkGameScene.class);

    static @NotNull PlayerSlot findSlot(@NotNull GameSetup setup, @NotNull Player player) {
        for (PlayerSlot slot : setup.getPlayers()) {
            if (slot.getSlotIndex() == player.getIndex()) {
                return slot;
            }
        }

        throw Exceptions.newIllegalStateException("The setup has no slot of the player {0}.", player);
    }


    private final @NotNull RoomSession<?> room;
    private final @NotNull NetworkGame<?> network;

    private final @NotNull Game game;
    private final @NotNull GameSession session;
    private final @NotNull SimulationPacer pacer;

    private @Nullable GameChat chat;

    /**
     * Creates a {@link NetworkGameScene} instance of a room whose game this machine created ({@link NetworkGame#isStarted()}); the game's first
     * tick runs once the scene opened on every machine. The scene owns the room from here on and closes it, also when its open fails.
     *
     * @param standard the shared services of the default scenes
     * @param room     the room of this machine, whose network game started
     * @throws IllegalStateException if this machine has not created the room's game
     */
    public NetworkGameScene(@NotNull StandardClient standard, @NotNull RoomSession<?> room) {
        super(standard);

        NetworkGame<?> started = room.getNetworkGame();
        Game startedGame = started.findGame();
        GameSession startedSession = started.findSession();
        SimulationPacer startedPacer = started.findPacer();

        if (startedGame == null || startedSession == null || startedPacer == null) {
            throw Exceptions.newIllegalStateException("The room's game has not started on this machine.");
        }

        this.room    = room;
        this.network = started;

        this.game    = startedGame;
        this.session = startedSession;
        this.pacer   = startedPacer;

        this.chat = null;

        this.setRecording(room.findRecording());
    }

    /**
     * @return the room of the game
     */
    public @NotNull RoomSession<?> getRoom() {
        return this.room;
    }

    /**
     * @return the game this machine created
     */
    public @NotNull Game getGame() {
        return this.game;
    }


    /**
     * Opens the scene and loads what it shows. A switcher calls it before the next {@link #update} each time it switches to the scene or covers a
     * scene with it, also when the scene is already open.
     * <p>
     * The first open creates the game's chat, opens the screen of the room's session ({@link #openSharedScreen}) with the command card of a
     * local player ({@link #showCommandCard}), names the waiting dialog's machines by their members' names, shows the game's description
     * ({@link StandardClient#describe}) as a message and reports that this machine is ready. A later open of an opened scene changes nothing. An
     * open that fails closes the scene ({@link #close()}) with the room before it throws.
     *
     * @param context the client's shared services
     */
    @Override
    public void open(@NotNull SceneClient context) {
        if (this.chat != null) {
            return;
        }

        try {
            GameChat created = this.room.createChat();

            this.openSharedScreen(this.session, this.pacer, null);

            if (this.session.findLocalPlayer() != null) {
                this.showCommandCard();
            }

            WaitingDialog waiting = this.getScreen().findWaitingDialog();

            if (waiting != null) {
                waiting.setPeerNames(created::findName);
            }

            this.addMessage(this.getStandard().describe(this.game.getSetup()));
            this.room.reportReady();

            this.chat = created;
        } catch (RuntimeException exception) {
            IgnoreException.execute(
                    this::close
            );

            throw exception;
        }
    }

    /**
     * Registers the scene's own slash commands. The default registers none.
     * <p>
     * Registers {@code /whisper}, which sends a chat line to the member of a name.
     *
     * @param commands the registry of the screen's commands
     */
    @Override
    protected void registerCommands(@NotNull ConsoleCommandRegistry commands) {
        ConsoleCommand whisper = ConsoleCommand.of("/whisper", "<name> <text>", "send a chat line to one player");

        whisper.describe("Sends a chat line only to the member of the name, in any case.")
               .otherwise("<name> <text>", "send the line", arguments -> this.whisper(whisper, arguments))
               .availability("in a network game.")
               .example("/whisper host gg");
        commands.register(whisper);
    }

    /**
     * Called with a line submitted in the console that is no slash command. The default shows it as a message.
     * <p>
     * Sends the line to every other machine and shows it as they read it.
     *
     * @param line the line
     */
    @Override
    protected void onLineSubmitted(@NotNull String line) {
        this.showChatLine(this.requireChat().send(line));
    }

    /**
     * Runs the session for the time since the last update.
     * <p>
     * Runs the ticks due once every machine is ready and until the game is over ({@link RoomSession#runDueTicks(long)}), shows the received chat
     * lines and, once the game is decided ({@link RoomSession#isDecided()}), shows its outcome. After a network failure the scene ends the
     * game with {@link SimulationEnd#ERROR_REASON} ({@link #endGame}) and leaves it.
     *
     * @param elapsedMillis the time since the last update in milliseconds
     */
    @Override
    protected void updateSession(long elapsedMillis) {
        GameChat shownChat = this.requireChat();
        boolean decided;

        try {
            this.room.runDueTicks(elapsedMillis);

            decided = this.room.isDecided();
        } catch (UncheckedIOException exception) {
            LOGGER.warning("NETWORK GAME FAILED: {0}", exception.getMessage());

            this.endGame(SimulationEnd.ofFailure(exception));
            this.leave();

            return;
        }

        for (RoomChatLine line = shownChat.receive(); line != null; line = shownChat.receive()) {
            this.showChatLine(line);
        }

        if (decided) {
            this.decide();
        }
    }

    /**
     * Called at each update once the session was left or ended, until the scene closes, for example to answer the other machines of a network
     * game until this machine's departure is complete. The default does nothing.
     * <p>
     * Answers the other machines until the departure is complete or its time passed.
     *
     * @param elapsedMillis the time since the last update in milliseconds
     */
    @Override
    protected void updateLeftSession(long elapsedMillis) {
        if (this.network.isFinished()) {
            return;
        }

        IgnoreException.execute(
                this.network::poll
        );
    }

    /**
     * @return the status line at the top right: the game time, and the wait for the other machines until every machine is ready
     */
    @Override
    protected @NotNull String describeStatus() {
        String time = GameTimeUtils.format(this.game.getClock().getGameTime(), this.game.getDefinition().getTickRate());

        return this.room.isEveryoneReady() ? time : time + "  " + this.getStandard().getTexts().get(AppText.STATUS_WAITING);
    }

    /**
     * Called once when the session is left or ended, after the replay is stored, for example to leave a network game. The default does nothing.
     * <p>
     * Leaves the network game.
     */
    @Override
    protected void onLeft() {
        this.network.leave();
    }

    /**
     * Stores the replay, ends the session and shows the outcome of the local player; an observer leaves to the main menu.
     */
    private void decide() {
        Player person = this.session.findLocalPlayer();

        if (person == null) {
            this.leave();

            return;
        }

        this.showOutcome(this.game, findSlot(this.game.getSetup(), person), this.storeReplay());
    }

    /**
     * Sends a chat line to the member whose name is the first argument.
     */
    private @NotNull String whisper(@NotNull ConsoleCommand command, @NotNull String @NotNull [] arguments) {
        if (arguments.length < WHISPER_ARGUMENTS) {
            return command.getUsageReply();
        }

        String name = arguments[0];
        RoomChatLine sent = this.requireChat().sendTo(name, String.join(WORD_SEPARATOR, Arrays.copyOfRange(arguments, 1, arguments.length)));

        if (sent == null) {
            return "No player is named " + name + ".";
        }

        return "To " + name + ": " + sent.getText();
    }

    /**
     * Shows a chat line as a message: the writer's name in the team colour of its player, the name of an observer in the colour of the messages.
     */
    private void showChatLine(@NotNull RoomChatLine line) {
        NetworkSession current = this.network.findNetworkSession();
        Player writer = current == null ? null : current.getRoster().findPlayer(line.getPeer());
        StyledText.Builder message = new StyledText.Builder();

        if (writer != null) {
            message.append(line.getName(), this.getScreen().getView().getPlayerView(writer).getColor() << Byte.SIZE | OPAQUE_ALPHA);
        } else {
            message.append(line.getName());
        }

        this.addMessage(message.append(NAME_SEPARATOR).append(line.getText()).build());
    }

    private @NotNull GameChat requireChat() {
        GameChat current = this.chat;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The network game scene is not open.");
        }

        return current;
    }

    /**
     * Closes the scene and releases what it holds. A switcher closes a scene it opened when the scene is left or the switcher closes, and the
     * retained scene only when the switcher closes, also if it never opened it. It closes no other scene it never opened.
     * <p>
     * Ends the profile's session and releases the game menu with its options, the notifications, the scroll speed binding, the screen and the
     * world, then finishes this machine's departure from the game, answering the other machines for {@value NetworkGame#DEPARTURE_MILLIS} ms at
     * most, and closes the room, which closes the game's session.
     */
    @Override
    public void close() {
        super.close();

        IgnoreException.execute(
                this.network::finish,
                this.room::close
        );
    }
}
