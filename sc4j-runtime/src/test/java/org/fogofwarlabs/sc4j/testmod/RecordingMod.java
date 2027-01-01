package org.fogofwarlabs.sc4j.testmod;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.GameSetupCodec;
import org.fogofwarlabs.sc4j.engine.mod.Mod;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModRegistration;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat;
import org.fogofwarlabs.sc4j.engine.save.EngineSaveFormat;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * A test mod that registers a unit pool capacity of {@value #UNIT_LIMIT}, the {@link RecordingTask} as a task when its setting
 * {@value #HEADLESS_SETTING} is on, and the engine replay and save formats (no command types, no factions or options), and writes
 * {@value #CLOSED_FILE} into its storage when it is closed. Its package lies outside the protected engine packages; the runtime loads it from the
 * test jar.
 */
public final class RecordingMod implements Mod {
    /**
     * The storage file written by {@link #close()}.
     */
    public static final @NotNull String CLOSED_FILE = "closed.txt";

    /**
     * The boolean setting that registers the mod's task when it is on.
     */
    public static final @NotNull String HEADLESS_SETTING = "headlessCapable";

    /**
     * The unit pool capacity the mod registers for its games.
     */
    public static final int UNIT_LIMIT = 12;

    private @Nullable LocalFile closedFile;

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
        this.closedFile = context.getFiles().getFile(CLOSED_FILE);

        registration.addIdentityData(context.getManifest().getId().getBytes(StandardCharsets.UTF_8));
        registration.getGameDefinition().setPoolCapacity(Unit.KIND, UNIT_LIMIT);

        if (context.getSettings().get(SettingKey.of(HEADLESS_SETTING, Boolean.class))) {
            registration.registerTask(new TestTask(new RecordingTask()));
        }

        CommandRegistry<CommandType<?>> commands = new CommandRegistry<>(0);
        GameSetupCodec setupCodec = new GameSetupCodec(List.of(), List.of());

        commands.freeze();
        registration.registerReplayFormat(fileContext -> new EngineReplayFormat(fileContext.getIdentity(), commands, setupCodec));
        registration.registerSaveFormat(fileContext -> new EngineSaveFormat(fileContext.getIdentity(), setupCodec));
    }

    /**
     * Releases what {@link #load} opened, in reverse order.
     */
    @Override
    public void close() {
        LocalFile closed = this.closedFile;

        if (closed == null) {
            return;
        }

        try {
            closed.writeText("closed");
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }
}
