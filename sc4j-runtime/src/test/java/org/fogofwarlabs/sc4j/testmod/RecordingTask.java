package org.fogofwarlabs.sc4j.testmod;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.mod.JoinTarget;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.fogofwarlabs.sc4j.engine.mod.ReplayRequest;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.file.Files;

/**
 * The code of a test task that writes its launch request, the run's arguments, mod id, unit pool capacity, number of save formats and
 * locale to {@value #LAUNCH_FILE} in the mod's storage, and fails when asked to join {@value #FAILING_JOIN}.
 */
public final class RecordingTask implements TestTask.Body {
    /**
     * The storage file written by {@link #run}.
     */
    public static final @NotNull String LAUNCH_FILE = "launch.txt";

    /**
     * The join address that makes {@link #run} fail.
     */
    public static final @NotNull String FAILING_JOIN = "localhost:6113";

    /**
     * Creates a {@link RecordingTask} instance.
     */
    RecordingTask() {
        // The test task has no state.
    }

    /**
     * Runs the task.
     *
     * @param run     the mod's run
     * @param request the launch request
     */
    @Override
    public void run(@NotNull ModRun run, @NotNull LaunchRequest request) {
        JoinTarget join = request.getJoin();

        if (join != null && FAILING_JOIN.equals(join.toString())) {
            throw Exceptions.newIllegalStateException("The test application fails as asked.");
        }

        ReplayRequest replay = request.getReplay();
        String text = "headless=" + request.isHeadless() + "\nreplay=" + (replay == null ? null : replay.getFile()) + "\njoin=" + join +
                      "\narguments=" + run.getContext().getArguments() + "\nidentity=" + run.getIdentity().getModId() +
                      "\nunits=" + run.getGameDefinition().getPoolCapacities().get(Unit.KIND.getPoolCapacityKey()) +
                      "\nreplayFormat=" + (replay == null ? null : replay.getFormat().getName()) +
                      "\nsaveFormats=" + run.getSaveFormats().size() + "\nlocale=" + run.getContext().getLocale() + "\n";

        try {
            Files.writeString(run.getContext().getFiles().resolve(LAUNCH_FILE), text);
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }
}
