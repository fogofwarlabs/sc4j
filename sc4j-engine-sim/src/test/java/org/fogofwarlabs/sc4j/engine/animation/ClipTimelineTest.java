package org.fogofwarlabs.sc4j.engine.animation;

import org.fogofwarlabs.sc4j.engine.animation.instruction.*;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests that a clip timeline reads one pass of a program: the frames with their start ticks, instructions without frame or tick passed over,
 * the end at a branch, and no pass without a wait.
 */
final class ClipTimelineTest {
    private static final int SWING_FRAME = 4;
    private static final int STRIKE_FRAME = 5;
    private static final int SWING_TICKS = 2;
    private static final int STRIKE_TICKS = 3;

    @Test
    void find_timeline_should_read_the_frames_of_one_pass_up_to_the_first_branch() {
        AnimationProgram program = new AnimationProgram(ContentId.of("test", "fighter"),
                                                        List.of(new ShowFrame(0), End.INSTANCE,
                                                                new ShowFrame(SWING_FRAME), new Wait(SWING_TICKS), new FireWeapon(0),
                                                                new ShowFrame(STRIKE_FRAME), new Wait(STRIKE_TICKS), new Jump(2)),
                                                        List.of());
        AnimationSet set = new AnimationSet.Builder(ContentId.of("test", "fighter")).setAnimation(AnimationKind.ATTACK, program, 2).build();
        AnimationClip attack = set.findClip(AnimationKind.ATTACK);

        Assertions.assertNotNull(attack);

        ClipTimeline timeline = attack.findTimeline();

        Assertions.assertNotNull(timeline);
        Assertions.assertEquals(2, timeline.getFrameCount());
        Assertions.assertEquals(SWING_FRAME, timeline.getFrame(0));
        Assertions.assertEquals(0, timeline.getStartTick(0));
        Assertions.assertEquals(STRIKE_FRAME, timeline.getFrame(1));
        Assertions.assertEquals(SWING_TICKS, timeline.getStartTick(1));
        Assertions.assertEquals(SWING_TICKS + STRIKE_TICKS, timeline.getLength());
        Assertions.assertEquals(SWING_FRAME, timeline.selectFrame(-1));
        Assertions.assertEquals(SWING_FRAME, timeline.selectFrame(SWING_TICKS - 1));
        Assertions.assertEquals(STRIKE_FRAME, timeline.selectFrame(SWING_TICKS));
        Assertions.assertEquals(STRIKE_FRAME, timeline.selectFrame(SWING_TICKS + STRIKE_TICKS));
        Assertions.assertNull(program.findTimeline(0));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> program.findTimeline(program.getLength()));
    }
}
