package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.content.definition.MotionProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.movement.StandardMovementSystem;
import org.fogofwarlabs.sc4j.engine.order.StandardOrderSystem;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests the engine training command: its payload reads back into an equal command, and it queues the type at the issuing player's producer
 * only and ignores an unknown unit type.
 */
final class TrainUnitCommandTypeTest {
    private static final int TRAIN_ID = 1;

    private final @NotNull MotionProfile walker;
    private final @NotNull UnitType soldier;
    private final @NotNull UnitType barracks;

    private final @NotNull TrainUnitCommandType train;

    TrainUnitCommandTypeTest() {
        this.walker   = new MotionProfile(ContentId.of("test", "walker"));
        this.soldier  = new UnitType(ContentId.of("test", "soldier"));
        this.barracks = new UnitType(ContentId.of("test", "barracks"));

        this.train = new TrainUnitCommandType(TRAIN_ID);
    }

    @Test
    void read_should_return_the_command_that_write_encoded() throws IOException {
        Game game = this.createGame();
        Unit producer = this.createUnit(game, 0, this.barracks);
        TrainUnitCommand training = this.train.create(game, producer, this.soldier);
        CommandOutput output = new CommandOutput();

        this.train.write(training, output);

        TrainUnitCommand read = this.train.read(new CommandInput(output.toByteArray()));

        Assertions.assertEquals(TrainUnitCommandType.PAYLOAD_LENGTH, output.toByteArray().length);
        Assertions.assertEquals(TRAIN_ID, this.train.getId());
        Assertions.assertEquals(training.getProducer(), read.getProducer());
        Assertions.assertEquals(game.getContent().getTable(UnitType.KIND).indexOf(this.soldier), read.getUnitTypeIndex());
    }

    @Test
    void execute_should_queue_only_at_producers_of_the_issuing_player() {
        Game game = this.createGame();
        Unit producer = this.createUnit(game, 0, this.barracks);

        this.train.execute(game, game.getPlayer(1), this.train.create(game, producer, this.soldier));

        Assertions.assertEquals(0, game.getSystem(ProductionSystem.KEY).getQueueLength(producer));

        this.train.execute(game, game.getPlayer(0), this.train.create(game, producer, this.soldier));

        Assertions.assertEquals(1, game.getSystem(ProductionSystem.KEY).getQueueLength(producer));
        Assertions.assertSame(this.soldier, game.getSystem(ProductionSystem.KEY).getQueuedType(producer, 0));

        this.train.execute(game, game.getPlayer(0), new TrainUnitCommand(game.getPool(Unit.KIND).createRef(producer), 99));

        Assertions.assertEquals(1, game.getSystem(ProductionSystem.KEY).getQueueLength(producer));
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
                .useSystem(ProductionSystem.KEY, context -> new StandardProductionSystem.Builder(SkirmishScenario.QUEUE_CAPACITY).build());

        builder.getContent().register(this.walker, new TypeDefinition.Builder<>(MotionProfile.KIND).set(MotionProperties.TOP_SPEED, 512).build());
        builder.getContent().register(this.soldier, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.MOTION_PROFILE, this.walker)
                                                                                               .set(UnitProperties.HIT_POINTS, 10)
                                                                                               .build());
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
