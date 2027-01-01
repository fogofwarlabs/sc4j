package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.permission.PermissionDeniedException;
import org.fogofwarlabs.sc4j.base.permission.PermissionStatus;
import org.fogofwarlabs.sc4j.base.prompt.UserPrompt;
import org.fogofwarlabs.sc4j.base.work.NoWaitSection;
import org.fogofwarlabs.sc4j.engine.client.audio.AudioDevice;
import org.fogofwarlabs.sc4j.engine.client.host.ClientHost;
import org.fogofwarlabs.sc4j.engine.client.host.ClientUserPrompt;
import org.fogofwarlabs.sc4j.engine.client.platform.ClientPlatform;
import org.fogofwarlabs.sc4j.engine.client.platform.HeadlessHostWindow;
import org.fogofwarlabs.sc4j.engine.client.platform.HeadlessPlatform;
import org.fogofwarlabs.sc4j.engine.client.platform.PlatformExtras;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.video.VideoDecoder;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundCodecs;
import org.fogofwarlabs.sc4j.engine.resource.text.OutlineFontReader;
import org.fogofwarlabs.sc4j.manifest.settings.DisplayMode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the frame loop of a client in a headless window: how it ends when the user closes the window, and that nothing waits inside a frame, neither
 * for a background task nor for an answer of the user.
 */
@Timeout(60)
final class ClientShellTest {
    /**
     * Runs a step in every update until the client ends; it may keep its window open.
     */
    private static final class SteppedScene implements ClientScene {
        /**
         * Runs in the update of a frame.
         */
        @FunctionalInterface
        private interface Step {
            void run(int frame, @NotNull SceneClient client, @NotNull HeadlessHostWindow window) throws IOException;
        }

        private final boolean keepingOpen;
        private final @NotNull Step step;

        private @Nullable SceneClient client;
        private int frames;
        private int closeRequests;

        private SteppedScene(boolean keepingOpen, @NotNull Step step) {
            this.keepingOpen = keepingOpen;
            this.step        = step;

            this.client        = null;
            this.frames        = 0;
            this.closeRequests = 0;
        }

        @Override
        public void open(@NotNull SceneClient context) {
            this.client = context;
        }

        @Override
        public void update(long time) {
            SceneClient current = this.client;

            Assertions.assertNotNull(current);

            this.frames++;

            Assertions.assertDoesNotThrow(() -> this.step.run(this.frames, current, (HeadlessHostWindow) current.getDisplay().getWindow()));
        }

        @Override
        public void draw(@NotNull Canvas surface) {
        }

        @Override
        public boolean handleCloseRequest() {
            this.closeRequests++;

            return this.keepingOpen;
        }

        @Override
        public void close() {
        }
    }

    /**
     * A headless platform that counts the opened sound outputs.
     */
    private static final class CountingPlatform implements ClientPlatform {
        private final @NotNull HeadlessPlatform headless;

        private int openedAudioDevices;

        private CountingPlatform() {
            this.headless = new HeadlessPlatform();

            this.openedAudioDevices = 0;
        }

        @Override
        public @NotNull String getName() {
            return this.headless.getName();
        }

        @Override
        public @NotNull SoundCodecs getSoundCodecs() {
            return this.headless.getSoundCodecs();
        }

        @Override
        public @NotNull VideoDecoder getVideoDecoder() {
            return this.headless.getVideoDecoder();
        }

        @Override
        public @NotNull OutlineFontReader getOutlineFontReader() {
            return this.headless.getOutlineFontReader();
        }

        @Override
        public @NotNull PlatformExtras getExtras() {
            return this.headless.getExtras();
        }

        @Override
        public @NotNull ClientHost createHost() {
            return this.headless.createHost();
        }

        @Override
        public @NotNull AudioDevice openAudio() {
            this.openedAudioDevices++;

            return this.headless.openAudio();
        }
    }

    private static void run(@NotNull Path directory, @NotNull SteppedScene scene) throws IOException, ModException {
        run(directory, new HeadlessPlatform(), LaunchRequest.CLIENT, scene);
    }

    private static void run(@NotNull Path directory, @NotNull ClientPlatform platform, @NotNull LaunchRequest request,
                            @NotNull SteppedScene scene) throws IOException, ModException {
        try (ModHost host = ClientLaunchScenario.openHost(directory, List.of())) {
            ClientShell.run(platform, host.getRun(), request, client -> scene,
                            new ClientUserPrompt(UserPrompt.unavailable(), Runnable::run));
        }
    }


    @Test
    void run_should_end_when_the_window_is_closed(@TempDir @NotNull Path directory) throws IOException, ModException {
        SteppedScene scene = new SteppedScene(false, (frame, client, window) -> window.requestClose());

        run(directory, scene);

        Assertions.assertEquals(1, scene.frames);
        Assertions.assertEquals(1, scene.closeRequests);
    }

    @Test
    void run_should_show_the_window_and_open_the_sound_unless_the_request_hides_the_client(@TempDir @NotNull Path directory) throws IOException, ModException {
        List<Boolean> shown = new ArrayList<>();
        List<DisplayMode> modes = new ArrayList<>();
        SteppedScene.Step step = (frame, client, window) -> {
            client.getDisplay().setDisplayMode(DisplayMode.FULLSCREEN);
            shown.add(window.isShown());
            modes.add(window.findDisplayMode());
            client.requestQuit();
        };

        CountingPlatform shownPlatform = new CountingPlatform();
        CountingPlatform hiddenPlatform = new CountingPlatform();

        run(directory, shownPlatform, LaunchRequest.CLIENT, new SteppedScene(false, step));
        run(directory, hiddenPlatform, new LaunchRequest.Builder().setHidden(true).build(), new SteppedScene(false, step));

        Assertions.assertEquals(List.of(true, false), shown);
        Assertions.assertEquals(List.of(DisplayMode.FULLSCREEN, DisplayMode.WINDOWED), modes);
        Assertions.assertEquals(1, shownPlatform.openedAudioDevices);
        Assertions.assertEquals(0, hiddenPlatform.openedAudioDevices);
    }

    @Test
    void run_should_go_on_while_the_scene_keeps_the_window_open(@TempDir @NotNull Path directory) throws IOException, ModException {
        SteppedScene scene = new SteppedScene(true, (frame, client, window) -> {
            switch (frame) {
                case 1, 3 -> window.requestClose();
                case 5 -> client.requestQuit();
                default -> {
                }
            }
        });

        run(directory, scene);

        Assertions.assertEquals(5, scene.frames);
        Assertions.assertEquals(2, scene.closeRequests, "a client that quits asks no scene");
    }

    @Test
    void tasks_of_the_frame_lane_should_run_on_the_frame_thread_inside_the_loop(@TempDir @NotNull Path directory) throws IOException, ModException {
        List<Thread> threads = new ArrayList<>();
        List<Boolean> waitsRefused = new ArrayList<>();
        SteppedScene scene = new SteppedScene(false, (frame, client, window) -> {
            if (frame == 1) {
                client.getWork().getBackground().supply("load", () -> "loaded").thenAcceptAsync(text -> {
                    threads.add(Thread.currentThread());
                    waitsRefused.add(NoWaitSection.isActive());
                    client.requestQuit();
                }, client.getFrameLane());
            }
        });

        run(directory, scene);

        Assertions.assertEquals(List.of(Thread.currentThread()), threads);
        Assertions.assertEquals(List.of(true), waitsRefused);
    }

    @Test
    void a_file_nobody_allowed_should_be_refused_inside_the_loop_without_a_question(@TempDir @NotNull Path directory) throws IOException,
                                                                                                                             ModException {
        Path file = Files.writeString(directory.resolve("file.txt"), "contents");
        List<PermissionStatus> statuses = new ArrayList<>();
        SteppedScene scene = new SteppedScene(false, (frame, client, window) -> {
            ModContext context = client.getRun().getContext();
            LocalFile outside = context.getFiles().getFile(file.toString());

            Assertions.assertThrows(PermissionDeniedException.class, outside::readText);
            statuses.add(context.getPermissions().getStatus(Permission.ofReadFile(file.toString())));
            client.requestQuit();
        });

        run(directory.resolve("install"), scene);

        Assertions.assertEquals(List.of(PermissionStatus.UNDECIDED), statuses);
    }
}
