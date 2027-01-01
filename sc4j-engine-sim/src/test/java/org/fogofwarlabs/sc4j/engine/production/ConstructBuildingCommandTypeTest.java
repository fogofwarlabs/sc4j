package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.combat.StandardCombatSystem;
import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.content.definition.MotionProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.movement.StandardMovementSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.order.StandardOrderSystem;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests the engine construction command: its payload round trip and the construction order for the issuing player's worker and building types
 * only.
 */
final class ConstructBuildingCommandTypeTest {
    private static final int CONSTRUCT_ID = 2;

    private final @NotNull MotionProfile walker;
    private final @NotNull OrderType build;

    private final @NotNull UnitType soldier;
    private final @NotNull UnitType barracks;

    private final @NotNull ConstructBuildingCommandType construct;

    ConstructBuildingCommandTypeTest() {
        this.walker = new MotionProfile(ContentId.of("test", "walker"));
        this.build  = new OrderType(ContentId.of("test", "build"));

        this.soldier  = new UnitType(ContentId.of("test", "soldier"));
        this.barracks = new UnitType(ContentId.of("test", "barracks"));

        this.construct = new ConstructBuildingCommandType(CONSTRUCT_ID);
    }

    @Test
    void read_should_return_the_command_that_write_encoded() throws IOException {
        Game game = this.createGame();
        Unit worker = this.createUnit(game, 0, this.soldier);
        ConstructBuildingCommand construction = this.construct.create(game, worker, this.barracks, -16, 640, true);
        CommandOutput output = new CommandOutput();

        this.construct.write(construction, output);

        ConstructBuildingCommand read = this.construct.read(new CommandInput(output.toByteArray()));

        Assertions.assertEquals(ConstructBuildingCommandType.PAYLOAD_LENGTH, output.toByteArray().length);
        Assertions.assertEquals(CONSTRUCT_ID, this.construct.getId());
        Assertions.assertEquals(construction.getWorker(), read.getWorker());
        Assertions.assertEquals(game.getContent().getTable(UnitType.KIND).indexOf(this.barracks), read.getBuildingTypeIndex());
        Assertions.assertEquals(-16, read.getSiteX());
        Assertions.assertEquals(640, read.getSiteY());
        Assertions.assertTrue(read.isQueued());
    }

    @Test
    void read_should_refuse_unknown_flags() {
        Game game = this.createGame();
        Unit worker = this.createUnit(game, 0, this.soldier);
        CommandOutput output = new CommandOutput();

        this.construct.write(this.construct.create(game, worker, this.barracks, 0, 0, false), output);

        byte[] payload = output.toByteArray();

        payload[payload.length - 1] = 2;

        Assertions.assertThrows(IOException.class, () -> this.construct.read(new CommandInput(payload)));
    }

    @Test
    void execute_should_refuse_another_players_worker_and_a_type_that_is_no_building() {
        Game game = this.createGame();
        ConstructionSystem construction = game.getSystem(ConstructionSystem.KEY);
        Unit worker = this.createUnit(game, 1, this.soldier);

        this.construct.execute(game, game.getPlayer(0), this.construct.create(game, worker, this.barracks, 100, 100, false));
        this.construct.execute(game, game.getPlayer(1), this.construct.create(game, worker, this.soldier, 100, 100, false));

        Assertions.assertNull(construction.findConstructionType(worker));

        this.construct.execute(game, game.getPlayer(1), this.construct.create(game, worker, this.barracks, 100, 100, false));

        Assertions.assertSame(this.barracks, construction.findConstructionType(worker));
        Assertions.assertSame(this.build, game.getSystem(OrderSystem.KEY).findOrderType(worker));
    }

    private @NotNull Unit createUnit(@NotNull Game game, int playerIndex, @NotNull UnitType type) {
        Unit unit = SkirmishScenario.spawnUnit(game, game.getPlayer(playerIndex), type, 20, 20);

        Assertions.assertNotNull(unit);

        return unit;
    }

    private @NotNull Game createGame() {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, 4)
                .setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, 4)
                .useSystem(MovementSystem.KEY, context -> new StandardMovementSystem(SkirmishScenario.MOTION_MODEL))
                .useSystem(CombatSystem.KEY, context -> new StandardCombatSystem())
                .useSystem(ConstructionSystem.KEY, context -> new StandardConstructionSystem.Builder().setBuildOrder(this.build).build())
                .useSystem(OrderSystem.KEY, context -> new StandardOrderSystem((orderGame, behaviors) -> {
                }));

        builder.getContent().register(this.walker, new TypeDefinition.Builder<>(MotionProfile.KIND).set(MotionProperties.TOP_SPEED, 512).build());
        builder.getContent().register(this.build);
        builder.getContent().register(this.soldier, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.MOTION_PROFILE, this.walker)
                                                                                               .set(UnitProperties.HIT_POINTS, 10)
                                                                                               .build());
        builder.getContent().register(this.barracks, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.MOTION_PROFILE, this.walker)
                                                                                                .set(UnitProperties.HIT_POINTS, 10)
                                                                                                .add(UnitProperties.TAGS, UnitTag.STRUCTURE)
                                                                                                .build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, Team.NONE, 1, null))
                .build();

        return Game.create(builder.build(), setup);
    }
}
