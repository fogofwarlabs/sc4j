package org.fogofwarlabs.sc4j.engine.file;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Stores the replay of one running game by itself: once at its end ({@link #storeAtEnd}), and before it while a tick stalls
 * ({@link #storeStalled}). Every write goes to the same file. A new game takes a new instance.
 * <p>
 * A failed write is logged and does not end the game. The writes run one after another, so an older stalled write never replaces the one at the end.
 */
public final class AutomaticReplay {
    private static final @NotNull Logger LOGGER = Logger.of(AutomaticReplay.class);

    /**
     * Writes the contents of the running game's replay.
     */
    @FunctionalInterface
    public interface Contents {
        /**
         * Writes the replay of the commands run so far, such as {@link GameRecording#write()}. A stalled write calls it from another thread than
         * the one that runs the ticks.
         *
         * @return the contents of the file
         * @throws IOException if the contents cannot be written
         */
        byte @NotNull [] write() throws IOException;
    }


    private final @NotNull Object lock;

    private final @Nullable GameFileLibrary library;
    private final @NotNull Contents contents;

    private @Nullable LocalFile file;
    private boolean stored;
    private boolean ended;

    /**
     * Creates an {@link AutomaticReplay} instance that keeps the replay in a library under a name of its recording time
     * ({@link GameFileLibrary#store(byte[])}).
     *
     * @param library  the library
     * @param contents the writer of the game's replay
     */
    public AutomaticReplay(@NotNull GameFileLibrary library, @NotNull Contents contents) {
        this(library, null, contents);
    }

    /**
     * Creates an {@link AutomaticReplay} instance that replaces one file, such as the replay of the last game.
     *
     * @param file     the file
     * @param contents the writer of the game's replay
     */
    public AutomaticReplay(@NotNull LocalFile file, @NotNull Contents contents) {
        this(null, file, contents);
    }

    private AutomaticReplay(@Nullable GameFileLibrary library, @Nullable LocalFile file, @NotNull Contents contents) {
        this.lock = new Object();

        this.library  = library;
        this.contents = contents;

        this.file   = file;
        this.stored = false;
        this.ended  = false;
    }

    /**
     * @return the file that holds the replay of this game, or {@code null} if none was written yet
     */
    public @Nullable LocalFile findStored() {
        synchronized (this.lock) {
            return this.stored ? this.file : null;
        }
    }


    /**
     * Stores the replay with the commands run so far while a tick stalls, for example in
     * {@link org.fogofwarlabs.sc4j.engine.session.TickWatch.Listener#onTickStalled}. Can be called on any thread. Does nothing after
     * {@link #storeAtEnd}.
     */
    public void storeStalled() {
        synchronized (this.lock) {
            if (!this.ended) {
                this.write("stalled tick");
            }
        }
    }

    /**
     * Stores the replay at the end of the game; later calls do nothing.
     */
    public void storeAtEnd() {
        synchronized (this.lock) {
            if (!this.ended) {
                this.ended = true;

                this.write("end");
            }
        }
    }

    private void write(@NotNull String reason) {
        try {
            byte[] written = this.contents.write();
            LocalFile target = this.file;

            if (target != null) {
                target.write(written);
            } else if (this.library != null) {
                this.file = this.library.store(written);
            }

            this.stored = true;

            LOGGER.info("REPLAY STORED ({0}): {1}", reason, this.file);
        } catch (IOException | RuntimeException exception) {
            LOGGER.warning("REPLAY NOT STORED ({0}): {1}", reason, exception);
        }
    }
}
