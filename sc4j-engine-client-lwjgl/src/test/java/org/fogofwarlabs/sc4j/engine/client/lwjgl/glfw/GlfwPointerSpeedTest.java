package org.fogofwarlabs.sc4j.engine.client.lwjgl.glfw;

import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.base.work.WorkSettings;
import org.fogofwarlabs.sc4j.engine.client.host.SystemPointerSpeed;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/**
 * Tests that the pointer speed holds only while a window has the focus and that the system gets its own speed back.
 */
final class GlfwPointerSpeedTest {
    private static final int OWN_SPEED = 10;
    private static final int LATER_OWN_SPEED = 7;
    private static final int CHANGED_SPEED = 4;
    private static final int LATER_CHANGED_SPEED = 5;
    private static final int UNKNOWN_SPEED = -1;

    private static final long PROCESS_SECONDS = 60;

    /**
     * Keeps the pointer speed in memory.
     */
    private static final class MemoryPointerSpeed implements SystemPointerSpeed {
        private int speed;

        private MemoryPointerSpeed(int speed) {
            this.speed = speed;
        }

        @Override
        public int readSpeed() {
            return this.speed;
        }

        @Override
        public void writeSpeed(int speed) {
            this.speed = speed;
        }
    }

    @Test
    void write_speed_should_wait_for_the_focus() {
        MemoryPointerSpeed system = new MemoryPointerSpeed(OWN_SPEED);
        GlfwPointerSpeed speed = new GlfwPointerSpeed(system, null);

        speed.writeSpeed(CHANGED_SPEED);

        Assertions.assertEquals(OWN_SPEED, speed.readSpeed());

        speed.onFocusChanged(true);

        Assertions.assertEquals(CHANGED_SPEED, speed.readSpeed());

        speed.writeSpeed(LATER_CHANGED_SPEED);

        Assertions.assertEquals(LATER_CHANGED_SPEED, speed.readSpeed());
    }

    @Test
    void lost_focus_gives_the_system_its_own_speed_back() {
        MemoryPointerSpeed system = new MemoryPointerSpeed(OWN_SPEED);
        GlfwPointerSpeed speed = new GlfwPointerSpeed(system, null);

        speed.onFocusChanged(true);
        speed.writeSpeed(CHANGED_SPEED);
        speed.writeSpeed(LATER_CHANGED_SPEED);
        speed.onFocusChanged(false);

        Assertions.assertEquals(OWN_SPEED, system.speed);

        system.speed = LATER_OWN_SPEED;
        speed.onFocusChanged(true);

        Assertions.assertEquals(LATER_CHANGED_SPEED, system.speed);

        speed.onFocusChanged(false);

        Assertions.assertEquals(LATER_OWN_SPEED, system.speed, "a speed the user set in between is kept");
    }

    @Test
    void focus_without_a_written_speed_changes_nothing() {
        MemoryPointerSpeed system = new MemoryPointerSpeed(OWN_SPEED);
        GlfwPointerSpeed speed = new GlfwPointerSpeed(system, null);

        speed.onFocusChanged(true);
        system.speed = LATER_OWN_SPEED;
        speed.onFocusChanged(false);

        Assertions.assertEquals(LATER_OWN_SPEED, system.speed);
    }

    @Test
    void a_speed_that_cannot_be_read_is_restored_to_the_default() {
        MemoryPointerSpeed system = new MemoryPointerSpeed(UNKNOWN_SPEED);
        GlfwPointerSpeed speed = new GlfwPointerSpeed(system, null);

        speed.onFocusChanged(true);
        speed.writeSpeed(CHANGED_SPEED);
        speed.onFocusChanged(false);

        Assertions.assertEquals(SystemPointerSpeed.DEFAULT_SPEED, system.speed);
    }

    @Test
    void the_close_of_the_work_scope_gives_the_system_its_own_speed_back_for_good() {
        MemoryPointerSpeed system = new MemoryPointerSpeed(OWN_SPEED);
        GlfwPointerSpeed speed;

        try (WorkService work = WorkService.create(WorkSettings.createDefault())) {
            speed = new GlfwPointerSpeed(system, work.getRoot());

            speed.onFocusChanged(true);
            speed.writeSpeed(CHANGED_SPEED);

            Assertions.assertEquals(CHANGED_SPEED, speed.readSpeed());
        }

        Assertions.assertEquals(OWN_SPEED, speed.readSpeed());

        speed.writeSpeed(LATER_CHANGED_SPEED);
        speed.onFocusChanged(true);

        Assertions.assertEquals(OWN_SPEED, speed.readSpeed());
    }

    @Test
    void the_end_of_the_jvm_gives_the_system_its_own_speed_back(@TempDir @NotNull Path directory) throws IOException, InterruptedException {
        Path file = Files.writeString(directory.resolve("speed.txt"), Integer.toString(OWN_SPEED));
        String java = ProcessHandle.current().info().command().orElseThrow();
        Process process = new ProcessBuilder(java, "-cp", System.getProperty("java.class.path"), PointerSpeedShutdownScenario.class.getName(),
                                             file.toString()).inheritIO().start();

        try {
            Assertions.assertTrue(process.waitFor(PROCESS_SECONDS, TimeUnit.SECONDS));
        } finally {
            process.destroyForcibly();
        }

        Assertions.assertEquals(PointerSpeedShutdownScenario.CHANGED_SPEED, process.exitValue());
        Assertions.assertEquals(Integer.toString(OWN_SPEED), Files.readString(file));
    }
}
