package org.fogofwarlabs.sc4j.engine.client.lwjgl.glfw;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.base.work.WorkSettings;
import org.fogofwarlabs.sc4j.engine.client.host.SystemPointerSpeed;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Sets a pointer speed kept in a file for a focused window and ends the JVM with a work service that closes on its shutdown.
 */
public final class PointerSpeedShutdownScenario {
    /**
     * The speed the scenario sets.
     */
    static final int CHANGED_SPEED = 4;

    /**
     * Keeps the pointer speed in a text file.
     */
    private static final class FilePointerSpeed implements SystemPointerSpeed {
        private final @NotNull Path file;

        private FilePointerSpeed(@NotNull Path file) {
            this.file = file;
        }

        @Override
        public int readSpeed() {
            try {
                return Integer.parseInt(Files.readString(this.file));
            } catch (IOException exception) {
                throw Exceptions.newUncheckedIOException(exception);
            }
        }

        @Override
        public void writeSpeed(int speed) {
            try {
                Files.writeString(this.file, Integer.toString(speed));
            } catch (IOException exception) {
                throw Exceptions.newUncheckedIOException(exception);
            }
        }
    }

    /**
     * Runs the scenario in a JVM of its own; its exit status is the speed the system had while the window was focused.
     *
     * @param arguments the file of the pointer speed
     */
    public static void main(@NotNull String @NotNull [] arguments) {
        SystemPointerSpeed system = new FilePointerSpeed(Path.of(arguments[0]));
        WorkService work = WorkService.create(WorkSettings.createDefault());
        GlfwPointerSpeed speed = new GlfwPointerSpeed(system, work.getRoot());

        work.closeOnShutdown();
        speed.onFocusChanged(true);
        speed.writeSpeed(CHANGED_SPEED);

        System.exit(system.readSpeed());
    }

    private PointerSpeedShutdownScenario() {
    }
}
