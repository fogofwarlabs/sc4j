package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.client.input.KeyBindingTable;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.MapPopulator;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.CancelProductionCommandType;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.QueueEntry;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Checks that {@link CancelAction} asks the game's rules with the preview of its command's request and submits a cancel only when they allow it.
 */
final class CancelActionTest {
    private static final int COMMAND_ID = 3;
    private static final int GROUP_SIZE = 4;
    private static final int MAP_TILES = 24;
    private static final int QUEUE_LENGTH = 2;
    private static final int KEEP_X = 8 * SkirmishScenario.TILE_SIZE;
    private static final int KEEP_Y = 8 * SkirmishScenario.TILE_SIZE;

    /**
     * Executes every submitted command at once and counts the commands.
     */
    private static final class ExecutingSink implements CommandSink {
        private final @NotNull Game game;

        private int count;

        private ExecutingSink(@NotNull Game game) {
            this.game = game;

            this.count = 0;
        }

        @Override
        public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
            type.execute(this.game, player, command);
            this.count++;
        }
    }

    /**
     * Reports a queue of {@value #QUEUE_LENGTH} entries at every producer, answers a cancel request with the verdict the test sets and records
     * each request and slot.
     */
    private static final class RuledCancels implements ProductionSystem, TickPhase {
        private final @NotNull UnitType queuedType;

        private final @NotNull List<@NotNull ActionRequest> requests;
        private final @NotNull List<@NotNull Integer> slots;

        private @NotNull ActionVerdict verdict;

        private RuledCancels(@NotNull UnitType queuedType) {
            this.queuedType = queuedType;

            this.requests = new ArrayList<>();
            this.slots    = new ArrayList<>();

            this.verdict = ActionVerdict.UNSUPPORTED;
        }

        private @NotNull List<@NotNull ActionRequest> getRequests() {
            return this.requests;
        }

        private @NotNull List<@NotNull Integer> getSlots() {
            return this.slots;
        }

        private void setVerdict(@NotNull ActionVerdict verdict) {
            this.verdict = verdict;
        }


        @Override
        public int getQueueCapacity(@NotNull Unit producer) {
            return QUEUE_LENGTH;
        }

        @Override
        public int getQueueLength(@NotNull Unit producer) {
            return QUEUE_LENGTH;
        }

        @Override
        public @NotNull List<@NotNull QueueEntry> getQueueEntries(@NotNull Unit producer) {
            List<QueueEntry> entries = new ArrayList<>();

            for (int slot = 0; slot < QUEUE_LENGTH; slot++) {
                entries.add(new RuledEntry(producer, slot, this.queuedType));
            }

            return entries;
        }

        @Override
        public boolean isQueueStarted(@NotNull Unit producer) {
            return false;
        }

        @Override
        public int getQueueRemainingTime(@NotNull Unit producer) {
            return 0;
        }

        @Override
        public void setQueueRemainingTime(@NotNull Unit producer, int time) {
        }

        @Override
        public int getQueueTotalTime(@NotNull Unit producer) {
            return 0;
        }

        @Override
        public boolean isWaitingForCapacity(@NotNull Unit producer) {
            return false;
        }

        @Override
        public @NotNull ResourceCost getCost(@NotNull UnitType type) {
            return ResourceCost.NONE;
        }

        @Override
        public @NotNull TypeAmounts<CapacityKind> getCapacityCost(@NotNull UnitType type) {
            return TypeAmounts.empty();
        }

        @Override
        public void attach(@NotNull Game game) {
        }

        @Override
        public boolean isOffered(@NotNull Unit producer, @NotNull UnitType type) {
            return false;
        }

        @Override
        public @NotNull ActionVerdict checkTraining(@NotNull Unit producer, @NotNull UnitType type) {
            return ActionVerdict.UNSUPPORTED;
        }

        @Override
        public @NotNull ActionVerdict checkWaiting(@NotNull Unit producer, @NotNull UnitType type) {
            return ActionVerdict.ALLOWED;
        }

        @Override
        public @NotNull ActionVerdict enqueue(@NotNull ActionRequest request, @NotNull Unit producer, @NotNull UnitType type,
                                              @NotNull OrderTarget target) {
            return ActionVerdict.UNSUPPORTED;
        }

        @Override
        public @NotNull ActionVerdict cancelTraining(@NotNull ActionRequest request, @NotNull QueueEntry entry) {
            this.requests.add(request);
            this.slots.add(entry.getSlot());

            return this.verdict;
        }

        @Override
        public void run(@NotNull Game game) {
        }
    }

    /**
     * Names one entry of the queue {@link RuledCancels} reports.
     */
    private static final class RuledEntry implements QueueEntry {
        private final @NotNull Unit producer;
        private final int slot;
        private final @NotNull UnitType type;

        private RuledEntry(@NotNull Unit producer, int slot, @NotNull UnitType type) {
            this.producer = producer;
            this.slot     = slot;
            this.type     = type;
        }

        @Override
        public @NotNull Unit getProducer() {
            return this.producer;
        }

        @Override
        public int getSlot() {
            return this.slot;
        }

        @Override
        public @NotNull UnitType getType() {
            return this.type;
        }

        @Override
        public @NotNull OrderTarget getTarget() {
            return OrderTarget.NONE;
        }
    }

    private final @NotNull SkirmishScenario scenario;

    CancelActionTest() {
        this.scenario = new SkirmishScenario();
    }

    @Test
    void can_cancel_should_answer_with_the_preview_of_the_request_of_the_cancel_command() {
        RuledCancels production = new RuledCancels(this.scenario.getKeeper());
        Game game = this.createGame(production);
        Player player = game.getPlayer(0);
        Unit keep = this.createKeep(game);
        CancelProductionCommandType commandType = new CancelProductionCommandType(COMMAND_ID);
        CancelAction action = new CancelAction(game, commandType, null);

        Assertions.assertFalse(action.canCancel(player, keep), "the game's rules refuse the cancel of a filled queue");

        production.setVerdict(ActionVerdict.ALLOWED);

        Assertions.assertTrue(action.canCancel(player, keep));
        Assertions.assertEquals(List.of(QUEUE_LENGTH - 1, QUEUE_LENGTH - 1), production.getSlots(), "the last entry is checked");

        for (ActionRequest request : production.getRequests()) {
            Assertions.assertSame(player, request.getPlayer());
            Assertions.assertSame(commandType, request.findCommand());
            Assertions.assertTrue(request.isPreview());
        }
    }

    @Test
    void issue_should_submit_the_cancel_of_the_last_entry_only_when_the_games_rules_allow_it() {
        RuledCancels production = new RuledCancels(this.scenario.getKeeper());
        Game game = this.createGame(production);
        Unit keep = this.createKeep(game);
        ExecutingSink sink = new ExecutingSink(game);
        CommandIssuer issuer = this.createIssuer(game, sink, keep);
        CancelAction action = new CancelAction(game, new CancelProductionCommandType(COMMAND_ID), null);

        Assertions.assertFalse(action.issue(issuer, null, false));
        Assertions.assertEquals(0, sink.count, "no command for a refused cancel");

        production.setVerdict(ActionVerdict.ALLOWED);

        Assertions.assertTrue(action.issue(issuer, null, false));
        Assertions.assertEquals(1, sink.count);
        Assertions.assertFalse(production.getRequests().getLast().isPreview(), "the command executes with its request");
        Assertions.assertEquals(QUEUE_LENGTH - 1, production.getSlots().getLast());
    }

    private @NotNull Unit createKeep(@NotNull Game game) {
        Unit keep = SkirmishScenario.spawnUnit(game, game.getPlayer(0), this.scenario.getKeep(), KEEP_X, KEEP_Y);

        Assertions.assertNotNull(keep);

        return keep;
    }

    private @NotNull CommandIssuer createIssuer(@NotNull Game game, @NotNull CommandSink sink, @NotNull Unit unit) {
        OrderedSelection selection = new OrderedSelection(GROUP_SIZE);

        selection.select(unit);

        return new StandardCommandIssuer(game.getPlayer(0), sink, selection, new KeyBindingTable<>(), (x, y) -> null);
    }

    private @NotNull Game createGame(@NotNull ProductionSystem production) {
        MapModel map = SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES);
        GameDefinition.Builder builder = this.scenario.createDefinition(map)
                                                      .setMapPopulator(MapPopulator.NONE)
                                                      .useSystem(ProductionSystem.KEY, context -> production);
        GameSetup setup = new GameSetup.Builder(new MapReference(map.getName(), 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, this.scenario.getWardens()))
                .build();

        return Game.create(builder.build(), setup);
    }
}
