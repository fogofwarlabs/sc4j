package org.fogofwarlabs.sc4j.engine.animation;

import org.fogofwarlabs.sc4j.engine.animation.effect.MovementEffects;
import org.fogofwarlabs.sc4j.engine.animation.effect.SoundEffects;
import org.fogofwarlabs.sc4j.engine.animation.effect.StandardSoundEffects;
import org.fogofwarlabs.sc4j.engine.animation.instruction.End;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests the animation services of a game: services found by their type, the failure of a required service the game lacks, a type added twice and
 * attaching every service to the game.
 */
final class AnimationServicesTest {
    private static final int CALL_STACK_CAPACITY = 1;

    /**
     * A game's service that keeps the game it is attached to.
     */
    private static final class GameService implements AnimationService {
        private @Nullable Game game;

        private GameService() {
            this.game = null;
        }

        @Override
        public void attach(@NotNull Game game) {
            this.game = game;
        }
    }

    @Test
    void find_and_require_should_return_the_service_of_a_type() {
        StandardSoundEffects sounds = new StandardSoundEffects();
        GameService service = new GameService();
        AnimationServices services = new AnimationServices.Builder().add(SoundEffects.class, sounds).add(GameService.class, service).build();

        Assertions.assertSame(sounds, services.find(SoundEffects.class));
        Assertions.assertSame(service, services.require(GameService.class));
        Assertions.assertNull(services.find(StandardSoundEffects.class));
        Assertions.assertNull(services.find(MovementEffects.class));
        Assertions.assertThrows(IllegalStateException.class, () -> services.require(MovementEffects.class));
    }

    @Test
    void add_should_reject_a_type_added_twice() {
        AnimationServices.Builder builder = new AnimationServices.Builder().add(SoundEffects.class, new StandardSoundEffects());

        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.add(SoundEffects.class, new StandardSoundEffects()));
    }

    @Test
    void attach_should_attach_every_service_to_the_game_of_the_animation_system() {
        GameService first = new GameService();
        GameService second = new GameService();
        AnimationServices services = new AnimationServices.Builder().add(GameService.class, first).add(AnimationService.class, second).build();
        AnimationScenario scenario = new AnimationScenario(AnimationScenario.createProgram(List.of(End.INSTANCE)), services, CALL_STACK_CAPACITY);

        Assertions.assertSame(scenario.getGame(), first.game);
        Assertions.assertSame(scenario.getGame(), second.game);
    }
}
