package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.base.prompt.UserPrompt;
import org.fogofwarlabs.sc4j.engine.client.audio.AudioDevice;
import org.fogofwarlabs.sc4j.engine.client.host.ClientHost;
import org.fogofwarlabs.sc4j.engine.client.host.ClientUserPrompt;
import org.fogofwarlabs.sc4j.engine.client.host.HostWindow;
import org.fogofwarlabs.sc4j.engine.client.host.WindowSettings;
import org.fogofwarlabs.sc4j.engine.client.platform.ClientPlatform;
import org.fogofwarlabs.sc4j.engine.client.platform.HeadlessPlatform;
import org.fogofwarlabs.sc4j.engine.client.platform.PlatformExtras;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.video.VideoDecoder;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundCodecs;
import org.fogofwarlabs.sc4j.engine.resource.text.OutlineFontReader;
import org.fogofwarlabs.sc4j.engine.script.inspector.DevToolsClientScenario;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * Tests the main loop of a client while its window is minimized.
 */
final class MinimizedClientTest {
    private static final int VISIBLE_UPDATES = 3;
    private static final int HIDDEN_WAITS = 20;
    private static final int HIDDEN_LIMIT = 1000;

    /**
     * Counts its updates and draws, minimizes the window after its first updates once a condition is {@code true}, and ends the client once the
     * window is restored, or after {@value #HIDDEN_LIMIT} updates in the minimized window.
     */
    private static final class CountingScene implements ClientScene {
        private final @NotNull MinimizingPlatform platform;
        private final @NotNull Predicate<@NotNull SceneClient> minimizing;

        private @Nullable SceneClient client;

        private int hiddenUpdates;
        private int hiddenDraws;
        private int visibleUpdates;

        private CountingScene(@NotNull MinimizingPlatform platform, @NotNull Predicate<@NotNull SceneClient> minimizing) {
            this.platform   = platform;
            this.minimizing = minimizing;

            this.client = null;

            this.hiddenUpdates  = 0;
            this.hiddenDraws    = 0;
            this.visibleUpdates = 0;
        }

        @Override
        public void open(@NotNull SceneClient context) {
            this.client = context;
        }

        @Override
        public void update(long time) {
            SceneClient current = Objects.requireNonNull(this.client);

            if (this.platform.minimized) {
                this.hiddenUpdates++;

                if (this.hiddenUpdates >= HIDDEN_LIMIT) {
                    current.requestQuit();
                }

                return;
            }

            this.visibleUpdates++;

            if (this.hiddenUpdates > 0) {
                current.requestQuit();
            } else if (this.visibleUpdates >= VISIBLE_UPDATES && this.minimizing.test(current)) {
                this.platform.minimized = true;
            }
        }

        @Override
        public void draw(@NotNull Canvas surface) {
            // The scene minimizes the window during the update of a frame that is still drawn.
            if (this.platform.minimized && this.hiddenUpdates > 0) {
                this.hiddenDraws++;
            }
        }

        @Override
        public void close() {
        }
    }

    /**
     * Runs a headless client whose window has no framebuffer while it is minimized; the host restores it after {@value #HIDDEN_WAITS} waits for
     * window events.
     */
    private static final class MinimizingPlatform implements ClientPlatform {
        private final @NotNull HeadlessPlatform headless;

        private boolean minimized;
        private int waits;

        private MinimizingPlatform() {
            this.headless = new HeadlessPlatform();

            this.minimized = false;
            this.waits     = 0;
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
            ClientHost host = this.headless.createHost();

            return new ClientHost() {
                @Override
                public double getTime() {
                    return host.getTime();
                }

                @Override
                public @NotNull HostWindow createWindow(@NotNull WindowSettings settings) {
                    return MinimizingPlatform.this.wrap(host.createWindow(settings));
                }

                @Override
                public void pollEvents() {
                    host.pollEvents();
                }

                @Override
                public void waitEvents(double timeoutSeconds) {
                    MinimizingPlatform.this.waits++;
                    MinimizingPlatform.this.minimized = MinimizingPlatform.this.waits < HIDDEN_WAITS;
                }

                @Override
                public void close() {
                    host.close();
                }
            };
        }

        @Override
        public @NotNull AudioDevice openAudio() {
            return this.headless.openAudio();
        }

        private @NotNull HostWindow wrap(@NotNull HostWindow window) {
            InvocationHandler handler = (proxy, method, arguments) -> {
                if (this.minimized && method.getName().startsWith("getFramebuffer")) {
                    return 0;
                }

                try {
                    return method.invoke(window, arguments);
                } catch (InvocationTargetException exception) {
                    throw exception.getCause();
                }
            };

            return (HostWindow) Proxy.newProxyInstance(HostWindow.class.getClassLoader(), new Class<?>[]{HostWindow.class}, handler);
        }
    }

    private static @NotNull DevToolsClientScenario connectProgram(@NotNull SceneClient client) {
        int port = URI.create(Objects.requireNonNull(client.findControl()).getSocketUrl()).getPort();

        try {
            return DevToolsClientScenario.connect(port, () -> {
            });
        } catch (IOException exception) {
            return Assertions.fail(exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();

            return Assertions.fail(exception);
        }
    }

    @Test
    void run_should_update_the_scene_without_drawing_while_the_window_is_minimized(@TempDir @NotNull Path storage) throws ModException, IOException {
        MinimizingPlatform platform = new MinimizingPlatform();
        CountingScene scene = new CountingScene(platform, client -> true);

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of())) {
            ClientShell.run(platform, host.getRun(), LaunchRequest.CLIENT, client -> scene,
                            new ClientUserPrompt(UserPrompt.unavailable(), Runnable::run));
        }

        Assertions.assertEquals(HIDDEN_WAITS, platform.waits);
        Assertions.assertEquals(HIDDEN_WAITS, scene.hiddenUpdates);
        Assertions.assertEquals(0, scene.hiddenDraws);
        Assertions.assertEquals(VISIBLE_UPDATES + 1, scene.visibleUpdates);
    }

    @Test
    void run_should_wait_while_an_advance_of_a_minimized_client_is_pending(@TempDir @NotNull Path storage) throws ModException, IOException {
        MinimizingPlatform platform = new MinimizingPlatform();
        CountingScene scene = new CountingScene(platform, client -> client.getDriver().getWait(false) == FrameDriver.Wait.NONE);
        LaunchRequest request = new LaunchRequest.Builder().setControlPort(0).build();

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of())) {
            ClientShell.run(platform, host.getRun(), request, client -> {
                connectProgram(client).post("Game.advance", Map.of("ticks", 1));

                return scene;
            }, new ClientUserPrompt(UserPrompt.unavailable(), Runnable::run));
        }

        Assertions.assertEquals(HIDDEN_WAITS, scene.hiddenUpdates, "each frame waits for window events");
    }
}
