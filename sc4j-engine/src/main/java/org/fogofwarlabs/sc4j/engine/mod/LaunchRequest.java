package org.fogofwarlabs.sc4j.engine.mod;

import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;

/**
 * Describes what a mod's run is asked to start: the mod's client on a window or a headless task ({@link HeadlessTask}), a replay to play, a
 * game to join, the values of the launch options the mod declares for its client ({@link ModRegistration#registerLaunchOptions}) and the input
 * script that feeds the client's input ({@link org.fogofwarlabs.sc4j.engine.client.input.InputScript}). What the run is given is the separate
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

        /**
         * Creates a {@link Builder} instance of a run with a window, without replay, game to join, launch options and input script.
         */
        public Builder() {
            this.task        = null;
            this.replay      = null;
            this.join        = null;
            this.options     = SettingValues.createEmpty();
            this.inputScript = null;
        }

        /**
         * Sets the headless task to run instead of the client.
         *
         * @param task the name of the task ({@link HeadlessTask#getName()}), or {@code null} to run the client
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
         * Sets the input script that feeds the client's input from its first frame on; a headless task has no input and ignores it.
         *
         * @param inputScript the script file ({@link org.fogofwarlabs.sc4j.engine.client.input.InputScript#load}), or {@code null} for none
         * @return this instance for chaining
         */
        public @NotNull Builder setInputScript(@Nullable Path inputScript) {
            this.inputScript = inputScript;

            return this;
        }

        /**
         * Builds a {@link LaunchRequest} instance with the parts set.
         *
         * @return the created {@link LaunchRequest} instance
         */
        public @NotNull LaunchRequest build() {
            return new LaunchRequest(this.task, this.replay, this.join, this.options, this.inputScript);
        }
    }


    private final @Nullable String task;
    private final @Nullable ReplayRequest replay;
    private final @Nullable JoinTarget join;
    private final @NotNull SettingValues options;
    private final @Nullable Path inputScript;

    /**
     * Creates a {@link LaunchRequest} instance.
     *
     * @param task        the name of the headless task to run, or {@code null} for the client
     * @param replay      the replay to play, or {@code null}
     * @param join        the game to join, or {@code null}
     * @param options     the values of the client's launch options
     * @param inputScript the input script of the client, or {@code null}
     */
    private LaunchRequest(@Nullable String task, @Nullable ReplayRequest replay, @Nullable JoinTarget join, @NotNull SettingValues options,
                          @Nullable Path inputScript) {
        this.task        = task;
        this.replay      = replay;
        this.join        = join;
        this.options     = options;
        this.inputScript = inputScript;
    }

    /**
     * @return the name of the headless task to run, or {@code null} to run the client
     */
    public @Nullable String getTask() {
        return this.task;
    }

    /**
     * @return {@code true} if the run is a headless task without window, audio and input, {@code false} if it runs the client
     */
    public boolean isHeadless() {
        return this.task != null;
    }

    /**
     * @return the replay to play with its format, or {@code null} when none was requested
     */
    public @Nullable ReplayRequest getReplay() {
        return this.replay;
    }

    /**
     * @return the game to join, or {@code null} when none was requested
     */
    public @Nullable JoinTarget getJoin() {
        return this.join;
    }

    /**
     * @return the values of the client's launch options, read by typed key; values of the empty schema when the mod declares none or the run is no client run
     */
    public @NotNull SettingValues getOptions() {
        return this.options;
    }

    /**
     * @return the input script file that feeds the client's input, or {@code null} when none was requested
     */
    public @Nullable Path getInputScript() {
        return this.inputScript;
    }
}
