package org.fogofwarlabs.sc4j.manifest;

import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.SettingsSchema;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Describes a mod as its manifest {@code sc4j-mod.json} declares it: identity ({@code id}, {@code version}), the engine API version it is built
 * for, the mods it builds on, the entry class, the texts, legal notices and images the launcher shows, the pre-run settings schema, the mod's
 * defaults of the engine's settings, the engine settings the launcher's form shows, the command line tools and the storage folders the launcher
 * offers to open.
 * <p>
 * {@link ModManifestReader} creates instances from a mod jar or from manifest bytes; every field is already validated.
 */
public final class ModManifest {
    private final int format;

    private final @NotNull String id;
    private final @NotNull SemanticVersion version;

    private final @NotNull EngineVersion engine;
    private final @NotNull List<@NotNull ModRequirement> requirements;
    private final @NotNull String entry;

    private final @NotNull LocalizedText name;
    private final @Nullable LocalizedText description;

    private final @NotNull List<@NotNull String> authors;
    private final @Nullable String license;
    private final @NotNull List<@NotNull LocalizedText> notices;
    private final @Nullable String website;

    private final @NotNull ModImages images;

    private final @NotNull SettingsSchema settings;
    private final @NotNull SettingsSchema engineSettings;
    private final @NotNull SettingsSchema shownEngineSettings;

    private final @NotNull SettingsSchema runSettings;
    private final @NotNull SettingsSchema launcherSettings;

    private final @NotNull List<@NotNull ModToolEntry> tools;
    private final @NotNull List<@NotNull ModFolder> folders;

    /**
     * Creates a {@link ModManifest} instance from validated fields.
     *
     * @param format              the manifest format
     * @param id                  the mod id: lower case letters, digits and single hyphens; also the mod's folder name
     * @param version             the mod version
     * @param engine              the engine API version the mod is built for
     * @param requirements        the mods the mod builds on, in listed order
     * @param entry               the binary name of the class that implements the engine's mod interface
     * @param name                the display name
     * @param description         the display description, or {@code null}
     * @param authors             the authors, in listed order
     * @param license             the license text or name, or {@code null}
     * @param notices             the legal notices, in listed order
     * @param website             the website address, or {@code null}
     * @param images              the launcher images
     * @param settings            the pre-run settings schema
     * @param engineSettings      the engine's settings with the defaults the mod gives them
     * @param shownEngineSettings the engine settings the launcher's form shows, with the mod's defaults, in listed order
     * @param tools               the command line tools, in listed order
     * @param folders             the storage folders the launcher offers to open, in listed order
     */
    ModManifest(int format, @NotNull String id, @NotNull SemanticVersion version, @NotNull EngineVersion engine,
                @NotNull List<@NotNull ModRequirement> requirements, @NotNull String entry,
                @NotNull LocalizedText name, @Nullable LocalizedText description, @NotNull List<@NotNull String> authors,
                @Nullable String license, @NotNull List<@NotNull LocalizedText> notices, @Nullable String website, @NotNull ModImages images,
                @NotNull SettingsSchema settings, @NotNull SettingsSchema engineSettings, @NotNull SettingsSchema shownEngineSettings,
                @NotNull List<@NotNull ModToolEntry> tools, @NotNull List<@NotNull ModFolder> folders) {
        this.format = format;

        this.id      = id;
        this.version = version;

        this.engine       = engine;
        this.requirements = List.copyOf(requirements);
        this.entry        = entry;

        this.name        = name;
        this.description = description;

        this.authors = List.copyOf(authors);
        this.license = license;
        this.notices = List.copyOf(notices);
        this.website = website;

        this.images = images;

        this.settings            = settings;
        this.engineSettings      = engineSettings;
        this.shownEngineSettings = shownEngineSettings;

        this.runSettings      = settings.merge(engineSettings);
        this.launcherSettings = settings.merge(shownEngineSettings);

        this.tools   = List.copyOf(tools);
        this.folders = List.copyOf(folders);
    }

    /**
     * @return the manifest format ({@code format})
     */
    public int getFormat() {
        return this.format;
    }

    /**
     * @return the mod id ({@code id}): lower case letters, digits and single hyphens, also used as the mod's folder name
     */
    public @NotNull String getId() {
        return this.id;
    }

    /**
     * @return the mod version ({@code version})
     */
    public @NotNull SemanticVersion getVersion() {
        return this.version;
    }

    /**
     * @return the engine API version the mod is built for ({@code engine})
     */
    public @NotNull EngineVersion getEngine() {
        return this.engine;
    }

    /**
     * @return the mods the mod builds on ({@code requires}), in listed order; empty when there are none
     */
    public @NotNull List<@NotNull ModRequirement> getRequirements() {
        return this.requirements;
    }

    /**
     * @return the binary name of the entry class ({@code entry})
     */
    public @NotNull String getEntry() {
        return this.entry;
    }

    /**
     * @return the display name ({@code name})
     */
    public @NotNull LocalizedText getName() {
        return this.name;
    }

    /**
     * @return the display description ({@code description}), or {@code null} when there is none
     */
    public @Nullable LocalizedText getDescription() {
        return this.description;
    }

    /**
     * @return the authors ({@code authors}), in listed order
     */
    public @NotNull List<@NotNull String> getAuthors() {
        return this.authors;
    }

    /**
     * @return the license ({@code license}), or {@code null} when there is none
     */
    public @Nullable String getLicense() {
        return this.license;
    }

    /**
     * @return the legal notices ({@code notices}), such as trademark notices and asset credits, in listed order; empty when there are none
     */
    public @NotNull List<@NotNull LocalizedText> getNotices() {
        return this.notices;
    }

    /**
     * @return the website address ({@code website}), or {@code null} when there is none
     */
    public @Nullable String getWebsite() {
        return this.website;
    }

    /**
     * @return the launcher images ({@code images})
     */
    public @NotNull ModImages getImages() {
        return this.images;
    }

    /**
     * @return the pre-run settings schema ({@code settings})
     */
    public @NotNull SettingsSchema getSettings() {
        return this.settings;
    }

    /**
     * Returns the engine's settings ({@link EngineSettings#SCHEMA}) with the defaults the mod gives them ({@code engineDefaults}), for example its
     * own frame limits or volumes. The launcher's form starts an unsaved field at them and the runtime uses them while nothing is saved.
     *
     * @return the engine's settings with the mod's defaults
     */
    public @NotNull SettingsSchema getEngineSettings() {
        return this.engineSettings;
    }

    /**
     * Returns the engine settings the launcher's form shows ({@code engineSettings}) with the mod's defaults, in listed order.
     *
     * @return the listed engine settings with the mod's defaults; empty when the manifest lists none
     */
    public @NotNull SettingsSchema getShownEngineSettings() {
        return this.shownEngineSettings;
    }

    /**
     * Returns the settings of the mod's runs: the pre-run settings schema ({@code settings}) followed by every engine setting with the mod's
     * defaults ({@link #getEngineSettings()}), which the runtime reads, the in-game forms show and the settings value file keeps.
     *
     * @return the pre-run settings followed by every engine setting
     */
    public @NotNull SettingsSchema getRunSettings() {
        return this.runSettings;
    }

    /**
     * Returns the settings the launcher's form shows and the launcher checks: the pre-run settings schema ({@code settings}) followed by the
     * engine settings the manifest lists ({@link #getShownEngineSettings()}). The other run settings keep their saved values.
     *
     * @return the pre-run settings followed by the listed engine settings
     */
    public @NotNull SettingsSchema getLauncherSettings() {
        return this.launcherSettings;
    }

    /**
     * @return the command line tools ({@code tools}), in listed order; empty when there are none
     */
    public @NotNull List<@NotNull ModToolEntry> getTools() {
        return this.tools;
    }

    /**
     * @return the folders of the mod's storage that the launcher offers to open ({@code folders}), in listed order; empty when there are none
     */
    public @NotNull List<@NotNull ModFolder> getFolders() {
        return this.folders;
    }

    /**
     * Finds a command line tool by its id.
     *
     * @param toolId the tool id
     * @return the tool, or {@code null} when the mod has no such tool
     */
    public @Nullable ModToolEntry findTool(@NotNull String toolId) {
        for (ModToolEntry tool : this.tools) {
            if (tool.getId().equals(toolId)) {
                return tool;
            }
        }

        return null;
    }

    /**
     * Checks the mod's engine version against the engine version of a runtime ({@link EngineVersion#supports}).
     *
     * @param runtimeVersion the engine API version the runtime provides, normally {@link EngineVersion#CURRENT}
     * @return a {@link ProblemCode#ENGINE_UNSUPPORTED} problem when the runtime does not support the mod, valid otherwise
     */
    public @NotNull ValidationResult checkEngine(@NotNull EngineVersion runtimeVersion) {
        if (runtimeVersion.supports(this.engine)) {
            return ValidationResult.VALID;
        }

        return new ValidationResult.Builder().add(ProblemCode.ENGINE_UNSUPPORTED, "engine",
                                                  "The mod needs engine {0}, this runtime provides engine {1}.", this.engine, runtimeVersion)
                                             .build();
    }
}
