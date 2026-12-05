package org.fogofwarlabs.sc4j.engine.animation.instruction;

import org.fogofwarlabs.sc4j.engine.animation.AnimationInstruction;
import org.fogofwarlabs.sc4j.engine.animation.AnimationProgram;
import org.fogofwarlabs.sc4j.engine.animation.AnimationScenario;
import org.fogofwarlabs.sc4j.engine.animation.AnimationServices;
import org.fogofwarlabs.sc4j.engine.animation.system.AnimationRunner;
import org.fogofwarlabs.sc4j.engine.animation.system.VisualState;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.random.PcgRandom;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests that a call returns to the next position of the calling instruction, also in a program with a successor table.
 */
final class CallTest {
    private static final int CALL_STACK_CAPACITY = 1;
    private static final int INSTRUCTION_LIMIT = 100;
    private static final int SKIPPED_FRAME = 9;
    private static final int CALLED_FRAME = 1;
    private static final int RETURNED_FRAME = 2;

    @Test
    void execute_should_push_the_successor_position_when_the_program_has_a_successor_table() {
        List<AnimationInstruction> instructions = List.of(new Call(3), new ShowFrame(SKIPPED_FRAME), new ShowFrame(RETURNED_FRAME),
                                                          new ShowFrame(CALLED_FRAME), new Wait(1), Return.INSTANCE, new Wait(1), End.INSTANCE);
        AnimationProgram program = new AnimationProgram(ContentId.of("test", "native"), instructions, List.of(), new int[]{2, 6, 6, 4, 5, 6, 7, 8});
        AnimationServices services = new AnimationServices.Builder().build();
        AnimationScenario scenario = new AnimationScenario(program, services, CALL_STACK_CAPACITY);
        VisualState state = scenario.getState();
        Unit unit = scenario.spawnUnit(0, 0);
        AnimationRunner runner = new AnimationRunner(services, new PcgRandom(AnimationScenario.SEED, PcgRandom.DEFAULT_STREAM), INSTRUCTION_LIMIT);

        Assertions.assertTrue(runner.start(state, unit, scenario.getSet(), AnimationKind.IDLE));

        runner.update(state, unit);

        Assertions.assertEquals(CALLED_FRAME, state.getFrame(unit));
        Assertions.assertEquals(1, state.getCallDepth(unit));
        Assertions.assertEquals(2, state.getCallEntry(unit, 0));

        runner.update(state, unit);

        Assertions.assertEquals(RETURNED_FRAME, state.getFrame(unit));
        Assertions.assertEquals(0, state.getCallDepth(unit));
    }
}
