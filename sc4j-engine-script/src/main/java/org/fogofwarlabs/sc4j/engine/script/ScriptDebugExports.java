package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.engine.script.wasmtime.WasmtimeFunction;
import org.fogofwarlabs.sc4j.engine.script.wasmtime.WasmtimeInstance;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the exports of the debugger of the debug build in one store ({@code sc4j-host.c}).
 */
final class ScriptDebugExports {
    final @NotNull WasmtimeFunction enable;
    final @NotNull WasmtimeFunction setStep;
    final @NotNull WasmtimeFunction pauseOnExceptions;
    final @NotNull WasmtimeFunction activateBreakpoints;
    final @NotNull WasmtimeFunction updateFiles;
    final @NotNull WasmtimeFunction addBreakpoint;
    final @NotNull WasmtimeFunction removeBreakpoint;
    final @NotNull WasmtimeFunction clear;

    final @NotNull WasmtimeFunction getFrames;
    final @NotNull WasmtimeFunction getScope;
    final @NotNull WasmtimeFunction setScope;
    final @NotNull WasmtimeFunction findLine;
    final @NotNull WasmtimeFunction getEval;
    final @NotNull WasmtimeFunction getException;

    /**
     * Creates a {@link ScriptDebugExports} instance with the exports of an instance of the debug build.
     *
     * @param instance the instance
     * @throws IllegalArgumentException if the instance lacks an export of the debugger
     */
    ScriptDebugExports(@NotNull WasmtimeInstance instance) {
        this.enable              = instance.getFunction("sc4j_debug_enable");
        this.setStep             = instance.getFunction("sc4j_debug_set_step");
        this.pauseOnExceptions   = instance.getFunction("sc4j_debug_pause_on_exceptions");
        this.activateBreakpoints = instance.getFunction("sc4j_debug_activate_breakpoints");
        this.updateFiles         = instance.getFunction("sc4j_debug_update_files");
        this.addBreakpoint       = instance.getFunction("sc4j_debug_add_breakpoint");
        this.removeBreakpoint    = instance.getFunction("sc4j_debug_remove_breakpoint");
        this.clear               = instance.getFunction("sc4j_debug_clear");

        this.getFrames    = instance.getFunction("sc4j_debug_get_frames");
        this.getScope     = instance.getFunction("sc4j_debug_get_scope");
        this.setScope     = instance.getFunction("sc4j_debug_set_scope");
        this.findLine     = instance.getFunction("sc4j_debug_find_line");
        this.getEval      = instance.getFunction("sc4j_debug_get_eval");
        this.getException = instance.getFunction("sc4j_debug_get_exception");
    }
}
