package org.fogofwarlabs.sc4j.engine.lifecycle;

import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests that the {@link UnitLifecycle} takes units off the map into containers and brings them back, refuses calls in the wrong state, announces
 * the changes, removes the contents of a removed container and keeps the containment in the state hash and the snapshot.
 */
final class UnitContainmentTest {
    private static final int UNIT_LIMIT = 6;
    private static final int CONTAINER_X = 40;
    private static final int CONTAINER_Y = 60;
    private static final int CARGO_X = 100;
    private static final int CARGO_Y = 120;
    private static final int EXIT_X = 44;
    private static final int EXIT_Y = 66;

    private static @NotNull String describe(@Nullable Unit unit) {
        return unit == null ? "none" : Integer.toString(unit.getIndex());
    }

    private static byte @NotNull [] write(@NotNull StateSnapshot snapshot) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        try (DataOutputStream output = new DataOutputStream(bytes)) {
            snapshot.write(output);
        }

        return bytes.toByteArray();
    }

    private final @NotNull UnitType soldier;

    private final @NotNull List<@NotNull String> calls;
    private final @NotNull List<@NotNull String> credits;

    private @Nullable Unit spared;

    UnitContainmentTest() {
        this.soldier = new UnitType(ContentId.of("test", "soldier"));

        this.calls   = new ArrayList<>();
        this.credits = new ArrayList<>();

        this.spared = null;
    }

    @Test
    void enterContainer_should_take_the_unit_off_the_map_into_the_container_and_announce_it() {
        Game game = this.createGame();
        Unit container = this.spawn(game, CONTAINER_X, CONTAINER_Y);
        Unit cargo = this.spawn(game, CARGO_X, CARGO_Y);

        game.getUnitLifecycle().enterContainer(cargo, container);

        Assertions.assertFalse(cargo.isInWorld());
        Assertions.assertTrue(cargo.isInGame());
        Assertions.assertSame(container, cargo.findContainer());
        Assertions.assertSame(container, cargo.findOutermostContainer());
        Assertions.assertEquals(CARGO_X, cargo.getPositionX());
        Assertions.assertEquals(CARGO_Y, cargo.getPositionY());
        Assertions.assertTrue(container.isInWorld());
        Assertions.assertEquals(List.of("entered " + cargo.getIndex() + " " + container.getIndex()), this.calls);
    }

    @Test
    void enterContainer_should_take_the_unit_off_the_map_without_container() {
        Game game = this.createGame();
        Unit unit = this.spawn(game, CARGO_X, CARGO_Y);

        game.getUnitLifecycle().enterContainer(unit, null);

        Assertions.assertFalse(unit.isInWorld());
        Assertions.assertNull(unit.findContainer());
        Assertions.assertNull(unit.findOutermostContainer());
        Assertions.assertEquals(List.of("entered " + unit.getIndex() + " none"), this.calls);
    }

    @Test
    void findOutermostContainer_should_walk_the_chain_of_containers() {
        Game game = this.createGame();
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit outer = this.spawn(game, CONTAINER_X, CONTAINER_Y);
        Unit inner = this.spawn(game, CARGO_X, CARGO_Y);
        Unit cargo = this.spawn(game, CARGO_X, CARGO_Y);

        lifecycle.enterContainer(cargo, inner);
        lifecycle.enterContainer(inner, outer);

        Assertions.assertSame(inner, cargo.findContainer());
        Assertions.assertSame(outer, cargo.findOutermostContainer());
        Assertions.assertSame(outer, inner.findOutermostContainer());
        Assertions.assertNull(outer.findOutermostContainer());
    }

    @Test
    void containment_should_refuse_calls_in_the_wrong_state() {
        Game game = this.createGame();
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit container = this.spawn(game, CONTAINER_X, CONTAINER_Y);
        Unit cargo = this.spawn(game, CARGO_X, CARGO_Y);
        Unit removed = this.spawn(game, CARGO_X, CARGO_Y);

        lifecycle.remove(removed, RemovalCause.REMOVED);

        Assertions.assertThrows(IllegalStateException.class, () -> lifecycle.exitContainer(cargo, EXIT_X, EXIT_Y));
        Assertions.assertThrows(IllegalStateException.class, () -> lifecycle.enterContainer(removed, container));
        Assertions.assertThrows(IllegalStateException.class, () -> lifecycle.enterContainer(cargo, removed));
        Assertions.assertThrows(IllegalArgumentException.class, () -> lifecycle.enterContainer(cargo, cargo));

        lifecycle.enterContainer(cargo, container);

        Assertions.assertThrows(IllegalStateException.class, () -> lifecycle.enterContainer(cargo, container));
        Assertions.assertThrows(IllegalArgumentException.class, () -> lifecycle.enterContainer(container, cargo));
        Assertions.assertSame(container, cargo.findContainer());
        Assertions.assertTrue(container.isInWorld());
    }

    @Test
    void exitContainer_should_put_the_unit_on_the_map_at_the_found_position_and_announce_it() {
        Game game = this.createGame();
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit container = this.spawn(game, CONTAINER_X, CONTAINER_Y);
        Unit cargo = this.spawn(game, CARGO_X, CARGO_Y);
        List<String> searches = new ArrayList<>();

        lifecycle.enterContainer(cargo, container);
        this.calls.clear();

        boolean exited = lifecycle.exitContainer(cargo, CONTAINER_X, CONTAINER_Y, (unit, x, y, position) -> {
            searches.add(describe(unit) + " " + x + " " + y);
            position.set(EXIT_X, EXIT_Y);

            return true;
        });

        Assertions.assertTrue(exited);
        Assertions.assertTrue(cargo.isInWorld());
        Assertions.assertNull(cargo.findContainer());
        Assertions.assertEquals(EXIT_X, cargo.getPositionX());
        Assertions.assertEquals(EXIT_Y, cargo.getPositionY());
        Assertions.assertEquals(List.of(cargo.getIndex() + " " + CONTAINER_X + " " + CONTAINER_Y), searches);
        Assertions.assertEquals(List.of("exited " + cargo.getIndex() + " " + container.getIndex()), this.calls);
    }

    @Test
    void exitContainer_should_keep_the_unit_inside_when_the_placement_finds_no_position() {
        Game game = this.createGame();
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit container = this.spawn(game, CONTAINER_X, CONTAINER_Y);
        Unit cargo = this.spawn(game, CARGO_X, CARGO_Y);

        lifecycle.enterContainer(cargo, container);
        this.calls.clear();

        Assertions.assertFalse(lifecycle.exitContainer(cargo, EXIT_X, EXIT_Y, (unit, x, y, position) -> false));
        Assertions.assertFalse(cargo.isInWorld());
        Assertions.assertSame(container, cargo.findContainer());
        Assertions.assertEquals(CARGO_X, cargo.getPositionX());
        Assertions.assertEquals(List.of(), this.calls);

        lifecycle.exitContainer(cargo, EXIT_X, EXIT_Y);

        Assertions.assertTrue(cargo.isInWorld());
        Assertions.assertEquals(EXIT_X, cargo.getPositionX());
        Assertions.assertEquals(EXIT_Y, cargo.getPositionY());
    }

    @Test
    void remove_should_remove_the_contents_of_a_container_with_the_same_cause() {
        Game game = this.createGame();
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit outer = this.spawn(game, CONTAINER_X, CONTAINER_Y);
        Unit inner = this.spawn(game, CARGO_X, CARGO_Y);
        Unit cargo = this.spawn(game, CARGO_X, CARGO_Y);
        Unit bystander = this.spawn(game, CARGO_X, CARGO_Y);

        lifecycle.enterContainer(cargo, inner);
        lifecycle.enterContainer(inner, outer);
        this.calls.clear();

        lifecycle.remove(outer, RemovalCause.DEATH);

        Assertions.assertEquals(List.of("removed " + outer.getIndex() + " death",
                                        "removed " + inner.getIndex() + " death",
                                        "removed " + cargo.getIndex() + " death"), this.calls);
        Assertions.assertFalse(outer.isInGame());
        Assertions.assertFalse(inner.isInGame());
        Assertions.assertFalse(cargo.isInGame());
        Assertions.assertTrue(bystander.isInGame());
        Assertions.assertTrue(bystander.isInWorld());
    }

    @Test
    void remove_should_give_the_contents_the_credit_of_the_container() {
        Game game = this.createGame();
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit container = this.spawn(game, CONTAINER_X, CONTAINER_Y);
        Unit cargo = this.spawn(game, CARGO_X, CARGO_Y);
        Unit attacker = this.spawn(game, EXIT_X, EXIT_Y);
        DamageCredit credit = new DamageCredit();

        lifecycle.enterContainer(cargo, container);
        credit.set(attacker, null, null);
        lifecycle.remove(container, RemovalCause.DEATH, credit);

        Assertions.assertEquals(List.of(container.getIndex() + " " + attacker.getIndex(), cargo.getIndex() + " " + attacker.getIndex()),
                                this.credits);
    }

    @Test
    void remove_should_keep_the_contents_when_the_removal_is_cancelled() {
        Game game = this.createGame();
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit container = this.spawn(game, CONTAINER_X, CONTAINER_Y);
        Unit cargo = this.spawn(game, CARGO_X, CARGO_Y);

        lifecycle.enterContainer(cargo, container);
        this.calls.clear();
        this.spared = container;
        lifecycle.remove(container, RemovalCause.DEATH);

        Assertions.assertEquals(List.of(), this.calls);
        Assertions.assertTrue(container.isInGame());
        Assertions.assertTrue(cargo.isInGame());
        Assertions.assertSame(container, cargo.findContainer());
    }

    @Test
    void remove_should_put_a_spared_content_on_the_map_at_its_outermost_container() {
        Game game = this.createGame();
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit outer = this.spawn(game, CONTAINER_X, CONTAINER_Y);
        Unit inner = this.spawn(game, CARGO_X, CARGO_Y);
        Unit cargo = this.spawn(game, CARGO_X, CARGO_Y);

        lifecycle.enterContainer(cargo, inner);
        lifecycle.enterContainer(inner, outer);
        this.calls.clear();
        this.spared = cargo;
        lifecycle.remove(inner, RemovalCause.DEATH);

        Assertions.assertEquals(List.of("removed " + inner.getIndex() + " death", "exited " + cargo.getIndex() + " " + inner.getIndex()),
                                this.calls);
        Assertions.assertTrue(cargo.isInGame());
        Assertions.assertTrue(cargo.isInWorld());
        Assertions.assertNull(cargo.findContainer());
        Assertions.assertEquals(CONTAINER_X, cargo.getPositionX());
        Assertions.assertEquals(CONTAINER_Y, cargo.getPositionY());
    }

    @Test
    void remove_should_take_a_contained_unit_out_of_its_container() {
        Game game = this.createGame();
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit container = this.spawn(game, CONTAINER_X, CONTAINER_Y);
        Unit cargo = this.spawn(game, CARGO_X, CARGO_Y);

        lifecycle.enterContainer(cargo, container);
        this.calls.clear();
        lifecycle.remove(cargo, RemovalCause.REMOVED);

        Assertions.assertTrue(container.isInGame());
        Assertions.assertTrue(container.isInWorld());
        Assertions.assertNull(cargo.findContainer());

        lifecycle.remove(container, RemovalCause.REMOVED);

        Assertions.assertEquals(List.of("removed " + cargo.getIndex() + " removed", "removed " + container.getIndex() + " removed"), this.calls);
        Assertions.assertEquals(0, game.getPool(Unit.KIND).getAllocatedCount());
    }

    @Test
    void state_hash_should_hold_the_containment_only_while_a_unit_is_off_the_map() {
        Game game = this.createGame();
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit container = this.spawn(game, CONTAINER_X, CONTAINER_Y);
        Unit cargo = this.spawn(game, CARGO_X, CARGO_Y);
        Unit other = this.spawn(game, EXIT_X, EXIT_Y);
        long onMap = game.computeStateHash();

        lifecycle.enterContainer(cargo, container);

        long inContainer = game.computeStateHash();

        lifecycle.exitContainer(cargo, CARGO_X, CARGO_Y);
        lifecycle.enterContainer(cargo, other);

        long inOther = game.computeStateHash();

        lifecycle.exitContainer(cargo, CARGO_X, CARGO_Y);

        Assertions.assertNotEquals(onMap, inContainer);
        Assertions.assertNotEquals(inContainer, inOther);
        Assertions.assertEquals(onMap, game.computeStateHash());
    }

    @Test
    void snapshot_should_restore_the_containment() throws IOException {
        Game game = this.createGame();
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit container = this.spawn(game, CONTAINER_X, CONTAINER_Y);
        Unit cargo = this.spawn(game, CARGO_X, CARGO_Y);
        Unit loose = this.spawn(game, EXIT_X, EXIT_Y);
        StateSnapshot onMap = StateSnapshot.capture(game);
        long onMapHash = game.computeStateHash();

        lifecycle.enterContainer(cargo, container);
        lifecycle.enterContainer(loose, null);

        StateSnapshot contained = StateSnapshot.capture(game);
        long containedHash = game.computeStateHash();

        lifecycle.exitContainer(cargo, CARGO_X, CARGO_Y);
        contained.restore(game);

        Assertions.assertEquals(containedHash, game.computeStateHash());
        Assertions.assertFalse(cargo.isInWorld());
        Assertions.assertSame(container, cargo.findContainer());
        Assertions.assertFalse(loose.isInWorld());
        Assertions.assertNull(loose.findContainer());

        onMap.restore(game);

        Assertions.assertEquals(onMapHash, game.computeStateHash());
        Assertions.assertTrue(cargo.isInWorld());
        Assertions.assertTrue(loose.isInWorld());
        Assertions.assertNull(cargo.findContainer());

        lifecycle.enterContainer(cargo, container);
        lifecycle.exitContainer(cargo, CARGO_X, CARGO_Y);

        Assertions.assertEquals(onMapHash, game.computeStateHash());
    }

    @Test
    void snapshot_should_not_change_while_every_unit_is_on_the_map() throws IOException {
        Game game = this.createGame();
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit container = this.spawn(game, CONTAINER_X, CONTAINER_Y);
        Unit cargo = this.spawn(game, CARGO_X, CARGO_Y);
        byte[] before = write(StateSnapshot.capture(game));

        lifecycle.enterContainer(cargo, container);
        lifecycle.exitContainer(cargo, CARGO_X, CARGO_Y);

        Assertions.assertArrayEquals(before, write(StateSnapshot.capture(game)));
    }

    private @NotNull Unit spawn(@NotNull Game game, int x, int y) {
        Player owner = game.getPlayer(0);
        Unit unit = game.getUnitLifecycle().spawn(owner, this.soldier, x, y);

        Assertions.assertNotNull(unit);

        return unit;
    }

    private @NotNull Game createGame() {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .addEventListeners((context, events) -> {
                    events.addListener(UnitRemovingEvent.TYPE, event -> event.setCancelled(event.getUnit() == this.spared));
                    events.addListener(UnitRemovedEvent.TYPE, event -> {
                        Unit attacker = event.getCredit().findAttackerUnit();

                        this.calls.add("removed " + event.getUnit().getIndex() + " " + event.getCause());
                        this.credits.add(event.getUnit().getIndex() + " " + describe(attacker));
                    });
                    events.addListener(UnitEnteredContainerEvent.TYPE, event -> this.calls.add("entered " + event.getUnit().getIndex() + " " +
                                                                                               describe(event.findContainer())));
                    events.addListener(UnitExitedContainerEvent.TYPE, event -> this.calls.add("exited " + event.getUnit().getIndex() + " " +
                                                                                              describe(event.findContainer())));
                });

        builder.getContent().register(this.soldier);

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .build();

        return Game.create(builder.build(), setup);
    }
}
