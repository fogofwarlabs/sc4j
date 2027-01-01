package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.client.input.KeyBindingTable;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.content.definition.MotionProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.movement.StandardMovementSystem;
import org.fogofwarlabs.sc4j.engine.order.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.StandardProductionSystem;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Checks that {@link OrderAction} submits one order command per selected unit at the target or the unit's own position, uses the point order type
 * on a position without a unit and checks an order by a preview of its command.
 */
final class OrderActionTest {
    private static final int COMMAND_ID = 3;
    private static final int CAPACITY = 4;
    private static final int TARGET_X = 90;
    private static final int TARGET_Y = 70;
    private static final int START_X = 20;
    private static final int START_Y = 24;

    private static final int POOL_CAPACITY = 4;
    private static final int TOP_SPEED = 512;
    private static final int HIT_POINTS = 10;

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

    private final @NotNull MotionProfile walker;
    private final @NotNull OrderType move;
    private final @NotNull OrderType attack;
    private final @NotNull OrderType attackMove;
    private final @NotNull UnitType soldier;

    private final @NotNull IssueOrderCommandType commands;

    OrderActionTest() {
        this.walker     = new MotionProfile(ContentId.of("test", "walker"));
        this.move       = new OrderType(ContentId.of("test", "move"));
        this.attack     = new OrderType(ContentId.of("test", "attack"));
        this.attackMove = new OrderType(ContentId.of("test", "attack-move"));
        this.soldier    = new UnitType(ContentId.of("test", "soldier"));

        this.commands = new IssueOrderCommandType(COMMAND_ID);
    }

    @Test
    void issue_should_order_every_selected_unit_of_the_player() {
        Game game = this.createGame();
        Unit first = this.createUnit(game);
        Unit second = this.createUnit(game);
        OrderedSelection selection = new OrderedSelection(CAPACITY);
        ExecutingSink sink = new ExecutingSink(game);
        CommandIssuer issuer = new StandardCommandIssuer(game.getPlayer(0), sink, selection, new KeyBindingTable<>(), (x, y) -> null);
        OrderAction moveAction = new OrderAction(game, this.commands, this.move, true);

        selection.select(first);
        selection.add(second);
        moveAction.issue(issuer, CommandTarget.at(TARGET_X, TARGET_Y), false);

        Assertions.assertEquals(2, sink.count);
        Assertions.assertSame(this.move, game.getSystem(OrderSystem.KEY).findOrderType(first));
        Assertions.assertSame(this.move, game.getSystem(OrderSystem.KEY).findOrderType(second));
        Assertions.assertEquals(TARGET_X, game.getSystem(OrderSystem.KEY).getOrderTargetX(second));
        Assertions.assertEquals(TARGET_Y, game.getSystem(OrderSystem.KEY).getOrderTargetY(second));
        Assertions.assertTrue(moveAction.isTargeted());
        Assertions.assertSame(this.move, moveAction.getOrderType());

        selection.select(first);
        new OrderAction(game, this.commands, this.move, false).issue(issuer, null, false);

        Assertions.assertEquals(first.getPositionX(), game.getSystem(OrderSystem.KEY).getOrderTargetX(first),
                                "an order without a target goes to the unit's position");
        Assertions.assertEquals(TARGET_X, game.getSystem(OrderSystem.KEY).getOrderTargetX(second));
    }

    @Test
    void issue_should_build_commands_that_name_the_units_and_target() {
        Game game = this.createGame();
        Unit unit = this.createUnit(game);
        Unit target = this.createUnit(game);
        OrderedSelection selection = new OrderedSelection(CAPACITY);
        IssueOrderCommand[] submitted = new IssueOrderCommand[1];
        CommandSink sink = new CommandSink() {
            @Override
            public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
                submitted[0] = (IssueOrderCommand) command;
            }
        };
        CommandIssuer issuer = new StandardCommandIssuer(game.getPlayer(0), sink, selection, new KeyBindingTable<>(), (x, y) -> null);

        selection.select(unit);
        new OrderAction(game, this.commands, this.move, true).issue(issuer, CommandTarget.of(target), true);

        Assertions.assertNotNull(submitted[0]);
        Assertions.assertEquals(game.getPool(Unit.KIND).createRef(unit), submitted[0].getUnit());
        Assertions.assertEquals(game.getPool(Unit.KIND).createRef(target), submitted[0].findTargetUnit());
        Assertions.assertEquals(target.getPositionX(), submitted[0].getTargetX());
        Assertions.assertTrue(submitted[0].isQueued());
    }

    @Test
    void issue_should_order_the_point_order_type_on_a_position_without_unit() {
        Game game = this.createGame();
        Unit unit = this.createUnit(game);
        Unit target = this.createUnit(game);
        OrderedSelection selection = new OrderedSelection(CAPACITY);
        ExecutingSink sink = new ExecutingSink(game);
        CommandIssuer issuer = new StandardCommandIssuer(game.getPlayer(0), sink, selection, new KeyBindingTable<>(), (x, y) -> null);
        OrderAction attackAction = new OrderAction(game, this.commands, this.attack, this.attackMove, true);

        selection.select(unit);
        attackAction.issue(issuer, CommandTarget.at(TARGET_X, TARGET_Y), false);

        Assertions.assertSame(this.attackMove, game.getSystem(OrderSystem.KEY).findOrderType(unit), "an attack on the ground is an attack-move");
        Assertions.assertEquals(TARGET_X, game.getSystem(OrderSystem.KEY).getOrderTargetX(unit));

        attackAction.issue(issuer, CommandTarget.of(target), false);

        Assertions.assertSame(this.attack, game.getSystem(OrderSystem.KEY).findOrderType(unit), "an attack on a unit attacks it");
        Assertions.assertSame(target, game.getSystem(OrderSystem.KEY).findOrderTargetUnit(unit));
        Assertions.assertSame(this.attackMove, attackAction.findPointOrderType());
    }

    @Test
    void issue_should_check_an_order_by_a_preview_of_its_command() {
        List<ActionRequest> requests = new ArrayList<>();
        Game game = this.createGame(current -> (request, unit, orderType, target, queued) -> {
            requests.add(request);

            return ActionVerdict.ALLOWED;
        });
        Unit unit = this.createUnit(game);
        OrderedSelection selection = new OrderedSelection(CAPACITY);
        ExecutingSink sink = new ExecutingSink(game);
        CommandIssuer issuer = new StandardCommandIssuer(game.getPlayer(0), sink, selection, new KeyBindingTable<>(), (x, y) -> null);

        selection.select(unit);
        new OrderAction(game, this.commands, this.move, true).issue(issuer, CommandTarget.at(TARGET_X, TARGET_Y), false);

        Assertions.assertEquals(2, requests.size());
        Assertions.assertTrue(requests.get(0).isPreview(), "the action checks first");
        Assertions.assertSame(this.commands, requests.get(0).findCommand());
        Assertions.assertFalse(requests.get(1).isPreview(), "the game executes the command");
        Assertions.assertSame(this.commands, requests.get(1).findCommand());
        Assertions.assertSame(game.getPlayer(0), requests.get(1).getPlayer());
    }

    private @NotNull Unit createUnit(@NotNull Game game) {
        Unit unit = SkirmishScenario.spawnUnit(game, game.getPlayer(0), this.soldier, START_X, START_Y);

        Assertions.assertNotNull(unit);

        return unit;
    }

    private @NotNull Game createGame() {
        return this.createGame(StandardOrderValidator::new);
    }

    private @NotNull Game createGame(@NotNull Function<@NotNull Game, @NotNull OrderValidator> validators) {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, POOL_CAPACITY)
                .setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, POOL_CAPACITY)
                .useSystem(MovementSystem.KEY, context -> new StandardMovementSystem(SkirmishScenario.MOTION_MODEL))
                .useSystem(ProductionSystem.KEY, context -> new StandardProductionSystem.Builder(SkirmishScenario.QUEUE_CAPACITY).build())
                .useSystem(OrderSystem.KEY,
                           context -> new StandardOrderSystem((game, behaviors) -> behaviors.register(this.move, new MoveBehavior(0)), validators));

        builder.getContent().register(this.move);
        builder.getContent().register(this.attack);
        builder.getContent().register(this.attackMove);
        builder.getContent().register(this.walker, new TypeDefinition.Builder<>(MotionProfile.KIND).set(MotionProperties.TOP_SPEED, TOP_SPEED)
                                                                                                   .build());
        builder.getContent().register(this.soldier, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.MOTION_PROFILE, this.walker)
                                                                                               .set(UnitProperties.HIT_POINTS, HIT_POINTS)
                                                                                               .build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .build();

        return Game.create(builder.build(), setup);
    }
}
