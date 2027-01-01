package org.fogofwarlabs.sc4j.engine.file;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat;
import org.fogofwarlabs.sc4j.engine.replay.ReplayGameScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tests when an {@link AutomaticReplay} writes the replay of a game and into which file.
 */
final class AutomaticReplayTest {
    private static final @NotNull String FILE_NAME = "last.replay";
    private static final int TIMEOUT_SECONDS = 60;

    /**
     * Writes the number of its writes as the contents of the replay.
     */
    private static AutomaticReplay.@NotNull Contents createCountingContents() {
        AtomicInteger writes = new AtomicInteger();

        return () -> Integer.toString(writes.incrementAndGet()).getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void store_at_end_should_replace_the_stalled_replay_once(@TempDir @NotNull Path folder) throws IOException {
        LocalFile file = LocalFile.of(folder.resolve(FILE_NAME));
        AutomaticReplay replay = new AutomaticReplay(file, createCountingContents());

        Assertions.assertNull(replay.findStored());

        replay.storeStalled();

        Assertions.assertEquals("1", file.readText());
        Assertions.assertEquals(file, replay.findStored());

        replay.storeAtEnd();
        replay.storeAtEnd();
        replay.storeStalled();

        Assertions.assertEquals("2", file.readText(), "nothing is written after the end");
    }

    @Test
    @Timeout(TIMEOUT_SECONDS)
    void a_stalled_replay_that_is_still_written_never_replaces_the_one_of_the_end(@TempDir @NotNull Path folder) throws IOException,
                                                                                                                        InterruptedException {
        LocalFile file = LocalFile.of(folder.resolve(FILE_NAME));
        AutomaticReplay.Contents counting = createCountingContents();
        CountDownLatch writing = new CountDownLatch(1);
        CountDownLatch released = new CountDownLatch(1);
        AutomaticReplay replay = new AutomaticReplay(file, () -> {
            byte[] contents = counting.write();

            writing.countDown();

            try {
                released.await();
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }

            return contents;
        });
        Thread stalled = Thread.ofPlatform().start(replay::storeStalled);

        writing.await();

        Thread end = Thread.ofPlatform().start(replay::storeAtEnd);

        released.countDown();
        stalled.join();
        end.join();

        Assertions.assertEquals("2", file.readText());
    }

    @Test
    void a_replay_of_a_library_should_keep_its_file(@TempDir @NotNull Path folder) throws IOException {
        ReplayGameScenario scenario = new ReplayGameScenario();
        EngineReplayFormat format = scenario.createFormat(ReplayGameScenario.createIdentity("1.0.0", 1));
        GameFileLibrary library = new GameFileLibrary(LocalFolder.of(folder), List.of(format));
        GameFileStart start = GameFileStart.of(scenario.createGame(scenario.createSetup(ReplayGameScenario.SEED)));
        AutomaticReplay replay = new AutomaticReplay(library, format.createRecording(start, ReplayGameScenario.CHECKPOINT_INTERVAL)::write);

        replay.storeStalled();

        LocalFile stored = replay.findStored();

        replay.storeAtEnd();

        Assertions.assertNotNull(stored);
        Assertions.assertEquals(stored, replay.findStored());
        Assertions.assertEquals(1, library.list().size());
    }

    @Test
    void the_stored_replay_should_be_copied_under_a_chosen_name(@TempDir @NotNull Path folder) throws IOException {
        LocalFile named = LocalFile.of(folder.resolve("named").resolve(FILE_NAME));
        AutomaticReplay replay = new AutomaticReplay(LocalFile.of(folder.resolve(FILE_NAME)), createCountingContents());

        replay.storeAtEnd();

        LocalFile stored = replay.findStored();

        Assertions.assertNotNull(stored);

        stored.copyTo(named);

        Assertions.assertEquals("1", named.readText());
        Assertions.assertTrue(stored.exists());
    }

    @Test
    void a_failed_write_should_leave_no_stored_replay(@TempDir @NotNull Path folder) {
        AutomaticReplay replay = new AutomaticReplay(LocalFile.of(folder.resolve(FILE_NAME)), () -> {
            throw new IOException("The replay cannot be written.");
        });

        replay.storeAtEnd();

        Assertions.assertNull(replay.findStored());
    }
}
