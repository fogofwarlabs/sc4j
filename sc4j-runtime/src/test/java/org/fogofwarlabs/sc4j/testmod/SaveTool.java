package org.fogofwarlabs.sc4j.testmod;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModTool;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

/**
 * A test tool that starts a durable task and shuts the JVM down. The task writes {@value #SAVED_FILE} into the mod's storage once the work scope
 * of the run closes.
 */
public final class SaveTool implements ModTool {
    /**
     * The id of the tool in the test manifest.
     */
    public static final @NotNull String ID = "save";
    /**
     * The storage file written by the durable task.
     */
    public static final @NotNull String SAVED_FILE = "saved.txt";

    private static final long POLL_NANOS = TimeUnit.MILLISECONDS.toNanos(1);

    private static void saveOnClose(@NotNull WorkScope work, @NotNull LocalFile file) {
        while (!work.isClosed()) {
            LockSupport.parkNanos(POLL_NANOS);
        }

        try {
            file.writeText("saved");
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }


    /**
     * Creates a {@link SaveTool} instance.
     */
    public SaveTool() {
        // The test tool has no state.
    }

    /**
     * Runs the tool to its end. The tool closes what it opens; the mod host closes the context's work scope afterwards.
     * <p>
     * A required setting may have no value, and changed settings are not saved.
     *
     * @param context the manifest, settings, files, logger, translator, locale and arguments of the run
     * @return {@code 0}
     */
    @Override
    public int run(@NotNull ModContext context) {
        WorkScope work = context.getWork();
        LocalFile file = context.getFiles().getFile(SAVED_FILE);

        work.getBlocking().executeDurable(ID, () -> saveOnClose(work, file));
        System.exit(0);

        return 0;
    }
}
