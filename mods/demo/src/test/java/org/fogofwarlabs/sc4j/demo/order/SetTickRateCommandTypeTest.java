package org.fogofwarlabs.sc4j.demo.order;

import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.rules.StandardCommands;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests the demo's tick rate command: its payload reads back into the same tick rate, a tick duration out of its range is refused when a
 * command is created or written and when a payload is read, and the demo's command stream holds it at the first mod id.
 */
final class SetTickRateCommandTypeTest {
    private static final int SLOW_MILLISECONDS = 100;

    @Test
    void read_should_return_the_tick_rate_that_write_encoded() throws IOException {
        SetTickRateCommandType type = new SetTickRateCommandType(DemoOrders.TICK_RATE_COMMAND_ID);
        CommandOutput output = new CommandOutput();

        type.write(type.create(SLOW_MILLISECONDS), output);

        Assertions.assertEquals(SetTickRateCommandType.PAYLOAD_LENGTH, output.getLength());
        Assertions.assertEquals(TickRate.ofMilliseconds(SLOW_MILLISECONDS), type.read(new CommandInput(output.toByteArray())));
        Assertions.assertEquals(TickRate.ofMilliseconds(SetTickRateCommandType.MAXIMUM_MILLISECONDS),
                                type.read(new CommandInput(new CommandOutput().writeShort(SetTickRateCommandType.MAXIMUM_MILLISECONDS)
                                                                              .toByteArray())));
        Assertions.assertEquals(StandardCommands.FIRST_MOD_ID, DemoOrders.TICK_RATE_COMMAND_ID);
    }

    @Test
    void a_tick_duration_out_of_its_range_is_refused() {
        SetTickRateCommandType type = new SetTickRateCommandType(DemoOrders.TICK_RATE_COMMAND_ID);
        byte[] zero = new CommandOutput().writeShort(0).toByteArray();
        byte[] tooLong = new CommandOutput().writeShort(SetTickRateCommandType.MAXIMUM_MILLISECONDS + 1).toByteArray();

        Assertions.assertThrows(IllegalArgumentException.class, () -> type.create(0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> type.create(SetTickRateCommandType.MAXIMUM_MILLISECONDS + 1));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> type.write(TickRate.ofMilliseconds(SetTickRateCommandType.MAXIMUM_MILLISECONDS + 1), new CommandOutput()));
        Assertions.assertThrows(IOException.class, () -> type.read(new CommandInput(zero)));
        Assertions.assertThrows(IOException.class, () -> type.read(new CommandInput(tooLong)));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new SetTickRateCommandType(-1));
    }
}
