package org.fogofwarlabs.sc4j.translate.service;

import org.fogofwarlabs.sc4j.translate.service.model.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.URI;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Implements a preset whose model marks texts as translated ({@code [ko>en] text}) and whose identifier answers from a table, else English,
 * and records what they do. Its codes are the two-letter languages of {@link #LANGUAGES}; a token is a word, plus the language and end tokens. Each call
 * of the model translates one batch.
 */
public final class FakeTranslationPreset implements TranslationPreset {
    /**
     * The languages of the preset.
     */
    public static final @NotNull Set<@NotNull String> LANGUAGES = Set.of("en", "ko", "ja", "zh", "es", "de", "fr", "th");

    private static final @NotNull String DEFAULT_ID = "fake";
    private static final @NotNull String DEFAULT_CODE = "en";
    private static final int LANGUAGE_AND_END_TOKENS = 2;
    private static final long BLOCK_SECONDS = 10;

    private final @NotNull String id;
    private final @NotNull List<@NotNull PresetFile> files;
    private final int maximumInputTokens;

    private final @NotNull Map<@NotNull String, @NotNull IdentifiedLanguage> identified;

    private final @NotNull List<@NotNull TranslationInput> translatedInputs;
    private final @NotNull List<@NotNull String> translatedTexts;
    private final @NotNull List<@NotNull List<@NotNull String>> batches;

    private final @NotNull List<@NotNull String> identifiedTexts;

    private final @NotNull AtomicInteger modelLoads;
    private final @NotNull AtomicInteger modelCloses;
    private volatile @Nullable TranslationModelOptions modelOptions;

    private volatile boolean failing;
    private volatile @Nullable CountDownLatch blocker;

    /**
     * Creates a {@link FakeTranslationPreset} instance without files.
     *
     * @param maximumInputTokens the input limit of the model
     */
    public FakeTranslationPreset(int maximumInputTokens) {
        this(DEFAULT_ID, List.of(), maximumInputTokens);
    }

    /**
     * Creates a {@link FakeTranslationPreset} instance without files.
     *
     * @param id                 the id of the preset
     * @param maximumInputTokens the input limit of the model
     */
    public FakeTranslationPreset(@NotNull String id, int maximumInputTokens) {
        this(id, List.of(), maximumInputTokens);
    }

    /**
     * Creates a {@link FakeTranslationPreset} instance.
     *
     * @param files              the files of the preset
     * @param maximumInputTokens the input limit of the model
     */
    public FakeTranslationPreset(@NotNull List<@NotNull PresetFile> files, int maximumInputTokens) {
        this(DEFAULT_ID, files, maximumInputTokens);
    }

    /**
     * Creates a {@link FakeTranslationPreset} instance.
     *
     * @param id                 the id of the preset
     * @param files              the files of the preset
     * @param maximumInputTokens the input limit of the model
     */
    public FakeTranslationPreset(@NotNull String id, @NotNull List<@NotNull PresetFile> files, int maximumInputTokens) {
        this.id                 = id;
        this.files              = files;
        this.maximumInputTokens = maximumInputTokens;

        this.identified = new ConcurrentHashMap<>();

        this.translatedInputs = new CopyOnWriteArrayList<>();
        this.translatedTexts  = new CopyOnWriteArrayList<>();
        this.batches          = new CopyOnWriteArrayList<>();

        this.identifiedTexts = new CopyOnWriteArrayList<>();

        this.modelLoads   = new AtomicInteger();
        this.modelCloses  = new AtomicInteger();
        this.modelOptions = null;

        this.failing = false;
        this.blocker = null;
    }

    /**
     * Sets the identifier's answer for a text.
     *
     * @param text the text as the identifier receives it
     * @param code the code
     */
    public void setIdentified(@NotNull String text, @NotNull String code) {
        this.identified.put(text, new IdentifiedLanguage(code, 1.0f));
    }

    /**
     * Sets whether loading the models fails.
     *
     * @param failing {@code true} to fail
     */
    public void setFailing(boolean failing) {
        this.failing = failing;
    }

    /**
     * Sets a latch that each translation waits for, or {@code null} for none.
     *
     * @param blocker the latch
     */
    public void setBlocker(@Nullable CountDownLatch blocker) {
        this.blocker = blocker;
    }

    /**
     * @return the inputs the model translated, in order
     */
    public @NotNull List<@NotNull TranslationInput> getTranslatedInputs() {
        return this.translatedInputs;
    }

    /**
     * @return the texts the model translated, in order
     */
    public @NotNull List<@NotNull String> getTranslatedTexts() {
        return this.translatedTexts;
    }

    /**
     * @return the texts of each call of the model, in order
     */
    public @NotNull List<@NotNull List<@NotNull String>> getBatches() {
        return this.batches;
    }

    /**
     * @return the texts the identifier received, in order
     */
    public @NotNull List<@NotNull String> getIdentifiedTexts() {
        return this.identifiedTexts;
    }

    /**
     * @return how often the translation model was loaded
     */
    public int getModelLoads() {
        return this.modelLoads.get();
    }

    /**
     * @return how often the translation model was closed
     */
    public int getModelCloses() {
        return this.modelCloses.get();
    }

    /**
     * @return the options the model was last loaded with, or {@code null} before the first load
     */
    public @Nullable TranslationModelOptions findModelOptions() {
        return this.modelOptions;
    }

    /**
     * @return the id of the preset, also the name of its folder, such as {@code nllb-200-distilled-600m}
     */
    @Override
    public @NotNull String getId() {
        return this.id;
    }

    /**
     * @return the name shown to the user
     */
    @Override
    public @NotNull String getDisplayName() {
        return "Fake";
    }

    /**
     * @return the name of the licence of the model files, shown before the download
     */
    @Override
    public @NotNull String getLicenseName() {
        return "None";
    }

    /**
     * @return the address of the licence text
     */
    @Override
    public @NotNull URI getLicenseAddress() {
        return URI.create("https://example.com/license");
    }

    /**
     * @return the files of the preset; unmodifiable
     */
    @Override
    public @NotNull List<@NotNull PresetFile> getFiles() {
        return this.files;
    }

    /**
     * @return the languages the preset translates between, one locale per preset language; unmodifiable
     */
    @Override
    public @NotNull List<@NotNull Locale> getSupportedLanguages() {
        return LANGUAGES.stream().sorted().map(Locale::of).toList();
    }

    /**
     * Finds the preset's code of a language.
     *
     * @param language the language; its script and country choose between the preset's variants of the language
     * @return the preset's code, such as {@code kor_Hang}, or {@code null} when the preset does not support the language
     */
    @Override
    public @Nullable String findCode(@NotNull Locale language) {
        return LANGUAGES.contains(language.getLanguage()) ? language.getLanguage() : null;
    }

    /**
     * Finds the language of one of the preset's codes, such as a code its {@link LanguageIdentifier} gives.
     *
     * @param code the preset's code
     * @return the language, one of {@link #getSupportedLanguages()}, or {@code null} when the code is not one of the preset's
     */
    @Override
    public @Nullable Locale findLanguage(@NotNull String code) {
        return LANGUAGES.contains(code) ? Locale.of(code) : null;
    }

    /**
     * Creates a {@link TranslationModel} instance from the installed files.
     *
     * @param folder  the folder holding the preset's files
     * @param options the options of the model, such as its device; the preset applies those its model supports
     * @return the created {@link TranslationModel} instance, which the caller closes
     * @throws ModelException if a file is missing or cannot be loaded
     */
    @Override
    public @NotNull TranslationModel createTranslationModel(@NotNull Path folder, @NotNull TranslationModelOptions options) throws ModelException {
        if (this.failing) {
            throw new ModelException("The fake model fails");
        }

        this.modelOptions = options;
        this.modelLoads.incrementAndGet();

        return new TranslationModel() {
            /**
             * @return the largest number of tokens one input may have, as {@link #countTokens} counts them
             */
            @Override
            public int getMaximumInputTokens() {
                return FakeTranslationPreset.this.maximumInputTokens;
            }

            /**
             * Counts the tokens of a text as {@link #translate} feeds it to the model.
             *
             * @param text the text
             * @return the number of tokens
             */
            @Override
            public int countTokens(@NotNull String text) {
                String stripped = text.strip();

                return (stripped.isEmpty() ? 0 : stripped.split("\\s+").length) + LANGUAGE_AND_END_TOKENS;
            }

            /**
             * Translates a batch of texts that fit {@link #getMaximumInputTokens()}; longer input is cut there.
             *
             * @param inputs the texts with their languages and contexts
             * @return the translated texts, in the order of the inputs
             * @throws ModelException           if the inference fails
             * @throws IllegalArgumentException if the preset does not support a language
             */
            @Override
            public @NotNull List<@NotNull String> translate(@NotNull List<@NotNull TranslationInput> inputs) throws ModelException {
                CountDownLatch latch = FakeTranslationPreset.this.blocker;

                try {
                    if (latch != null && !latch.await(BLOCK_SECONDS, TimeUnit.SECONDS)) {
                        throw new ModelException("The fake model waited too long");
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();

                    throw new ModelException("The fake model was interrupted", exception);
                }

                List<String> texts = new ArrayList<>(inputs.size());
                List<String> translations = new ArrayList<>(inputs.size());

                for (TranslationInput input : inputs) {
                    texts.add(input.getText());
                    translations.add("[" + input.getSource().getLanguage() + ">" + input.getTarget().getLanguage() + "] " + input.getText());
                }

                FakeTranslationPreset.this.translatedInputs.addAll(inputs);
                FakeTranslationPreset.this.translatedTexts.addAll(texts);
                FakeTranslationPreset.this.batches.add(texts);

                return translations;
            }

            /**
             * Releases the native resources.
             */
            @Override
            public void close() {
                FakeTranslationPreset.this.modelCloses.incrementAndGet();
            }
        };
    }

    /**
     * Creates a {@link LanguageIdentifier} instance from the installed files.
     *
     * @param folder the folder holding the preset's files
     * @return the created {@link LanguageIdentifier} instance, which the caller closes, or {@code null} when the preset has none
     * @throws ModelException if a file is missing or cannot be loaded
     */
    @Override
    public @Nullable LanguageIdentifier createLanguageIdentifier(@NotNull Path folder) throws ModelException {
        if (this.failing) {
            throw new ModelException("The fake identifier fails");
        }

        return new LanguageIdentifier() {
            /**
             * Identifies the most probable language of a text.
             *
             * @param text the text, on one line
             * @return the most probable language, or {@code null} when the text gives the model nothing to read
             */
            @Override
            public @Nullable IdentifiedLanguage identify(@NotNull String text) {
                FakeTranslationPreset.this.identifiedTexts.add(text);

                return FakeTranslationPreset.this.identified.getOrDefault(text, new IdentifiedLanguage(DEFAULT_CODE, 1.0f));
            }

            /**
             * Releases the model file.
             */
            @Override
            public void close() {
            }
        };
    }
}
