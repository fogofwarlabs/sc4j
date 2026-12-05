package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.content.definition.MotionProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.movement.StandardMovementSystem;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.StandardProductionSystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.function.Function;

/**
 * Tests the engine order command: its payload reads back into an equal command with the target's operand, executing it issues or queues the
 * order of the issuing player's unit with a request of the command and the operand, commands for another player's unit, a freed unit, an
 * unknown order type or an unknown operand do nothing, and a command for an order type the content lacks is not created.
 */
final class IssueOrderCommandTypeTest {
    private static final int COMMAND_ID = 3;
    private static final int FLAGS_OFFSET = 10;
    private static final int UNKNOWN_FLAG = 4;
    private static final int OPERAND_INDEX_OFFSET = 29;
    private static final int UNKNOWN_KIND_INDEX = 999;

    /**
     * Records the request and the operand of the last order it checks, and allows every order.
     */
    private static final class RecordingValidator implements OrderValidator {
        private @Nullable ActionRequest request;
        private @Nullable ContentType operand;

        private RecordingValidator() {
            this.request = null;
            this.operand = null;
        }

        @Override
        public @NotNull ActionVerdict check(@NotNull ActionRequest request, @NotNull Unit unit, @NotNull OrderType orderType,
                                            @NotNull OrderTarget target, boolean queued) {
            this.request = request;
            this.operand = target.getOperand();

            return ActionVerdict.ALLOWED;
        }
    }

    private final @NotNull MotionProfile walker;
    private final @NotNull OrderType move;
    private final @NotNull UnitType soldier;

    private final @NotNull IssueOrderCommandType commands;

    IssueOrderCommandTypeTest() {
        this.walker  = new MotionProfile(ContentId.of("test", "walker"));
        this.move    = new OrderType(ContentId.of("test", "move"));
        this.soldier = new UnitType(ContentId.of("test", "soldier"));

        this.commands = new IssueOrderCommandType(COMMAND_ID);
    }

    @Test
    void read_should_return_the_command_that_write_encoded() throws IOException {
        Game game = this.createGame();
        Unit unit = this.createUnit(game, 0);
        Unit target = this.createUnit(game, 1);
        ContentDefinition definition = game.getContent().getDefinition();
        IssueOrderCommand command = this.commands.create(game, unit, this.move, OrderTarget.of(-5, 700, target, this.soldier), true);
        CommandOutput output = new CommandOutput();

        this.commands.write(command, output);

        byte[] payload = output.toByteArray();
        IssueOrderCommand read = this.commands.read(new CommandInput(payload));

        Assertions.assertEquals(IssueOrderCommandType.PAYLOAD_LENGTH, payload.length);
        Assertions.assertEquals(COMMAND_ID, this.commands.getId());
        Assertions.assertEquals(command.getUnit(), read.getUnit());
        Assertions.assertEquals(game.getContent().getTable(OrderType.KIND).indexOf(this.move), read.getOrderTypeIndex());
        Assertions.assertTrue(read.hasTargetPoint());
        Assertions.assertEquals(-5, read.getTargetX());
        Assertions.assertEquals(700, read.getTargetY());
        Assertions.assertEquals(game.getPool(Unit.KIND).createRef(target), read.getTargetUnit());
        Assertions.assertTrue(read.hasOperand());
        Assertions.assertEquals(definition.getKinds().indexOf(UnitType.KIND), read.getOperandKindIndex());
        Assertions.assertEquals(definition.getTypes(UnitType.KIND).indexOf(this.soldier), read.getOperandIndex());
        Assertions.assertTrue(read.isQueued());

        payload[FLAGS_OFFSET] = UNKNOWN_FLAG;

        Assertions.assertThrows(IOException.class, () -> this.commands.read(new CommandInput(payload)));
    }

    @Test
    void read_should_refuse_an_operand_index_without_operand() throws IOException {
        Game game = this.createGame();
        Unit unit = this.createUnit(game, 0);
        IssueOrderCommand command = this.commands.create(game, unit, this.move, OrderTarget.ofPoint(1, 2), false);
        CommandOutput output = new CommandOutput();

        this.commands.write(command, output);

        byte[] payload = output.toByteArray();
        IssueOrderCommand read = this.commands.read(new CommandInput(payload));

        Assertions.assertFalse(read.hasOperand());
        Assertions.assertEquals(TypeRegistry.NO_INDEX, read.getOperandKindIndex());

        payload[OPERAND_INDEX_OFFSET] = 1;

        Assertions.assertThrows(IOException.class, () -> this.commands.read(new CommandInput(payload)));
    }

    @Test
    void create_should_reject_an_order_type_the_game_content_does_not_register() {
        Game game = this.createGame();
        Unit unit = this.createUnit(game, 0);
        OrderType unknown = new OrderType(ContentId.of("test", "unknown"));

        Assertions.assertThrows(IllegalArgumentException.class, () -> this.commands.create(game, unit, unknown, OrderTarget.ofPoint(1, 2), false));
    }

    @Test
    void execute_should_ignore_a_negative_order_type_index() {
        Game game = this.createGame();
        Unit unit = this.createUnit(game, 0);
        IssueOrderCommand command = new IssueOrderCommand(game.getPool(Unit.KIND).createRef(unit), TypeRegistry.NO_INDEX, true, 0, 0, null,
                                                          TypeRegistry.NO_INDEX, 0, false);

        this.commands.execute(game, game.getPlayer(0), command);

        Assertions.assertNull(game.getSystem(OrderSystem.KEY).getOrderType(unit));
    }

    @Test
    void execute_should_give_the_order_with_its_operand_and_a_request_of_the_command() {
        RecordingValidator validator = new RecordingValidator();
        Game game = this.createGame(current -> validator);
        Unit unit = this.createUnit(game, 0);
        OrderTarget target = OrderTarget.of(30, 30, null, this.soldier);

        this.commands.execute(game, game.getPlayer(0), this.commands.create(game, unit, this.move, target, false));

        ActionRequest request = validator.request;

        Assertions.assertSame(this.soldier, validator.operand);
        Assertions.assertNotNull(request);
        Assertions.assertSame(game.getPlayer(0), request.getPlayer());
        Assertions.assertSame(this.commands, request.findCommand());
        Assertions.assertFalse(request.isPreview());
        Assertions.assertSame(this.move, game.getSystem(OrderSystem.KEY).getOrderType(unit));
    }

    @Test
    void execute_should_order_only_units_of_the_issuing_player() {
        Game game = this.createGame();
        MotionState motion = game.getSystem(MovementSystem.KEY).getMotionState();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        Unit unit = this.createUnit(game, 0);
        Unit other = this.createUnit(game, 1);

        this.commands.execute(game, game.getPlayer(1), this.commands.create(game, unit, this.move, OrderTarget.ofPoint(90, 90), false));

        Assertions.assertNull(orders.getOrderType(unit));

        this.commands.execute(game, game.getPlayer(0), this.commands.create(game, unit, this.move, OrderTarget.of(90, 90, other), false));

        Assertions.assertSame(this.move, orders.getOrderType(unit));
        Assertions.assertSame(other, orders.getOrderTargetUnit(unit));
        Assertions.assertEquals(90, motion.getMovementDestinationX(unit));

        this.commands.execute(game, game.getPlayer(0), this.commands.create(game, unit, this.move, OrderTarget.ofPoint(40, 40), true));

        Assertions.assertEquals(1, orders.getQueuedOrderCount(unit));

        IssueOrderCommand stale = this.commands.create(game, other, this.move, OrderTarget.ofPoint(10, 10), false);

        game.getUnitLifecycle().remove(other, RemovalCause.REMOVED);
        this.createUnit(game, 1);
        this.commands.execute(game, game.getPlayer(1), stale);
        this.commands.execute(game, game.getPlayer(0),
                              new IssueOrderCommand(game.getPool(Unit.KIND).createRef(unit), 99, true, 0, 0, null, TypeRegistry.NO_INDEX, 0, false));
        this.commands.execute(game, game.getPlayer(0),
                              new IssueOrderCommand(game.getPool(Unit.KIND).createRef(unit), 0, true, 0, 0, null, UNKNOWN_KIND_INDEX, 0, false));

        Assertions.assertSame(this.move, orders.getOrderType(unit));
        Assertions.assertEquals(90, orders.getOrderTargetX(unit));
    }

    private @NotNull Unit createUnit(@NotNull Game game, int playerIndex) {
        Unit unit = SkirmishScenario.spawnUnit(game, game.getPlayer(playerIndex), this.soldier, 20, 20);

        Assertions.assertNotNull(unit);

        return unit;
    }

    private @NotNull Game createGame() {
        return this.createGame(StandardOrderValidator::new);
    }

    private @NotNull Game createGame(@NotNull Function<@NotNull Game, @NotNull OrderValidator> validators) {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, 4)
                .setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, 4)
                .useSystem(MovementSystem.KEY, context -> new StandardMovementSystem(SkirmishScenario.MOTION_MODEL))
                .useSystem(ProductionSystem.KEY, context -> new StandardProductionSystem.Builder(SkirmishScenario.QUEUE_CAPACITY).build())
                .useSystem(OrderSystem.KEY,
                           context -> new StandardOrderSystem((game, behaviors) -> behaviors.register(this.move, new MoveBehavior(0)), validators));

        builder.getContent().register(this.move);
        builder.getContent().register(this.walker, new TypeDefinition.Builder<>(MotionProfile.KIND).set(MotionProperties.TOP_SPEED, 512).build());
        builder.getContent().register(this.soldier, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.MOTION_PROFILE, this.walker)
                                                                                               .set(UnitProperties.HIT_POINTS, 10)
                                                                                               .build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", new byte[0])).addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                                                                                       .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, 1, 1, null))
                                                                                       .build();

        return Game.create(builder.build(), setup);
    }
}
