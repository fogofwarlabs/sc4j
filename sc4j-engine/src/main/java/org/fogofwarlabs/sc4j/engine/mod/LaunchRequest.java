package org.fogofwarlabs.sc4j.engine.mod;

import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;

/**
 * Describes what a mod's run is asked to start: the mod's client on a window or a task ({@link ModTask}), a replay to play, a
 * game to join, the values of the launch options the mod declares for its client ({@link ModRegistration#registerLaunchOptions}), the input
 * script that feeds the client's input ({@link org.fogofwarlabs.sc4j.engine.client.input.InputScript}), the port on which an external program can
 * control the client, and whether the client runs without showing its window and without sound. What the run is given is the separate
 * {@link ModRun}.
 */
public final class LaunchRequest {
    /**
     * The request of a run with a window that starts at the mod's first scene.
     */
    public static final @NotNull LaunchRequest CLIENT = new Builder().build();

    /**
     * Builds {@link LaunchRequest} instances.
     */
    public static final class Builder {
        private @Nullable String task;
        private @Nullable ReplayRequest replay;
        private @Nullable JoinTarget join;
        private @NotNull SettingValues options;
        private @Nullable Path inputScript;
        private @Nullable Integer controlPort;
        private boolean hidden;

        /**
         * Creates a {@link Builder} instance of a run with a shown window, without replay, game to join, launch options, input script and control
         * port.
         */
        public Builder() {
            this.task        = null;
            this.replay      = null;
            this.join        = null;
            this.options     = SettingValues.createEmpty();
            this.inputScript = null;
            this.controlPort = null;
            this.hidden      = false;
        }

        /**
         * Sets the task to run instead of the client.
         *
         * @param task the name of the task ({@link ModTask#getName()}), or {@code null} to run the client
         * @return this instance for chaining
         */
        public @NotNull Builder setTask(@Nullable String task) {
            this.task = task;

            return this;
        }

        /**
         * Sets the replay to play.
         *
         * @param replay the replay, or {@code null} for none
         * @return this instance for chaining
         */
        public @NotNull Builder setReplay(@Nullable ReplayRequest replay) {
            this.replay = replay;

            return this;
        }

        /**
         * Sets the game to join.
         *
         * @param join the game, or {@code null} for none
         * @return this instance for chaining
         */
        public @NotNull Builder setJoin(@Nullable JoinTarget join) {
            this.join = join;

            return this;
        }

        /**
         * Sets the values of the client's launch options, for example read from the command line by the mod host
         * ({@link org.fogofwarlabs.sc4j.engine.mod.host.ModHost#readLaunchOptions}).
         *
         * @param options the values of the launch options
         * @return this instance for chaining
         */
        public @NotNull Builder setOptions(@NotNull SettingValues options) {
            this.options = options;

            return this;
        }

        /**
         * Sets the input script that feeds the client's input from its first frame on; a task has no input and ignores it.
         *
         * @param inputScript the script file ({@link org.fogofwarlabs.sc4j.engine.client.input.InputScript#load}), or {@code null} for none
         * @return this instance for chaining
         */
        public @NotNull Builder setInputScript(@Nullable Path inputScript) {
            this.inputScript = inputScript;

            return this;
        }

        /**
         * Sets the local port on which an external program can control the client ({@link org.fogofwarlabs.sc4j.engine.app.control.ClientControl}); a
         * task has no client and ignores it.
         *
         * @param controlPort the port, {@code 0} for a free port, or {@code null} for a client without a control
         * @return this instance for chaining
         */
        public @NotNull Builder setControlPort(@Nullable Integer controlPort) {
            this.controlPort = controlPort;

            return this;
        }

        /**
         * Sets whether the client runs without showing its window and without sound; a task has neither and ignores it.
         *
         * @param hidden whether the client is hidden
         * @return this instance for chaining
         */
        public @NotNull Builder setHidden(boolean hidden) {
            this.hidden = hidden;

            return this;
        }

        /**
         * Builds a {@link LaunchRequest} instance with the parts set.
         *
         * @return the created {@link LaunchRequest} instance
         */
        public @NotNull LaunchRequest build() {
            return new LaunchRequest(this.task, this.replay, this.join, this.options, this.inputScript, this.controlPort, this.hidden);
        }
    }


    private final @Nullable String task;
    private final @Nullable ReplayRequest replay;
    private final @Nullable JoinTarget join;
    private final @NotNull SettingValues options;
    private final @Nullable Path inputScript;
    private final @Nullable Integer controlPort;
    private final boolean hidden;

    /**
     * Creates a {@link LaunchRequest} instance.
     *
     * @param task        the name of the task to run, or {@code null} for the client
     * @param replay      the replay to play, or {@code null}
     * @param join        the game to join, or {@code null}
     * @param options     the values of the client's launch options
     * @param inputScript the input script of the client, or {@code null}
     * @param controlPort the control port of the client, or {@code null}
     * @param hidden      whether the client is hidden
     */
    private LaunchRequest(@Nullable String task, @Nullable ReplayRequest replay, @Nullable JoinTarget join, @NotNull SettingValues options,
                          @Nullable Path inputScript, @Nullable Integer controlPort, boolean hidden) {
        this.task        = task;
        this.replay      = replay;
        this.join        = join;
        this.options     = options;
        this.inputScript = inputScript;
        this.controlPort = controlPort;
        this.hidden      = hidden;
    }

    /**
     * @return the name of the task to run, or {@code null} to run the client
     */
    public @Nullable String findTask() {
        return this.task;
    }

    /**
     * @return {@code true} if the run is a task without window, audio and input, {@code false} if it runs the client
     */
    public boolean isHeadless() {
        return this.task != null;
    }

    /**
     * @return the replay to play with its format, or {@code null} when none was requested
     */
    public @Nullable ReplayRequest findReplay() {
        return this.replay;
    }

    /**
     * @return the game to join, or {@code null} when none was requested
     */
    public @Nullable JoinTarget findJoin() {
        return this.join;
    }

    /**
     * @return the values of the client's launch options, read by typed key; empty when the mod declares none or the run is no client run
     */
    public @NotNull SettingValues getOptions() {
        return this.options;
    }

    /**
     * @return {@code true} if an input script of the command line feeds the client's input, {@code false} otherwise
     */
    public boolean isInputScripted() {
        return this.inputScript != null;
    }

    /**
     * @return the input script file that feeds the client's input, or {@code null} when none was requested
     */
    public @Nullable Path findInputScript() {
        return this.inputScript;
    }

    /**
     * @return the control port of the client, {@code 0} for a free port, or {@code null} if none was requested
     */
    public @Nullable Integer findControlPort() {
        return this.controlPort;
    }

    /**
     * @return {@code true} if the client runs without showing its window and without sound, {@code false} otherwise
     */
    public boolean isHidden() {
        return this.hidden;
    }
}
