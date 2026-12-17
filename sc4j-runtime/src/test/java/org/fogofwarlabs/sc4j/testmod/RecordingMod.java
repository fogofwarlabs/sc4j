package org.fogofwarlabs.sc4j.testmod;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.GameSetupCodec;
import org.fogofwarlabs.sc4j.engine.mod.*;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat;
import org.fogofwarlabs.sc4j.engine.save.EngineSaveFormat;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * A test mod that registers a unit pool capacity of {@value #UNIT_LIMIT}, the {@link RecordingTask} as a headless task when its setting
 * {@value #HEADLESS_SETTING} is on, the engine replay and save formats (no command types, no factions or options) and the tool
 * {@value #ECHO_TOOL}, and writes {@value #CLOSED_FILE} into its storage when it is closed. Its package lies outside the protected engine
 * packages; the runtime loads it from the test jar.
 */
public final class RecordingMod implements Mod {
    /**
     * The storage file written by {@link #close()}.
     */
    public static final @NotNull String CLOSED_FILE = "closed.txt";

    /**
     * The boolean setting that registers the mod's headless task when it is on.
     */
    public static final @NotNull String HEADLESS_SETTING = "headlessCapable";

    /**
     * The unit pool capacity the mod registers for its games.
     */
    public static final int UNIT_LIMIT = 12;

    /**
     * The tool the mod registers: it writes its arguments into {@value #TOOL_FILE} and ends with their count as its status.
     */
    public static final @NotNull String ECHO_TOOL = "echo";
    /**
     * The storage file written by the {@value #ECHO_TOOL} tool.
     */
    public static final @NotNull String TOOL_FILE = "tool.txt";

    private @Nullable Path closedFile;

    /**
     * Creates a {@link RecordingMod} instance.
     */
    public RecordingMod() {
        this.closedFile = null;
    }

    /**
     * Opens and validates what the mod needs, such as external data and its version, and registers what the mod adds to the engine. The
     * registration is closed when this method returns; the context stays valid for the whole run ({@link ModRun#getContext()}).
     *
     * @param context      the manifest, settings, files, logger, translator, locale and arguments of the run
     * @param registration receives the mod's registrations
     */
    @Override
    public void load(@NotNull ModContext context, @NotNull ModRegistration registration) {
        this.closedFile = context.getFiles().resolve(CLOSED_FILE);

        registration.addIdentityData(context.getManifest().getId().getBytes(StandardCharsets.UTF_8));
        registration.getGameDefinition().setPoolCapacity(Unit.KIND, UNIT_LIMIT);

        if (context.getSettings().get(SettingKey.of(HEADLESS_SETTING, Boolean.class))) {
            registration.registerHeadlessTask(new TestTask(new RecordingTask()));
        }

        registration.registerTool(ECHO_TOOL, RecordingMod::echo);

        CommandRegistry<CommandType<?>> commands = new CommandRegistry<>(0);
        GameSetupCodec setupCodec = new GameSetupCodec(List.of(), List.of());

        commands.freeze();
        registration.registerReplayFormat(fileContext -> new EngineReplayFormat(fileContext.getIdentity(), commands, setupCodec));
        registration.registerSaveFormat(fileContext -> new EngineSaveFormat(fileContext.getIdentity(), setupCodec));
    }

    private static int echo(@NotNull ModRun run, @NotNull List<@NotNull String> arguments) throws ModException {
        try {
            Files.writeString(run.getContext().getFiles().resolve(TOOL_FILE), arguments + " " + run.getContext().getArguments());
        } catch (IOException exception) {
            throw ModException.create(exception, "The tool file cannot be written: {0}", exception.getMessage());
        }

        return arguments.size();
    }

    /**
     * Releases what {@link #load} opened, in reverse order.
     */
    @Override
    public void close() {
        Path closed = this.closedFile;

        if (closed == null) {
            return;
        }

        try {
            Files.writeString(closed, "closed");
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }
}
