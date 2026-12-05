package org.fogofwarlabs.sc4j.engine.command;

import org.jetbrains.annotations.NotNull;

/**
 * Holds the decoded payload of one command of a {@link SurrenderCommandType}: it has none, the issuing player surrenders. Every command is the
 * shared {@link #INSTANCE}.
 */
public final class SurrenderCommand {
    /**
     * The surrender command.
     */
    public static final @NotNull SurrenderCommand INSTANCE = new SurrenderCommand();

    private SurrenderCommand() {
    }
}
