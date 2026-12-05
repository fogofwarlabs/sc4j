package org.fogofwarlabs.sc4j.testmod;

import org.fogofwarlabs.sc4j.engine.mod.*;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.translate.Translation;
import org.fogofwarlabs.sc4j.translate.TranslationRequest;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * A test mod on the engine-only path without a client: it registers a headless runner, which writes {@value #RUN_FILE} into its storage (the
 * launch's headless flag, identity, whether it offers Beacon.Link, which the runner does not open, and the value of its
 * {@value #GAME_FOLDER_SETTING} setting) and {@value #TRANSLATION_FILE} (the status of its translator's answer to {@value #TRANSLATED_TEXT})
 * when its {@value RecordingMod#HEADLESS_SETTING} setting is on, and nothing to run otherwise. It registers no first scene, so the runtime
 * tests open no window.
 */
public final class HeadlessMod implements Mod {
    /**
     * The storage file the headless runner writes.
     */
    public static final @NotNull String RUN_FILE = "headless-run.txt";

    /**
     * The directory setting whose value the headless runner writes; {@code null} is written without a value.
     */
    public static final @NotNull String GAME_FOLDER_SETTING = "gameFolder";

    /**
     * The storage file with the status of the translator's answer.
     */
    public static final @NotNull String TRANSLATION_FILE = "headless-translation.txt";

    /**
     * The text the headless runner translates into Korean.
     */
    public static final @NotNull String TRANSLATED_TEXT = "Hello";

    private static final long TRANSLATION_WAIT_SECONDS = 30L;

    /**
     * Creates a {@link HeadlessMod} instance.
     */
    public HeadlessMod() {
        // The test mod has no state.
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
        if (context.getSettings().get(SettingKey.of(RecordingMod.HEADLESS_SETTING, Boolean.class))) {
            registration.registerHeadlessTask(new TestTask(HeadlessMod::writeRun));
        }
    }

    private static void writeRun(@NotNull ModRun run, @NotNull LaunchRequest request) throws ModException {
        ModContext context = run.getContext();
        SettingValues settings = context.getSettings();
        SettingKey<Path> gameFolder = SettingKey.of(GAME_FOLDER_SETTING, Path.class);
        Path game = settings.getSchema().findDefinition(gameFolder) == null ? null : settings.find(gameFolder);
        String text = "headless=" + request.isHeadless() + " identity=" + run.getIdentity().getModId() +
                      " beaconLink=" + (run.getServices().findBeaconLink() != null) + " game=" + game;

        Translation translation;

        try {
            translation = context.getTranslator()
                                 .translate(new TranslationRequest.Builder(TRANSLATED_TEXT, Locale.KOREAN).build())
                                 .get(TRANSLATION_WAIT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException | ExecutionException | TimeoutException exception) {
            throw ModException.create(exception, "The test translation failed: {0}", exception.toString());
        }

        try {
            Files.writeString(context.getFiles().resolve(RUN_FILE), text, StandardCharsets.UTF_8);
            Files.writeString(context.getFiles().resolve(TRANSLATION_FILE), translation.getStatus().name(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw ModException.create(exception, "The test run cannot be written: {0}", exception.getMessage());
        }
    }

    /**
     * Releases what {@link #load} opened, in reverse order.
     */
    @Override
    public void close() {
        // The test mod opened nothing.
    }
}
