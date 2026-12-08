package org.fogofwarlabs.sc4j.engine.computer;

import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Plays one computer player as a composition of four strategies: the engine default {@link ComputerController}. A mod registers the engine
 * computer player system with its factory ({@link #createFactory}), the settings of its orders and numbers and the interval of its decisions,
 * and may replace any strategy by one of its own.
 * {@snippet :
 * ComputerSettings settings = new ComputerSettings.Builder(gather, attackMove).build();
 * builder.useSystem(ComputerPlayerSystem.KEY, context -> new StandardComputerPlayerSystem(StandardComputerController.createFactory(settings), 8))
 *        .addTickPhase(ComputerPlayerSystem.KEY);
 *}
 * <p>
 * In every decision the controller refreshes its {@link ComputerContext} (the player's unit counts and base) and runs its strategies in this
 * order: economy ({@link EconomyStrategy}), buildings ({@link BuildStrategy}), research ({@link ResearchStrategy}) and army
 * ({@link ArmyStrategy}). The defaults are {@link StandardEconomyStrategy}, {@link StandardBuildStrategy}, {@link StandardResearchStrategy} and
 * {@link StandardArmyStrategy}. The strategies act through the game's player actions ({@link PlayerActions}), validated by the same rules as a
 * player's commands, and know what the player sees ({@link ComputerContext#isKnown}).
 * <p>
 * The state hash and the snapshot hold the strategies that are {@link StateHashContributor}s and {@link SnapshotContributor}s, in the order they
 * run. A strategy that cannot write its state in the game ({@link SnapshotContributor#canSnapshot()}) or mixes state into the hash without
 * writing it makes the controller unable to as well.
 * <p>
 * Determinism contract: the controller decides in every tick its system's schedule runs it in; its strategies visit units in pool order, draw
 * no random value and allocate nothing after they are created.
 */
public final class StandardComputerController implements ComputerController, StateHashContributor, SnapshotContributor {
    /**
     * Creates the factory of the controllers of a computer player system with the default strategies.
     *
     * @param settings the settings of every created controller
     * @return the created {@link ComputerControllerFactory} instance
     */
    public static @NotNull ComputerControllerFactory createFactory(@NotNull ComputerSettings settings) {
        return createFactory(settings, context -> new StandardEconomyStrategy(), context -> new StandardBuildStrategy(),
                             StandardResearchStrategy::new, context -> new StandardArmyStrategy(context.getSettings()));
    }

    /**
     * Creates the factory of the controllers of a computer player system with the given strategies; each controller gets its own strategies.
     *
     * @param settings the settings of every created controller
     * @param economy  creates the economy strategy of each controller
     * @param build    creates the build strategy of each controller
     * @param research creates the research strategy of each controller
     * @param army     creates the army strategy of each controller
     * @return the created {@link ComputerControllerFactory} instance
     */
    public static @NotNull ComputerControllerFactory createFactory(@NotNull ComputerSettings settings,
                                                                   @NotNull ComputerStrategyFactory<? extends EconomyStrategy> economy,
                                                                   @NotNull ComputerStrategyFactory<? extends BuildStrategy> build,
                                                                   @NotNull ComputerStrategyFactory<? extends ResearchStrategy> research,
                                                                   @NotNull ComputerStrategyFactory<? extends ArmyStrategy> army) {
        return (game, player) -> {
            ComputerContext context = new ComputerContext(game, player, settings);

            return new StandardComputerController(context, economy.create(context), build.create(context),
                                                  research.create(context), army.create(context));
        };
    }


    private final @NotNull ComputerContext context;

    private final @NotNull EconomyStrategy economy;
    private final @NotNull BuildStrategy build;
    private final @NotNull ResearchStrategy research;
    private final @NotNull ArmyStrategy army;
    private final @NotNull ComputerStrategy @NotNull [] strategies;

    /**
     * Creates a {@link StandardComputerController} instance over the context of its player and its strategies.
     *
     * @param context  what the computer player knows and acts through
     * @param economy  the economy strategy
     * @param build    the build strategy
     * @param research the research strategy
     * @param army     the army strategy
     */
    public StandardComputerController(@NotNull ComputerContext context, @NotNull EconomyStrategy economy, @NotNull BuildStrategy build,
                                      @NotNull ResearchStrategy research, @NotNull ArmyStrategy army) {
        this.context = context;

        this.economy    = economy;
        this.build      = build;
        this.research   = research;
        this.army       = army;
        this.strategies = new ComputerStrategy[]{economy, build, research, army};
    }

    /**
     * @return the player the controller plays
     */
    @Override
    public @NotNull Player getPlayer() {
        return this.context.getPlayer();
    }

    /**
     * @return what the computer player knows and acts through
     */
    public @NotNull ComputerContext getContext() {
        return this.context;
    }

    /**
     * @return the economy strategy
     */
    public @NotNull EconomyStrategy getEconomy() {
        return this.economy;
    }

    /**
     * @return the build strategy
     */
    public @NotNull BuildStrategy getBuild() {
        return this.build;
    }

    /**
     * @return the research strategy
     */
    public @NotNull ResearchStrategy getResearch() {
        return this.research;
    }

    /**
     * @return the army strategy
     */
    public @NotNull ArmyStrategy getArmy() {
        return this.army;
    }


    /**
     * Runs the decisions of this computer player at the point of the tick where its system's schedule reaches it: the player issues its
     * orders ({@link org.fogofwarlabs.sc4j.engine.order.OrderSystem}) and uses the other systems of the game.
     * <p>
     * Refreshes the context and runs the strategies in order, as the class description says.
     *
     * @param game the game
     */
    @Override
    public void update(@NotNull Game game) {
        this.context.refresh();

        for (ComputerStrategy strategy : this.strategies) {
            strategy.decide(this.context);
        }
    }

    /**
     * Mixes this part of the simulation state into the hash: every strategy that is a {@link StateHashContributor}, in the order they run.
     *
     * @param hash the hash being computed
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash) {
        for (ComputerStrategy strategy : this.strategies) {
            if (strategy instanceof StateHashContributor contributor) {
                contributor.contributeStateHash(hash);
            }
        }
    }

    /**
     * Tests whether this part can write and read its state in its game: every strategy that is a {@link SnapshotContributor} can, and every
     * strategy that is a {@link StateHashContributor} is a {@link SnapshotContributor} too.
     *
     * @return {@code true} if this part can write and read its state, {@code false} otherwise
     */
    @Override
    public boolean canSnapshot() {
        for (ComputerStrategy strategy : this.strategies) {
            if (!SnapshotContributor.isSnapshotReady(strategy)) {
                return false;
            }
        }

        return true;
    }

    /**
     * Writes this part of the simulation state: every strategy that is a {@link SnapshotContributor}, in the order they run.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        for (ComputerStrategy strategy : this.strategies) {
            if (strategy instanceof SnapshotContributor contributor) {
                contributor.writeSnapshot(writer);
            }
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part (another size, an unknown reference or a part one side lacks)
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        for (ComputerStrategy strategy : this.strategies) {
            if (strategy instanceof SnapshotContributor contributor) {
                contributor.readSnapshot(reader);
            }
        }
    }
}
