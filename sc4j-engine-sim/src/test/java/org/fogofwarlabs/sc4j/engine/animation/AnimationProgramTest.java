package org.fogofwarlabs.sc4j.engine.animation;

import org.fogofwarlabs.sc4j.engine.animation.instruction.Call;
import org.fogofwarlabs.sc4j.engine.animation.instruction.End;
import org.fogofwarlabs.sc4j.engine.animation.instruction.Jump;
import org.fogofwarlabs.sc4j.engine.animation.instruction.ShowFrame;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests the checks of the animation model: resolved labels, branch targets and successor tables of a program, the entries of a set with the
 * sheets of its clips, the kinds, with the engine kinds first, and references of a library.
 */
final class AnimationProgramTest {
    private static final @NotNull AnimationKind IDLE = new AnimationKind(ContentId.of("test", "idle"));
    private static final @NotNull AnimationKind WALK = new AnimationKind(ContentId.of("test", "walk"));
    private static final int ENGINE_KIND_COUNT = AnimationKind.getEngineKinds().size();
    private static final int WALK_FACINGS = 8;

    @Test
    void program_resolves_labels_and_keeps_branch_targets_inside() {
        AnimationProgram program = new AnimationProgram(ContentId.of("test", "unit"),
                                                        List.of(new ShowFrame(0), new Jump(0), new ShowFrame(1), new Call(0)),
                                                        List.of(new AnimationLabel("idle", 0), new AnimationLabel("walk", 2)));
        AnimationLabel walk = program.findLabel("walk");

        Assertions.assertNotNull(walk);
        Assertions.assertEquals(2, walk.getPosition());
        Assertions.assertNull(program.findLabel("death"));
        Assertions.assertEquals(4, program.getLength());
        Assertions.assertTrue(program.contains(3));
        Assertions.assertFalse(program.contains(4));
    }

    @Test
    void program_rejects_targets_and_labels_outside_and_duplicate_labels() {
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new AnimationProgram(ContentId.of("test", "jump"), List.of(new Jump(1)), List.of()));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new AnimationProgram(ContentId.of("test", "call"), List.of(End.INSTANCE, new Call(2)), List.of()));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new AnimationProgram(ContentId.of("test", "label"), List.of(End.INSTANCE),
                                                           List.of(new AnimationLabel("late", 1))));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new AnimationProgram(ContentId.of("test", "twice"), List.of(End.INSTANCE, End.INSTANCE),
                                                           List.of(new AnimationLabel("a", 0), new AnimationLabel("a", 1))));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new AnimationProgram(ContentId.of("test", "empty"), List.of(), List.of()));
    }

    @Test
    void get_next_position_should_follow_the_successor_table_or_the_following_position() {
        List<AnimationInstruction> instructions = List.of(new ShowFrame(0), new ShowFrame(1), End.INSTANCE);
        AnimationProgram table = new AnimationProgram(ContentId.of("test", "native"), instructions, List.of(), new int[]{2, 3, 3});
        AnimationProgram plain = new AnimationProgram(ContentId.of("test", "plain"), instructions, List.of());

        Assertions.assertTrue(table.hasSuccessorTable());
        Assertions.assertEquals(2, table.getNextPosition(0));
        Assertions.assertEquals(3, table.getNextPosition(1));
        Assertions.assertFalse(plain.hasSuccessorTable());
        Assertions.assertEquals(1, plain.getNextPosition(0));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> plain.getNextPosition(3));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new AnimationProgram(ContentId.of("test", "short"), instructions, List.of(), new int[]{1, 2}));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new AnimationProgram(ContentId.of("test", "outside"), instructions, List.of(), new int[]{1, 4, 3}));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new AnimationProgram(ContentId.of("test", "negative"), instructions, List.of(), new int[]{-1, 2, 3}));
    }

    @Test
    void set_maps_kinds_to_program_entries() {
        AnimationProgram program = new AnimationProgram(ContentId.of("test", "unit"),
                                                        List.of(new ShowFrame(0), End.INSTANCE, new ShowFrame(1), End.INSTANCE),
                                                        List.of());
        AnimationSet set = new AnimationSet.Builder(ContentId.of("test", "unit")).setAnimation(WALK, program, 2).build();

        Assertions.assertSame(program, set.findProgram(WALK));
        Assertions.assertEquals(2, set.getStartPosition(WALK));
        Assertions.assertNull(set.findProgram(IDLE));
        Assertions.assertEquals(AnimationSet.NO_START_POSITION, set.getStartPosition(IDLE));
        Assertions.assertFalse(set.contains(new AnimationKind(ContentId.of("test", "walk"))));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new AnimationSet.Builder(ContentId.of("test", "late")).setAnimation(IDLE, program, 4));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new AnimationSet.Builder(ContentId.of("test", "twice")).setAnimation(IDLE, program, 0)
                                                                                             .setAnimation(IDLE, program, 2));
    }

    @Test
    void set_keeps_the_sheet_and_facings_of_each_clip() {
        AnimationProgram program = new AnimationProgram(ContentId.of("test", "unit"),
                                                        List.of(new ShowFrame(0), End.INSTANCE, new ShowFrame(1), End.INSTANCE),
                                                        List.of());
        ResourceKey walkSheet = ResourceKey.of("unit-walk");
        AnimationSet set = new AnimationSet.Builder(ContentId.of("test", "unit")).setAnimation(IDLE, program, 0)
                                                                                 .setAnimation(WALK, program, 2, walkSheet, WALK_FACINGS)
                                                                                 .build();
        AnimationClip idle = set.findClip(IDLE);
        AnimationClip walk = set.findClip(WALK);

        Assertions.assertNotNull(idle);
        Assertions.assertNotNull(walk);
        Assertions.assertSame(walk, set.getClip(1));
        Assertions.assertNull(idle.findSheet());
        Assertions.assertEquals(0, idle.getFacings());
        Assertions.assertSame(program, walk.getProgram());
        Assertions.assertEquals(2, walk.getStartPosition());
        Assertions.assertEquals(walkSheet, walk.findSheet());
        Assertions.assertEquals(WALK_FACINGS, walk.getFacings());
        Assertions.assertNull(set.findClip(new AnimationKind(ContentId.of("test", "death"))));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new AnimationSet.Builder(ContentId.of("test", "flat")).setAnimation(IDLE, program, 0, walkSheet, 0));
    }

    @Test
    void library_owns_the_indices_and_rejects_duplicates_and_foreign_references() {
        AnimationProgram program = new AnimationProgram(ContentId.of("test", "unit"), List.of(End.INSTANCE), List.of());
        AnimationProgram foreign = new AnimationProgram(ContentId.of("test", "foreign"), List.of(End.INSTANCE), List.of());
        AnimationSet set = new AnimationSet.Builder(ContentId.of("test", "unit")).setAnimation(IDLE, program, 0).build();
        AnimationLibrary library = new AnimationLibrary(List.of(IDLE, WALK), List.of(program), List.of(set));

        AnimationLibrary reordered = new AnimationLibrary(List.of(WALK, IDLE), List.of(program), List.of(set));
        AnimationLibrary engineNamed = new AnimationLibrary(List.of(AnimationKind.IDLE, WALK), List.of(), List.of());

        Assertions.assertSame(WALK, library.getKinds().find(ContentId.of("test", "walk")));
        Assertions.assertSame(set, library.getSets().find(ContentId.of("test", "unit")));
        Assertions.assertEquals(AnimationKind.getEngineKinds(), AnimationLibrary.EMPTY.getKinds().getTypes());
        Assertions.assertEquals(AnimationKind.getEngineKinds(), library.getKinds().getTypes().subList(0, ENGINE_KIND_COUNT));
        Assertions.assertEquals(ENGINE_KIND_COUNT + 1, library.getKinds().indexOf(WALK));
        Assertions.assertEquals(ENGINE_KIND_COUNT, reordered.getKinds().indexOf(WALK));
        Assertions.assertEquals(ENGINE_KIND_COUNT, engineNamed.getKinds().indexOf(WALK));
        Assertions.assertEquals(0, library.getPrograms().indexOf(program));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new AnimationLibrary(List.of(WALK), List.of(program), List.of(set)));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new AnimationLibrary(List.of(IDLE, IDLE), List.of(program), List.of()));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new AnimationLibrary(List.of(IDLE, WALK), List.of(foreign), List.of(set)));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new AnimationLibrary(List.of(new AnimationKind(ContentId.of("test", "idle"))),
                                                           List.of(program), List.of(set)));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new AnimationLibrary(List.of(IDLE, new AnimationKind(ContentId.of("test", "idle"))),
                                                           List.of(program), List.of()));
    }
}
