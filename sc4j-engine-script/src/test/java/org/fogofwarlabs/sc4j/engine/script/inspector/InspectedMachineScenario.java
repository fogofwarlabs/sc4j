package org.fogofwarlabs.sc4j.engine.script.inspector;

import org.fogofwarlabs.sc4j.engine.script.ScriptDebugger;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.ScriptMachine;
import org.fogofwarlabs.sc4j.engine.script.ScriptMachineSettings;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Runs script files on a debuggable machine with an inspector on a free port, attached to the machine as a target; the files of
 * {@value #HOST_FOLDER} are the host's own code, which the debugger skips. The files are evaluated in their order, the main script last. The
 * pump runs the requests that wait, as a host does between the calls of the machine.
 */
final class InspectedMachineScenario implements AutoCloseable {
    static final @NotNull String MAIN_NAME = "main.js";
    static final @NotNull String TARGET_NAME = "Test machine";
    static final @NotNull String INSPECTOR_NAME = "Test inspector";
    static final @NotNull String HOST_FOLDER = "host/";

    private static final long SEED = 0x5C4A_2026_1207_0D7AL;

    /**
     * Represents the machine of the scenario as a target of the inspector.
     */
    static final class MachineTarget implements ScriptInspectorTarget {
        private final @NotNull String name;
        private final @NotNull ScriptDebugger debugger;
        private final @NotNull Map<String, String> sources;
        private final @NotNull List<ScriptInspectorContext> contexts;

        private MachineTarget(@NotNull String name, @NotNull ScriptDebugger debugger, @NotNull Map<String, String> sources,
                              @NotNull List<ScriptInspectorContext> contexts) {
            this.name     = name;
            this.debugger = debugger;
            this.sources  = sources;
            this.contexts = contexts;
        }

        /**
         * @return the name of the target, the title of its entry in the discovery list of DevTools
         */
        @Override
        public @NotNull String getName() {
            return this.name;
        }

        /**
         * @return the debugger of the machine
         */
        @Override
        public @NotNull ScriptDebugger getDebugger() {
            return this.debugger;
        }

        /**
         * @return the sources of the script files that DevTools lists and sets breakpoints in, by file name as the machine evaluated them
         */
        @Override
        public @NotNull Map<String, String> getSources() {
            return this.sources;
        }

        /**
         * @return the execution contexts of the console, the default one first; by default one context of the globals named after the target
         */
        @Override
        public @NotNull List<ScriptInspectorContext> getContexts() {
            return this.contexts.isEmpty() ? ScriptInspectorTarget.super.getContexts() : this.contexts;
        }

        /**
         * Tells whether a file belongs to the host's own code.
         *
         * @param fileName the file name, as the machine evaluated the file
         * @return {@code true} if the file is of the host's own code, {@code false} otherwise; by default {@code false}
         */
        @Override
        public boolean isHostFile(@NotNull String fileName) {
            return fileName.startsWith(HOST_FOLDER);
        }
    }

    /**
     * Starts a machine of a main script and other script files, whose console has the default context.
     *
     * @param namesAndSources the main script's text, then other file names and texts, alternating
     * @return the started scenario
     * @throws IOException     if the runtime cannot be opened or the inspector cannot start
     * @throws ScriptException if a script file fails
     */
    static @NotNull InspectedMachineScenario start(@NotNull String @NotNull ... namesAndSources) throws IOException, ScriptException {
        return start(List.of(), namesAndSources);
    }

    /**
     * Starts a machine of a main script and other script files.
     *
     * @param contexts        the execution contexts of the console, or none for the default context
     * @param namesAndSources the main script's text, then other file names and texts, alternating
     * @return the started scenario
     * @throws IOException     if the runtime cannot be opened or the inspector cannot start
     * @throws ScriptException if a script file fails
     */
    static @NotNull InspectedMachineScenario start(@NotNull List<ScriptInspectorContext> contexts, @NotNull String @NotNull ... namesAndSources) throws IOException, ScriptException {
        Map<String, String> sources = new LinkedHashMap<>();

        for (int index = 1; index < namesAndSources.length; index += 2) {
            sources.put(namesAndSources[index], namesAndSources[index + 1]);
        }

        sources.put(MAIN_NAME, namesAndSources[0]);

        return new InspectedMachineScenario(sources, contexts);
    }


    private final @NotNull ScriptMachine machine;
    private final @NotNull ScriptInspector inspector;
    private final @NotNull MachineTarget target;
    private final int port;

    private InspectedMachineScenario(@NotNull Map<String, String> sources, @NotNull List<ScriptInspectorContext> contexts) throws IOException, ScriptException {
        this.machine   = InspectorTestResources.requireScriptRuntime()
                                               .createMachine(new ScriptMachineSettings.Builder(SEED).setDebuggable(true).build());
        this.inspector = new ScriptInspector(INSPECTOR_NAME, InspectorTestResources.getWork());

        ScriptDebugger debugger = Objects.requireNonNull(this.machine.findDebugger());

        debugger.setSkippedFiles(name -> name.startsWith(HOST_FOLDER));

        try {
            for (Map.Entry<String, String> source : sources.entrySet()) {
                this.machine.run(source.getKey(), source.getValue());
            }

            this.target = new MachineTarget(TARGET_NAME, debugger, Map.copyOf(sources), contexts);
            this.port   = this.inspector.start(0);
        } catch (ScriptException | IOException | RuntimeException exception) {
            this.machine.close();

            throw exception;
        }

        this.inspector.attach(this.target);
    }

    @NotNull ScriptMachine getMachine() {
        return this.machine;
    }

    @NotNull ScriptInspector getInspector() {
        return this.inspector;
    }

    @NotNull MachineTarget getTarget() {
        return this.target;
    }

    int getPort() {
        return this.port;
    }


    /**
     * Runs the host's part between the calls of the machine: the requests that wait.
     */
    void pump() {
        this.inspector.runRequests();
    }

    /**
     * Calls the script's {@code onFrame}; an error that the call does not catch goes to the inspector as an exception.
     *
     * @param frame the frame
     * @return the error, or {@code null} if the call ended normally
     */
    @Nullable ScriptException runFrame(int frame) {
        try {
            this.machine.call("onFrame", frame);

            return null;
        } catch (ScriptException exception) {
            this.inspector.sendException(this.target, exception.getMessage(), exception.getScriptStack());

            return exception;
        }
    }

    /**
     * Connects a DevTools client whose waits run the pump.
     *
     * @return the connected client
     * @throws IOException          if the discovery list cannot be read
     * @throws InterruptedException if the thread is interrupted while it waits for the discovery list
     */
    @NotNull DevToolsClientScenario connect() throws IOException, InterruptedException {
        return DevToolsClientScenario.connect(this.port, this::pump);
    }

    /**
     * Connects a DevTools client whose waits run nothing, for requests that run within a pause.
     *
     * @return the connected client
     * @throws IOException          if the discovery list cannot be read
     * @throws InterruptedException if the thread is interrupted while it waits for the discovery list
     */
    @NotNull DevToolsClientScenario connectWithoutPump() throws IOException, InterruptedException {
        return DevToolsClientScenario.connect(this.port, () -> {
        });
    }


    /**
     * Stops the inspector and closes the machine.
     */
    @Override
    public void close() {
        this.inspector.stop();
        this.machine.close();
    }
}
