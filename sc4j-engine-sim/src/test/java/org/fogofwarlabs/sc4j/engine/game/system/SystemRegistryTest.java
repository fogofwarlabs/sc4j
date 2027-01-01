package org.fogofwarlabs.sc4j.engine.game.system;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the system registry: creation and attach in registration order, the systems a factory sees, replacement in place, lookup by key and the
 * default of a key.
 */
final class SystemRegistryTest {
    private static final @NotNull SystemKey<RecordingSystem> FIRST = SystemKey.of("first", RecordingSystem.class);
    private static final @NotNull SystemKey<RecordingSystem> SECOND = SystemKey.of("second", RecordingSystem.class);
    private static final @NotNull SystemKey<RecordingSystem> UNREGISTERED = SystemKey.of("unregistered", RecordingSystem.class);

    private static final @NotNull SystemKey<GameSystem> DEFAULTED = SystemKey.of("defaulted", GameSystem.class, PlainDefault::new);
    private static final @NotNull SystemKey<GameSystem> CLOSING_DEFAULTED = SystemKey.of("closing defaulted", GameSystem.class,
                                                                                         ClosingDefault::new);
    private static final @NotNull SystemKey<GameSystem> STATEFUL_DEFAULTED = SystemKey.of("stateful defaulted", GameSystem.class,
                                                                                          StatefulDefault::new);

    /**
     * Records its creation and attach in a shared log and resolves the first system when attached.
     */
    private static final class RecordingSystem implements GameSystem {
        private final @NotNull String name;
        private final @NotNull List<@NotNull String> log;

        private @Nullable RecordingSystem first;

        private RecordingSystem(@NotNull String name, @NotNull List<@NotNull String> log) {
            this.name  = name;
            this.log   = log;
            this.first = null;

            log.add("create " + name);
        }

        @Override
        public void attach(@NotNull Game game) {
            this.first = game.getSystem(FIRST);
            this.log.add("attach " + this.name);
        }
    }

    /**
     * A default that keeps the game it was attached to and is a tick phase that does nothing.
     */
    private static final class PlainDefault implements GameSystem, TickPhase {
        private @Nullable Game game;

        private PlainDefault() {
            this.game = null;
        }

        @Override
        public void attach(@NotNull Game game) {
            this.game = game;
        }

        @Override
        public void run(@NotNull Game game) {
        }
    }

    /**
     * A default that wrongly holds a resource.
     */
    private static final class ClosingDefault implements GameSystem, AutoCloseable {
        @Override
        public void attach(@NotNull Game game) {
        }

        @Override
        public void close() {
        }
    }

    /**
     * A default that wrongly keeps state.
     */
    private static final class StatefulDefault implements GameSystem, StateHashContributor {
        @Override
        public void attach(@NotNull Game game) {
        }

        @Override
        public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        }
    }

    @Test
    void systems_are_created_and_attached_in_registration_order() {
        List<String> log = new ArrayList<>();
        GameDefinition definition = new GameDefinition.Builder()
                .useSystem(FIRST, context -> new RecordingSystem("first", log))
                .useSystem(SECOND, context -> new RecordingSystem("second", log))
                .build();
        Game game = Game.create(definition, createSetup());

        Assertions.assertEquals(List.of("create first", "create second", "attach first", "attach second"), log);
        Assertions.assertSame(game.getSystem(FIRST), game.getSystem(SECOND).first);
        Assertions.assertTrue(game.getSystems().isAttached());
        Assertions.assertThrows(IllegalStateException.class, () -> game.getSystems().attach(game));
    }

    @Test
    void use_should_replace_a_registered_factory_at_its_position() {
        List<String> log = new ArrayList<>();
        SystemRegistry registry = new SystemRegistry();

        registry.use(FIRST, context -> new RecordingSystem("first", log));
        registry.use(SECOND, context -> new RecordingSystem("second", log));
        registry.use(FIRST, context -> new RecordingSystem("replacement", log));

        SystemSet systems = registry.createSystems(createSetup(), null);

        Assertions.assertEquals(2, registry.getCount());
        Assertions.assertSame(FIRST, systems.getKey(0));
        Assertions.assertEquals("replacement", systems.get(FIRST).name);
        Assertions.assertEquals(List.of("create replacement", "create second"), log);
    }

    @Test
    void lookups_should_fail_or_return_null_for_an_unregistered_key() {
        SystemRegistry registry = new SystemRegistry();

        registry.use(FIRST, context -> new RecordingSystem("first", new ArrayList<>()));

        SystemSet systems = registry.createSystems(createSetup(), null);

        Assertions.assertTrue(registry.contains(FIRST));
        Assertions.assertFalse(registry.contains(UNREGISTERED));
        Assertions.assertNull(systems.find(UNREGISTERED));
        Assertions.assertThrows(IllegalArgumentException.class, () -> systems.get(UNREGISTERED));
        Assertions.assertEquals(1, new SystemRegistry(registry).getCount());
    }

    @Test
    void create_systems_should_give_each_factory_the_setup_and_the_systems_created_before_it() {
        List<String> log = new ArrayList<>();
        GameSetup setup = createSetup();
        SystemRegistry registry = new SystemRegistry();
        List<RecordingSystem> seen = new ArrayList<>();

        registry.use(FIRST, context -> new RecordingSystem(context.getSetup().getMap().getName(), log));
        registry.use(SECOND, context -> {
            seen.add(context.require(FIRST));

            return new RecordingSystem("second", log);
        });
        registry.use(UNREGISTERED, context -> context.require(UNREGISTERED));

        Assertions.assertThrows(IllegalStateException.class, () -> registry.createSystems(setup, null));
        Assertions.assertEquals(List.of("create empty", "create second"), log);

        registry.use(UNREGISTERED, context -> new RecordingSystem("third", log));

        SystemSet systems = registry.createSystems(setup, null);
        SystemContext context = systems.createContext(setup, null);

        Assertions.assertSame(systems.get(FIRST), seen.getLast());
        Assertions.assertSame(systems.get(UNREGISTERED), context.require(UNREGISTERED));
        Assertions.assertSame(setup, context.getSetup());
        Assertions.assertNull(context.findMap());
    }

    @Test
    void a_key_without_registration_should_give_one_attached_default_per_game_that_is_not_counted() {
        GameDefinition definition = new GameDefinition.Builder().useSystem(FIRST, context -> new RecordingSystem("first", new ArrayList<>()))
                                                                .build();
        Game game = Game.create(definition, createSetup());

        Assertions.assertTrue(DEFAULTED.hasDefault());
        Assertions.assertFalse(FIRST.hasDefault());
        Assertions.assertTrue(game.hasSystem(DEFAULTED));

        PlainDefault created = Assertions.assertInstanceOf(PlainDefault.class, game.getSystem(DEFAULTED));

        Assertions.assertSame(game, created.game);
        Assertions.assertSame(created, game.getSystem(DEFAULTED));
        Assertions.assertSame(created, game.findSystem(DEFAULTED));
        Assertions.assertNotSame(created, Game.create(definition, createSetup()).getSystem(DEFAULTED));
        Assertions.assertEquals(1, game.getSystems().getCount());
    }

    @Test
    void a_default_a_listener_factory_requires_should_attach_with_the_systems() {
        List<GameSystem> required = new ArrayList<>();
        GameDefinition definition = new GameDefinition.Builder().addEventListeners((context, events) -> required.add(context.require(DEFAULTED)))
                                                                .build();
        Game game = Game.create(definition, createSetup());

        Assertions.assertEquals(List.of(game.getSystem(DEFAULTED)), required);
        Assertions.assertSame(game, Assertions.assertInstanceOf(PlainDefault.class, required.getFirst()).game);
    }

    @Test
    void a_registered_system_should_take_the_place_of_the_default() {
        GameDefinition definition = new GameDefinition.Builder().useSystem(DEFAULTED, context -> new RecordingSystem("own", new ArrayList<>()))
                                                                .useSystem(FIRST, context -> new RecordingSystem("first", new ArrayList<>()))
                                                                .build();
        Game game = Game.create(definition, createSetup());

        Assertions.assertInstanceOf(RecordingSystem.class, game.getSystem(DEFAULTED));
        Assertions.assertEquals(2, game.getSystems().getCount());
    }

    @Test
    void a_default_that_keeps_state_or_holds_a_resource_should_be_refused() {
        Game game = Game.create(new GameDefinition.Builder().build(), createSetup());

        Assertions.assertThrows(IllegalStateException.class, () -> game.getSystem(CLOSING_DEFAULTED));
        Assertions.assertThrows(IllegalStateException.class, () -> game.findSystem(STATEFUL_DEFAULTED));
    }

    @Test
    void a_tick_phase_may_name_a_key_with_a_default() {
        Game game = Game.create(new GameDefinition.Builder().addTickPhase(DEFAULTED).build(), createSetup());

        Assertions.assertSame(game.getSystem(DEFAULTED), game.getTickRunner().getPhases().get(0));
    }

    @Test
    void a_system_factory_should_require_registered_systems_only() {
        SystemRegistry registry = new SystemRegistry();

        registry.use(FIRST, context -> {
            Assertions.assertThrows(IllegalStateException.class, () -> context.require(DEFAULTED));

            return new RecordingSystem("first", new ArrayList<>());
        });

        Assertions.assertDoesNotThrow(() -> registry.createSystems(createSetup(), null));
    }

    private static @NotNull GameSetup createSetup() {
        return new GameSetup.Builder(new MapReference("empty", 0L, new byte[0])).build();
    }
}
