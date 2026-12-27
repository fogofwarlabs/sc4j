package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.AppTexts;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.hud.*;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.collision.CollisionSystem;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventChannel;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.SkirmishScenario;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerMessageSentEvent;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;

/**
 * Tests the notifications of the local player's units in a default session scene: ready, built, under attack and a producer that starts to
 * wait, each once across a tick that runs again after a restore, the sound of a notification that the run again lacks stopped, the
 * under-attack throttle with its minimap ping, the wait throttle per frame and the messages of triggers to the player.
 */
final class StandardNotificationsTest {
    private static final long MICROSECONDS_PER_MILLISECOND = 1000;
    private static final int GOLD = 500;
    private static final @NotNull String TRIGGER_TEXT = "Defend the keep.";
    private static final @NotNull String OTHER_TRIGGER_TEXT = "Destroy the keep.";

    /**
     * Runs the ticks of an unconfirmed game scene, each followed by a frame of the scene that plays their effects.
     */
    private static final class TickDriver {
        private final @NotNull SessionScene scene;
        private final @NotNull Simulation simulation;
        private final @NotNull Game game;
        private final @NotNull Player person;

        private TickDriver(@NotNull SessionScene scene) {
            this.scene      = scene;
            this.simulation = scene.getSession().getSimulation();
            this.game       = scene.getSession().getGame();
            this.person     = this.game.getPlayer(GameSceneScenario.PERSON_SLOT);
        }

        private int getTick() {
            return this.game.getClock().getTick();
        }


        private void runTick() {
            this.simulation.tick();
            this.scene.update(0);
        }

        private void restore(@NotNull StateSnapshotBuffer snapshot) throws IOException {
            this.simulation.restore(snapshot, false);
        }

        private @NotNull StateSnapshotBuffer capture() {
            StateSnapshotBuffer snapshot = new StateSnapshotBuffer();

            snapshot.capture(this.game, true);

            return snapshot;
        }

        private @NotNull UnitView findKeep(@NotNull GameSceneScenario scenario) {
            Unit keep = scenario.findUnit(this.scene, GameSceneScenario.PERSON_SLOT, scenario.getContent().getKeep());

            return this.scene.getScreen().getView().getUnitView(keep);
        }

        private @NotNull Unit spawnNear(@NotNull UnitView place, @NotNull UnitType type) {
            Unit unit = SkirmishScenario.spawnUnit(this.game, this.person, type, place.getX(), place.getY());

            return Assertions.assertInstanceOf(Unit.class, unit, "The unit has no free place.");
        }

        private void enqueue(@NotNull Unit producer, @NotNull UnitType type) {
            ProductionSystem production = this.game.getSystem(ProductionSystem.KEY);

            ActionVerdict verdict = production.enqueue(this.game.getPlayerActions().getRequest(this.person), producer, type, OrderTarget.NONE);

            Assertions.assertTrue(verdict.isAllowed());
        }

        private void damage(@NotNull Unit unit) {
            CombatSystem combat = this.game.getSystem(CombatSystem.KEY);

            combat.dealDamage(unit, FixedPointUtils.ONE, null);
        }

        private void sendTriggerMessage(int slot, @NotNull String text) {
            EventChannel<TriggerMessageSentEvent> channel = this.game.getEvents().getChannel(TriggerMessageSentEvent.TYPE);
            TriggerMessageSentEvent event = channel.prepare();

            event.set(this.game.getPlayer(slot), text);
            channel.publish(event);
        }
    }

    @Test
    void unit_ready_notifies_once_across_a_run_again_and_stops_when_the_unit_is_gone(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            TickDriver driver = new TickDriver(scenario.startUnconfirmedGame());
            GameSceneScenario.RecordingLook look = scenario.getLook();
            UnitType keeper = scenario.getContent().getKeeper();
            String ready = scenario.getStandard().getTexts().format(AppText.NOTICE_READY, look.getNames().getName(keeper));

            driver.runTick();

            Assertions.assertEquals(List.of(), look.getSounds(), "the units of the first tick are taken in without notifying");

            UnitView keep = driver.findKeep(scenario);
            StateSnapshotBuffer snapshot = driver.capture();

            driver.spawnNear(keep, keeper);
            driver.runTick();

            Assertions.assertEquals(List.of(ClientSound.UNIT_READY), look.getSounds());
            Assertions.assertTrue(scenario.getMessages(driver.scene).contains(ready), "the ready message shows");

            driver.restore(snapshot);
            driver.spawnNear(keep, keeper);
            driver.runTick();

            Assertions.assertEquals(List.of(ClientSound.UNIT_READY), look.getSounds(), "the run again with the unit notifies nothing twice");
            Assertions.assertEquals(List.of(), look.getStoppedSounds());

            driver.restore(snapshot);
            driver.runTick();

            Assertions.assertEquals(List.of(ClientSound.UNIT_READY), look.getStoppedSounds(), "the run again without the unit stops its sound");
            Assertions.assertTrue(scenario.getMessages(driver.scene).contains(ready), "the message stays");
        }
    }

    @Test
    void construction_done_notifies_once_when_a_restore_runs_the_completion_again(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            TickDriver driver = new TickDriver(scenario.startUnconfirmedGame());
            GameSceneScenario.RecordingLook look = scenario.getLook();
            UnitType lodge = scenario.getContent().getLodge();
            String built = scenario.getStandard().getTexts().format(AppText.NOTICE_BUILT, look.getNames().getName(lodge));

            driver.runTick();

            UnitView keep = driver.findKeep(scenario);
            Unit building = driver.game.getUnitLifecycle().spawn(driver.person, lodge, keep.getX(), keep.getY(),
                                                                 driver.game.getSystem(CollisionSystem.KEY));

            Assertions.assertNotNull(building, "The lodge has no free place.");

            driver.game.getUnitLifecycle().beginConstruction(building);
            driver.runTick();

            Assertions.assertEquals(List.of(), look.getSounds(), "a placed building is not ready");

            StateSnapshotBuffer snapshot = driver.capture();

            driver.game.getUnitLifecycle().complete(building);
            driver.runTick();

            Assertions.assertEquals(List.of(ClientSound.CONSTRUCTION_DONE), look.getSounds());
            Assertions.assertTrue(scenario.getMessages(driver.scene).contains(built), "the built message shows");

            driver.restore(snapshot);
            driver.game.getUnitLifecycle().complete(building);
            driver.runTick();

            Assertions.assertEquals(List.of(ClientSound.CONSTRUCTION_DONE), look.getSounds(), "the run again notifies nothing twice");
            Assertions.assertEquals(List.of(), look.getStoppedSounds(), "the run again keeps the notification");
        }
    }

    @Test
    void under_attack_notifies_at_most_once_per_interval_and_pings_the_minimap(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            TickDriver driver = new TickDriver(scenario.startUnconfirmedGame());
            GameSceneScenario.RecordingLook look = scenario.getLook();
            AppTexts texts = scenario.getStandard().getTexts();
            int interval = (int) driver.game.getDefinition().getTickRate()
                                            .toTicks(StandardNotifications.ATTACK_INTERVAL_MILLISECONDS * MICROSECONDS_PER_MILLISECOND);

            driver.runTick();

            UnitView keep = driver.findKeep(scenario);
            MinimapPings pings = Assertions.assertInstanceOf(Minimap.class, driver.scene.getScreen().getHud().getMinimapDisplay()).getPings();
            int attackTick = driver.getTick();

            driver.damage(keep.getUnit());
            driver.runTick();

            Assertions.assertEquals(List.of(ClientSound.UNDER_ATTACK), look.getSounds());
            Assertions.assertTrue(scenario.getMessages(driver.scene).contains(texts.get(AppText.NOTICE_UNDER_ATTACK)), "the attack message shows");
            Assertions.assertTrue(pings.isActive(0), "the attack pings the minimap");
            Assertions.assertSame(MinimapPingKind.ALERT, pings.findKind(0));
            Assertions.assertEquals(keep.getX(), pings.getX(0));
            Assertions.assertEquals(keep.getY(), pings.getY(0));

            while (driver.getTick() < attackTick + interval) {
                driver.damage(keep.getUnit());
                driver.runTick();
            }

            Assertions.assertEquals(List.of(ClientSound.UNDER_ATTACK), look.getSounds(), "the attacks within the interval notify nothing");

            driver.damage(keep.getUnit());
            driver.runTick();

            Assertions.assertEquals(List.of(ClientSound.UNDER_ATTACK, ClientSound.UNDER_ATTACK), look.getSounds(), "the interval ended");
        }
    }

    @Test
    void under_attack_throttle_forgets_the_attacks_of_ticks_that_run_again(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            TickDriver driver = new TickDriver(scenario.startUnconfirmedGame());
            GameSceneScenario.RecordingLook look = scenario.getLook();

            driver.runTick();

            UnitView keep = driver.findKeep(scenario);
            StateSnapshotBuffer snapshot = driver.capture();

            driver.damage(keep.getUnit());
            driver.runTick();

            Assertions.assertEquals(List.of(ClientSound.UNDER_ATTACK), look.getSounds());

            driver.restore(snapshot);
            driver.runTick();

            Assertions.assertEquals(List.of(ClientSound.UNDER_ATTACK), look.getStoppedSounds(), "the run again without the attack stops its sound");

            driver.damage(keep.getUnit());
            driver.runTick();

            Assertions.assertEquals(List.of(ClientSound.UNDER_ATTACK, ClientSound.UNDER_ATTACK), look.getSounds(),
                                    "an attack after the forgotten one notifies at once");
        }
    }

    @Test
    void trigger_messages_show_their_text_to_their_player_alone(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            TickDriver driver = new TickDriver(scenario.startUnconfirmedGame());

            driver.sendTriggerMessage(GameSceneScenario.PERSON_SLOT, TRIGGER_TEXT);
            driver.sendTriggerMessage(GameSceneScenario.RAIDER_SLOT, OTHER_TRIGGER_TEXT);
            driver.runTick();

            Assertions.assertTrue(scenario.getMessages(driver.scene).contains(TRIGGER_TEXT), "the message of the player shows as it is");
            Assertions.assertFalse(scenario.getMessages(driver.scene).contains(OTHER_TRIGGER_TEXT), "the message of another player does not");
        }
    }

    @Test
    void production_wait_notifies_once_and_stops_when_the_run_again_lacks_it(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            TickDriver driver = new TickDriver(scenario.startUnconfirmedGame());
            GameSceneScenario.RecordingLook look = scenario.getLook();
            GameScreen screen = driver.scene.getScreen();
            HudTexts texts = screen.getTexts();
            UnitType keeper = scenario.getContent().getKeeper();
            EconomySystem economy = driver.game.getSystem(EconomySystem.KEY);
            ProductionSystem production = driver.game.getSystem(ProductionSystem.KEY);

            driver.runTick();

            UnitView keep = driver.findKeep(scenario);

            while (economy.hasCapacityFor(driver.person, keeper)) {
                driver.spawnNear(keep, keeper);
            }

            economy.setAmount(driver.person, scenario.getContent().getGold(), GOLD);
            driver.runTick();

            String waiting = texts.format(HudText.MESSAGE, texts.describe(production.checkWaiting(keep.getUnit(), keeper), screen.getNames()));
            StateSnapshotBuffer snapshot = driver.capture();

            driver.enqueue(keep.getUnit(), keeper);
            driver.runTick();

            Assertions.assertEquals(1, Collections.frequency(look.getSounds(), ClientSound.REFUSAL));
            Assertions.assertEquals(1, Collections.frequency(scenario.getMessages(driver.scene), waiting), "the wait message shows");

            driver.runTick();

            Assertions.assertEquals(1, Collections.frequency(look.getSounds(), ClientSound.REFUSAL), "the same wait notifies once");

            driver.restore(snapshot);
            driver.enqueue(keep.getUnit(), keeper);
            driver.runTick();

            Assertions.assertEquals(1, Collections.frequency(look.getSounds(), ClientSound.REFUSAL),
                                    "the run again with the wait notifies nothing twice");
            Assertions.assertEquals(List.of(), look.getStoppedSounds());

            driver.restore(snapshot);
            driver.runTick();

            Assertions.assertEquals(List.of(ClientSound.REFUSAL), look.getStoppedSounds(), "the run again without the wait stops its sound");
        }
    }

    @Test
    void production_wait_of_a_run_again_notifies_in_a_later_frame_at_the_same_tick(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            TickDriver driver = new TickDriver(scenario.startUnconfirmedGame());
            GameSceneScenario.RecordingLook look = scenario.getLook();
            GameScreen screen = driver.scene.getScreen();
            HudTexts texts = screen.getTexts();
            UnitType keeper = scenario.getContent().getKeeper();
            EconomySystem economy = driver.game.getSystem(EconomySystem.KEY);
            ProductionSystem production = driver.game.getSystem(ProductionSystem.KEY);

            driver.runTick();

            UnitView keep = driver.findKeep(scenario);
            Unit secondKeep = driver.spawnNear(keep, scenario.getContent().getKeep());

            while (economy.hasCapacityFor(driver.person, keeper)) {
                driver.spawnNear(keep, keeper);
            }

            economy.setAmount(driver.person, scenario.getContent().getGold(), GOLD);
            driver.runTick();

            String waiting = texts.format(HudText.MESSAGE, texts.describe(production.checkWaiting(keep.getUnit(), keeper), screen.getNames()));
            StateSnapshotBuffer snapshot = driver.capture();
            int waitTick = driver.getTick() + 1;

            driver.enqueue(keep.getUnit(), keeper);
            driver.runTick();

            Assertions.assertEquals(1, Collections.frequency(look.getSounds(), ClientSound.REFUSAL));

            driver.restore(snapshot);
            driver.enqueue(keep.getUnit(), keeper);
            driver.enqueue(secondKeep, keeper);
            driver.runTick();

            Assertions.assertEquals(waitTick, driver.getTick(), "the run again ends at the tick of the first wait");
            Assertions.assertEquals(2, Collections.frequency(look.getSounds(), ClientSound.REFUSAL), "the second producer's wait notifies");
            Assertions.assertEquals(2, Collections.frequency(scenario.getMessages(driver.scene), waiting), "the second wait message shows");
            Assertions.assertEquals(List.of(), look.getStoppedSounds(), "the first wait goes on");
        }
    }
}
