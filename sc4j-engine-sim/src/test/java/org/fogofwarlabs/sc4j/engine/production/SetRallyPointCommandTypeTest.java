package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.content.definition.MotionProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.movement.StandardMovementSystem;
import org.fogofwarlabs.sc4j.engine.order.StandardOrderSystem;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests the engine rally point command: its payload reads back into an equal command, it sets the rally point of the issuing player's
 * producer only, and a rally point on a unit follows the unit and keeps its last point when the unit leaves the game.
 */
final class SetRallyPointCommandTypeTest {
    private static final int RALLY_ID = 4;
    private static final int RALLY_X = 100;
    private static final int RALLY_Y = 220;
    private static final int UNIT_LIMIT = 4;

    private final @NotNull MotionProfile walker;
    private final @NotNull OrderType move;
    private final @NotNull UnitType barracks;

    private final @NotNull SetRallyPointCommandType rally;

    SetRallyPointCommandTypeTest() {
        this.walker   = new MotionProfile(ContentId.of("test", "walker"));
        this.move     = new OrderType(ContentId.of("test", "move"));
        this.barracks = new UnitType(ContentId.of("test", "barracks"));

        this.rally = new SetRallyPointCommandType(RALLY_ID);
    }

    @Test
    void read_should_return_the_command_that_write_encoded() throws IOException {
        Game game = this.createGame();
        Unit producer = this.createProducer(game);
        SetRallyPointCommand command = this.rally.create(game, producer, RALLY_X, RALLY_Y);
        CommandOutput output = new CommandOutput();

        this.rally.write(command, output);

        SetRallyPointCommand read = this.rally.read(new CommandInput(output.toByteArray()));

        Assertions.assertEquals(SetRallyPointCommandType.PAYLOAD_LENGTH, output.toByteArray().length);
        Assertions.assertEquals(RALLY_ID, this.rally.getId());
        Assertions.assertEquals(command.getProducer(), read.getProducer());
        Assertions.assertEquals(RALLY_X, read.getX());
        Assertions.assertEquals(RALLY_Y, read.getY());
        Assertions.assertThrows(IllegalArgumentException.class, () -> new SetRallyPointCommandType(-1));
    }

    @Test
    void a_rally_point_on_a_unit_follows_the_unit_and_keeps_its_last_point_when_the_unit_leaves() throws IOException {
        Game game = this.createGame();
        RallyPoints rallyPoints = game.getSystem(RallyPoints.KEY);
        Unit producer = this.createProducer(game);
        Unit target = SkirmishScenario.spawnUnit(game, game.getPlayer(1), this.barracks, RALLY_X, RALLY_Y);
        MutablePoint point = new MutablePoint();

        Assertions.assertNotNull(target);

        SetRallyPointCommand command = this.rally.create(game, producer, target);
        CommandOutput output = new CommandOutput();

        this.rally.write(command, output);

        SetRallyPointCommand read = this.rally.read(new CommandInput(output.toByteArray()));

        Assertions.assertEquals(command.findTarget(), read.findTarget());
        Assertions.assertNull(this.rally.create(game, producer, RALLY_X, RALLY_Y).findTarget());

        this.rally.execute(game, game.getPlayer(0), read);

        Assertions.assertSame(target, rallyPoints.findRallyTarget(producer));
        Assertions.assertTrue(rallyPoints.getRallyPoint(producer, point));
        Assertions.assertEquals(target.getPositionX(), point.getX());
        Assertions.assertEquals(target.getPositionY(), point.getY());

        int lastX = target.getPositionX();
        int lastY = target.getPositionY();

        game.getUnitLifecycle().remove(target, RemovalCause.REMOVED);

        Assertions.assertNull(rallyPoints.findRallyTarget(producer), "a target that left the game is no target");
        Assertions.assertTrue(rallyPoints.getRallyPoint(producer, point));
        Assertions.assertEquals(lastX, point.getX());
        Assertions.assertEquals(lastY, point.getY());

        this.rally.execute(game, game.getPlayer(0), read);

        Assertions.assertNull(rallyPoints.findRallyTarget(producer), "a command whose target left sets the point");
        Assertions.assertTrue(rallyPoints.getRallyPoint(producer, point));
        Assertions.assertEquals(lastX, point.getX());

        PlayerActions actions = game.getPlayerActions();

        Assertions.assertEquals(ActionVerdict.NOT_OWNED, actions.setRallyTarget(actions.getRequest(game.getPlayer(1)), producer, producer));
        Assertions.assertEquals(ActionVerdict.ALLOWED, actions.setRallyTarget(actions.getRequest(game.getPlayer(0)), producer, producer));
        Assertions.assertSame(producer, rallyPoints.findRallyTarget(producer));

        rallyPoints.clearRallyPoint(producer);

        Assertions.assertNull(rallyPoints.findRallyTarget(producer));
        Assertions.assertFalse(rallyPoints.getRallyPoint(producer, point));
    }

    @Test
    void execute_should_set_the_rally_point_of_the_issuing_players_producer_only() {
        Game game = this.createGame();
        RallyPoints rallyPoints = game.getSystem(RallyPoints.KEY);
        Unit producer = this.createProducer(game);
        MutablePoint point = new MutablePoint();

        this.rally.execute(game, game.getPlayer(1), this.rally.create(game, producer, RALLY_X, RALLY_Y));

        Assertions.assertFalse(rallyPoints.getRallyPoint(producer, point));

        this.rally.execute(game, game.getPlayer(0), this.rally.create(game, producer, RALLY_X, RALLY_Y));

        Assertions.assertTrue(rallyPoints.getRallyPoint(producer, point));
        Assertions.assertEquals(RALLY_X, point.getX());
        Assertions.assertEquals(RALLY_Y, point.getY());
    }

    private @NotNull Unit createProducer(@NotNull Game game) {
        Unit unit = SkirmishScenario.spawnUnit(game, game.getPlayer(0), this.barracks, 20, 20);

        Assertions.assertNotNull(unit);

        return unit;
    }

    private @NotNull Game createGame() {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, UNIT_LIMIT)
                .useSystem(MovementSystem.KEY, context -> new StandardMovementSystem(SkirmishScenario.MOTION_MODEL))
                .useSystem(RallyPoints.KEY, context -> new StandardRallyPoints(this.move));

        builder.getContent().register(this.walker, new TypeDefinition.Builder<>(MotionProfile.KIND).set(MotionProperties.TOP_SPEED, 512).build());
        builder.getContent().register(this.move);
        builder.getContent().register(this.barracks, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.MOTION_PROFILE, this.walker)
                                                                                                .set(UnitProperties.HIT_POINTS, 10)
                                                                                                .add(UnitProperties.TAGS, UnitTag.STRUCTURE)
                                                                                                .build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", new byte[0])).addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                                                                                       .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, 1, 1, null))
                                                                                       .build();

        return Game.create(builder.build(), setup);
    }
}
