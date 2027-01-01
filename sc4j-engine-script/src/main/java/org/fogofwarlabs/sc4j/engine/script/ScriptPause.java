package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Represents a pause of the code of a debuggable machine ({@link ScriptDebugger}): why it paused and the frames of the paused code. The
 * frames are valid until the code resumes.
 */
public final class ScriptPause {
    /**
     * The reasons of a pause.
     */
    public enum Reason {
        /**
         * The code reached an active breakpoint.
         */
        BREAKPOINT(0),
        /**
         * A step ended.
         */
        STEP(1),
        /**
         * The owner requested the pause ({@link ScriptDebugger#requestPause()}).
         */
        PAUSE_REQUEST(2),
        /**
         * The code ran a {@code debugger} statement.
         */
        DEBUGGER_STATEMENT(3),
        /**
         * The code threw an error.
         */
        EXCEPTION(4);

        /**
         * Finds the reason of a code of the debug build.
         *
         * @param code the code, one of the {@code SC4J_PAUSE} constants of {@code sc4j-debugger.c}
         * @return the reason
         * @throws IllegalArgumentException if no reason has the code
         */
        static @NotNull Reason findReason(int code) {
            for (Reason reason : values()) {
                if (reason.code == code) {
                    return reason;
                }
            }

            throw Exceptions.newIllegalArgumentException("No pause reason has the code {0}", code);
        }


        private final int code;

        Reason(int code) {
            this.code = code;
        }
    }


    private final @NotNull Reason reason;
    private final @Nullable ScriptBreakpoint breakpoint;
    private final @Nullable ScriptDebugValue exception;

    private final @NotNull List<@NotNull ScriptDebugFrame> frames;
    private volatile boolean ended;

    /**
     * Creates a {@link ScriptPause} instance without frames.
     *
     * @param reason     the reason
     * @param breakpoint the breakpoint the code reached, or {@code null}
     * @param exception  the thrown value of an exception pause, or {@code null}
     */
    ScriptPause(@NotNull Reason reason, @Nullable ScriptBreakpoint breakpoint, @Nullable ScriptDebugValue exception) {
        this.reason     = reason;
        this.breakpoint = breakpoint;
        this.exception  = exception;

        this.frames = new ArrayList<>();
        this.ended  = false;
    }

    /**
     * @return the reason of the pause
     */
    public @NotNull Reason getReason() {
        return this.reason;
    }

    /**
     * @return the breakpoint the code reached, or {@code null} if the pause has another reason
     */
    public @Nullable ScriptBreakpoint findBreakpoint() {
        return this.breakpoint;
    }

    /**
     * @return the thrown value of an exception pause, or {@code null} if the pause has another reason
     */
    public @Nullable ScriptDebugValue findException() {
        return this.exception;
    }

    /**
     * @return the frames of the paused code whose files the debugger does not skip, innermost first
     */
    public @NotNull List<@NotNull ScriptDebugFrame> getFrames() {
        return Collections.unmodifiableList(this.frames);
    }

    /**
     * @return {@code true} if the code resumed after the pause, {@code false} otherwise
     */
    public boolean isEnded() {
        return this.ended;
    }

    void addFrame(@NotNull ScriptDebugFrame frame) {
        this.frames.add(frame);
    }

    void end() {
        this.ended = true;
    }
}
