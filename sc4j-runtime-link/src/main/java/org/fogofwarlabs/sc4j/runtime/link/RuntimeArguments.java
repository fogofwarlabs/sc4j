package org.fogofwarlabs.sc4j.runtime.link;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.*;

/**
 * Holds the command line of the runtime process, the one contract between the program that starts the runtime (the launcher) and the runtime:
 * {@snippet lang = "text":
 * sc4j-runtime --mod <jar> [--install <dir>] [--settings <json>] [--storage <dir>] [--log <dir>]
 *              [--account <dir>] [--seeds <file>] [--seed <host:port>]... [--peers <file>] [--no-port-mapping]
 *              [--launcher-link <file>] [--translation-preset <id>] [--translation-device automatic|cpu] [--language <tag>]
 *              [--task <name>] [--replay <file>] [--join <address>|beaconlink:<room id>] [--input-script <file>] [--tool <id>]
 *              [-- <mod, task or tool arguments>]
 *}
 * {@link #parse} reads a process's arguments, {@link #toArguments} writes them in that order. Paths are absolute and normalized. Every argument
 * after {@code --} belongs to the mod, its task or its tool; for a run of the client of a mod that declares launch options they are those
 * options, {@code --<key> <value>} each or an alias the mod declares in place of {@code --<key>}, a yes-or-no option as a flag, which a
 * program that starts the client writes with {@link Builder#addModArguments}. Only {@code --seed} may be given more than once. A node address,
 * a game to join and a translation device are kept as written; the runtime reads them. {@code --task} runs a headless task of the mod instead
 * of its client; {@code --input-script} feeds the client's input from a script file and takes no task; {@code --tool} runs a tool of the mod
 * and takes no task, replay, game to join or input script.
 */
public final class RuntimeArguments {
    /**
     * The usage text printed for {@code --help} and after a command line error.
     */
    public static final @NotNull String USAGE = """
                                                Usage: sc4j-runtime --mod <jar> [options] [-- <mod arguments>]
                                                  --mod <jar>                the mod jar to run (required)
                                                  --install <dir>            the SC4J install folder (default: found from the runtime location)
                                                  --settings <json>          the settings value file (default: <install>/userdata/mods/<modId>/settings.json)
                                                  --storage <dir>            the mod's storage folder (default: <install>/userdata/mods/<modId>)
                                                  --log <dir>                the log folder (default: <install>/userdata/logs/<modId>)
                                                  --account <dir>            the Beacon.Link account folder (default: a guest for this run only)
                                                  --seeds <file>             a Beacon.Link node list to contact first
                                                  --seed <host:port>         a Beacon.Link node to contact first (repeatable)
                                                  --peers <file>             the Beacon.Link peers file shared with the computer's other programs (default: none kept)
                                                  --no-port-mapping          do not ask the router to open the Beacon.Link port
                                                  --launcher-link <file>     the socket of the launcher that started the run (token in SC4J_LAUNCHER_LINK_TOKEN)
                                                  --translation-preset <id>  the installed translation preset used without the launcher
                                                  --translation-device <d>   the device of that preset's model: automatic (default) or cpu
                                                  --language <tag>           the player's language, such as en or ko (default: the system's)
                                                  --task <name>              run a headless task of the mod, such as simulate, play-replay or network-test
                                                  --replay <file>            play a replay (passed to the client or the task)
                                                  --join <target>            join a game at host:port or beaconlink:<room id> (passed to the client or the task)
                                                  --input-script <file>      feed the client's input from an input script, such as for automated tests
                                                  --tool <id>                run a tool of the mod with the arguments after --, instead of the game
                                                  --help                     print this text
                                                Beacon.Link is offered only with --seeds, --seed or --peers.
                                                Exit codes: 0 normal, 1 run failure, 2 command line or settings error, 3 mod load or validation failure;
                                                a tool that runs to its end gives its own status.
                                                """;

    private static final @NotNull String MOD_OPTION = "--mod";
    private static final @NotNull String INSTALL_OPTION = "--install";
    private static final @NotNull String SETTINGS_OPTION = "--settings";
    private static final @NotNull String STORAGE_OPTION = "--storage";
    private static final @NotNull String LOG_OPTION = "--log";
    private static final @NotNull String ACCOUNT_OPTION = "--account";
    private static final @NotNull String SEEDS_OPTION = "--seeds";
    private static final @NotNull String SEED_OPTION = "--seed";
    private static final @NotNull String PEERS_OPTION = "--peers";
    private static final @NotNull String NO_PORT_MAPPING_OPTION = "--no-port-mapping";
    private static final @NotNull String LAUNCHER_LINK_OPTION = "--launcher-link";
    private static final @NotNull String TRANSLATION_PRESET_OPTION = "--translation-preset";
    private static final @NotNull String TRANSLATION_DEVICE_OPTION = "--translation-device";
    private static final @NotNull String LANGUAGE_OPTION = "--language";
    private static final @NotNull String TASK_OPTION = "--task";
    private static final @NotNull String REPLAY_OPTION = "--replay";
    private static final @NotNull String JOIN_OPTION = "--join";
    private static final @NotNull String INPUT_SCRIPT_OPTION = "--input-script";
    private static final @NotNull String TOOL_OPTION = "--tool";
    private static final @NotNull String HELP_OPTION = "--help";
    private static final @NotNull String SHORT_HELP_OPTION = "-h";
    private static final @NotNull String MOD_ARGUMENTS_SEPARATOR = "--";

    /**
     * Builds {@link RuntimeArguments} instances.
     */
    public static final class Builder {
        private static @Nullable Path normalize(@Nullable Path path) {
            return path == null ? null : path.toAbsolutePath().normalize();
        }


        private boolean help;
        private @Nullable Path mod;

        private @Nullable Path install;
        private @Nullable Path settings;
        private @Nullable Path storage;
        private @Nullable Path log;

        private @Nullable Path account;
        private @Nullable Path seedsFile;
        private final @NotNull List<@NotNull String> seeds;
        private @Nullable Path peersFile;
        private boolean portMapping;

        private @Nullable Path launcherLink;
        private @Nullable String translationPreset;
        private @Nullable String translationDevice;
        private @Nullable Locale language;

        private @Nullable String task;
        private @Nullable Path replay;
        private @Nullable String join;
        private @Nullable Path inputScript;
        private @Nullable String tool;

        private final @NotNull List<@NotNull String> modArguments;

        /**
         * Creates a {@link Builder} instance of a command line without options, with port mapping.
         */
        public Builder() {
            this.help = false;
            this.mod  = null;

            this.install  = null;
            this.settings = null;
            this.storage  = null;
            this.log      = null;

            this.account     = null;
            this.seedsFile   = null;
            this.seeds       = new ArrayList<>();
            this.peersFile   = null;
            this.portMapping = true;

            this.launcherLink      = null;
            this.translationPreset = null;
            this.translationDevice = null;
            this.language          = null;

            this.task        = null;
            this.replay      = null;
            this.join        = null;
            this.inputScript = null;
            this.tool        = null;

            this.modArguments = new ArrayList<>();
        }

        /**
         * Sets whether the command line asks for the usage ({@code --help}).
         *
         * @param help whether the usage is asked for
         * @return this instance for chaining
         */
        public @NotNull Builder setHelp(boolean help) {
            this.help = help;

            return this;
        }

        /**
         * Sets the mod jar ({@code --mod}).
         *
         * @param mod the mod jar
         * @return this instance for chaining
         */
        public @NotNull Builder setMod(@Nullable Path mod) {
            this.mod = normalize(mod);

            return this;
        }

        /**
         * Sets the install folder ({@code --install}).
         *
         * @param install the install folder, or {@code null} to detect it from the runtime location
         * @return this instance for chaining
         */
        public @NotNull Builder setInstall(@Nullable Path install) {
            this.install = normalize(install);

            return this;
        }

        /**
         * Sets the settings value file ({@code --settings}).
         *
         * @param settings the file, or {@code null} for the install's default
         * @return this instance for chaining
         */
        public @NotNull Builder setSettings(@Nullable Path settings) {
            this.settings = normalize(settings);

            return this;
        }

        /**
         * Sets the mod's storage folder ({@code --storage}).
         *
         * @param storage the folder, or {@code null} for the install's default
         * @return this instance for chaining
         */
        public @NotNull Builder setStorage(@Nullable Path storage) {
            this.storage = normalize(storage);

            return this;
        }

        /**
         * Sets the log folder ({@code --log}).
         *
         * @param log the folder, or {@code null} for the install's default
         * @return this instance for chaining
         */
        public @NotNull Builder setLog(@Nullable Path log) {
            this.log = normalize(log);

            return this;
        }

        /**
         * Sets the Beacon.Link account folder ({@code --account}).
         *
         * @param account the folder, or {@code null} for a guest
         * @return this instance for chaining
         */
        public @NotNull Builder setAccount(@Nullable Path account) {
            this.account = normalize(account);

            return this;
        }

        /**
         * Sets the node list of seeds ({@code --seeds}).
         *
         * @param seedsFile the node list, or {@code null} for none
         * @return this instance for chaining
         */
        public @NotNull Builder setSeedsFile(@Nullable Path seedsFile) {
            this.seedsFile = normalize(seedsFile);

            return this;
        }

        /**
         * Adds a seed named on its own ({@code --seed}).
         *
         * @param seed the node address as written, {@code host:port}
         * @return this instance for chaining
         */
        public @NotNull Builder addSeed(@NotNull String seed) {
            this.seeds.add(seed);

            return this;
        }

        /**
         * Sets the shared peers file ({@code --peers}).
         *
         * @param peersFile the file, or {@code null} for none
         * @return this instance for chaining
         */
        public @NotNull Builder setPeersFile(@Nullable Path peersFile) {
            this.peersFile = normalize(peersFile);

            return this;
        }

        /**
         * Sets whether the run's Beacon.Link sessions map their socket on the router ({@code --no-port-mapping} when not).
         *
         * @param portMapping whether the sessions map their socket
         * @return this instance for chaining
         */
        public @NotNull Builder setPortMapping(boolean portMapping) {
            this.portMapping = portMapping;

            return this;
        }

        /**
         * Sets the socket of the launcher's link ({@code --launcher-link}).
         *
         * @param launcherLink the socket, or {@code null} for a run without a launcher
         * @return this instance for chaining
         */
        public @NotNull Builder setLauncherLink(@Nullable Path launcherLink) {
            this.launcherLink = normalize(launcherLink);

            return this;
        }

        /**
         * Sets the translation preset used without the launcher ({@code --translation-preset}).
         *
         * @param translationPreset the preset id, or {@code null} for none
         * @return this instance for chaining
         */
        public @NotNull Builder setTranslationPreset(@Nullable String translationPreset) {
            this.translationPreset = translationPreset;

            return this;
        }

        /**
         * Sets the device the model of the translation preset runs on ({@code --translation-device}).
         *
         * @param translationDevice the device name as written, such as {@code cpu}, or {@code null} for the default
         * @return this instance for chaining
         */
        public @NotNull Builder setTranslationDevice(@Nullable String translationDevice) {
            this.translationDevice = translationDevice;

            return this;
        }

        /**
         * Sets the player's language ({@code --language}).
         *
         * @param language the language, or {@code null} for the operating system's
         * @return this instance for chaining
         */
        public @NotNull Builder setLanguage(@Nullable Locale language) {
            this.language = language;

            return this;
        }

        /**
         * Sets the headless task to run ({@code --task}).
         *
         * @param task the task name, or {@code null} to run the mod's client
         * @return this instance for chaining
         */
        public @NotNull Builder setTask(@Nullable String task) {
            this.task = task;

            return this;
        }

        /**
         * Sets the replay to play ({@code --replay}).
         *
         * @param replay the replay, or {@code null} for none
         * @return this instance for chaining
         */
        public @NotNull Builder setReplay(@Nullable Path replay) {
            this.replay = normalize(replay);

            return this;
        }

        /**
         * Sets the game to join ({@code --join}).
         *
         * @param join the target as written, {@code host:port} or {@code beaconlink:<room id>}, or {@code null} for none
         * @return this instance for chaining
         */
        public @NotNull Builder setJoin(@Nullable String join) {
            this.join = join;

            return this;
        }

        /**
         * Sets the input script of the client ({@code --input-script}).
         *
         * @param inputScript the script file, or {@code null} for none
         * @return this instance for chaining
         */
        public @NotNull Builder setInputScript(@Nullable Path inputScript) {
            this.inputScript = normalize(inputScript);

            return this;
        }

        /**
         * Sets the tool to run ({@code --tool}).
         *
         * @param tool the tool id, or {@code null} to run the game
         * @return this instance for chaining
         */
        public @NotNull Builder setTool(@Nullable String tool) {
            this.tool = tool;

            return this;
        }

        /**
         * Adds arguments after {@code --}, for the mod, its task or its tool.
         *
         * @param arguments the arguments
         * @return this instance for chaining
         */
        public @NotNull Builder addModArguments(@NotNull List<@NotNull String> arguments) {
            this.modArguments.addAll(arguments);

            return this;
        }

        /**
         * Builds a {@link RuntimeArguments} instance from the builder's values.
         *
         * @return the built {@link RuntimeArguments} instance
         * @throws IllegalArgumentException if the mod jar is missing without {@code --help}, a tool comes with a task, a replay, a game to join or an
         *                                  input script, or a task comes with an input script
         */
        public @NotNull RuntimeArguments build() {
            if (this.mod == null && !this.help) {
                throw Exceptions.newIllegalArgumentException("The option {0} is required.", MOD_OPTION);
            }

            if (this.tool != null && (this.task != null || this.replay != null || this.join != null || this.inputScript != null)) {
                throw Exceptions.newIllegalArgumentException("The option {0} runs no game; it takes no {1}, {2}, {3} or {4}.",
                                                             TOOL_OPTION, TASK_OPTION, REPLAY_OPTION, JOIN_OPTION, INPUT_SCRIPT_OPTION);
            }

            if (this.task != null && this.inputScript != null) {
                throw Exceptions.newIllegalArgumentException("The option {0} runs no client; it takes no {1}.", TASK_OPTION, INPUT_SCRIPT_OPTION);
            }

            return new RuntimeArguments(this);
        }
    }

    /**
     * Parses the runtime's process arguments. Every option but {@code --seed} may be given once, {@code --mod} is required unless
     * {@code --help} is given, {@code --tool} takes no task, replay, game to join or input script, and {@code --task} takes no input script.
     *
     * @param arguments the process arguments
     * @return the created {@link RuntimeArguments} instance
     * @throws IllegalArgumentException if an option is unknown or lacks its value, a path or the language is invalid, or a rule above is broken
     */
    public static @NotNull RuntimeArguments parse(@NotNull String @NotNull [] arguments) {
        Set<String> seen = new HashSet<>();
        Builder builder = new Builder();

        for (int index = 0; index < arguments.length; index++) {
            String argument = arguments[index];

            if (argument.equals(MOD_ARGUMENTS_SEPARATOR)) {
                builder.addModArguments(List.of(arguments).subList(index + 1, arguments.length));

                break;
            }

            if (!seen.add(argument) && !argument.equals(SEED_OPTION)) {
                throw Exceptions.newIllegalArgumentException("The option {0} is given twice.", argument);
            }

            switch (argument) {
                case NO_PORT_MAPPING_OPTION -> builder.setPortMapping(false);
                case HELP_OPTION, SHORT_HELP_OPTION -> builder.setHelp(true);
                case MOD_OPTION, INSTALL_OPTION, SETTINGS_OPTION, STORAGE_OPTION, LOG_OPTION,
                     ACCOUNT_OPTION, SEEDS_OPTION, SEED_OPTION, PEERS_OPTION,
                     LAUNCHER_LINK_OPTION, TRANSLATION_PRESET_OPTION, TRANSLATION_DEVICE_OPTION, LANGUAGE_OPTION,
                     TASK_OPTION, REPLAY_OPTION, JOIN_OPTION, INPUT_SCRIPT_OPTION, TOOL_OPTION -> {
                    if (index + 1 >= arguments.length) {
                        throw Exceptions.newIllegalArgumentException("The option {0} needs a value.", argument);
                    }

                    parseValue(builder, argument, arguments[++index]);
                }
                default -> throw Exceptions.newIllegalArgumentException("Unknown option {0}; mod arguments follow --.", argument);
            }
        }

        return builder.build();
    }

    private static void parseValue(@NotNull Builder builder, @NotNull String option, @NotNull String value) {
        switch (option) {
            case MOD_OPTION -> builder.setMod(parsePath(option, value));
            case INSTALL_OPTION -> builder.setInstall(parsePath(option, value));
            case SETTINGS_OPTION -> builder.setSettings(parsePath(option, value));
            case STORAGE_OPTION -> builder.setStorage(parsePath(option, value));
            case LOG_OPTION -> builder.setLog(parsePath(option, value));
            case ACCOUNT_OPTION -> builder.setAccount(parsePath(option, value));
            case SEEDS_OPTION -> builder.setSeedsFile(parsePath(option, value));
            case SEED_OPTION -> builder.addSeed(value);
            case PEERS_OPTION -> builder.setPeersFile(parsePath(option, value));
            case LAUNCHER_LINK_OPTION -> builder.setLauncherLink(parsePath(option, value));
            case TRANSLATION_PRESET_OPTION -> builder.setTranslationPreset(value);
            case TRANSLATION_DEVICE_OPTION -> builder.setTranslationDevice(value);
            case LANGUAGE_OPTION -> builder.setLanguage(parseLanguage(value));
            case TASK_OPTION -> builder.setTask(value);
            case REPLAY_OPTION -> builder.setReplay(parsePath(option, value));
            case JOIN_OPTION -> builder.setJoin(value);
            case INPUT_SCRIPT_OPTION -> builder.setInputScript(parsePath(option, value));
            default -> builder.setTool(value);
        }
    }

    private static @NotNull Locale parseLanguage(@NotNull String value) {
        Locale locale = Locale.forLanguageTag(value);

        if (locale.getLanguage().isEmpty()) {
            throw Exceptions.newIllegalArgumentException("The option {0} names no language: {1}", LANGUAGE_OPTION, value);
        }

        return locale;
    }

    private static @NotNull Path parsePath(@NotNull String option, @NotNull String value) {
        try {
            return Path.of(value);
        } catch (InvalidPathException exception) {
            throw Exceptions.newIllegalArgumentException(exception, "The option {0} has an invalid path: {1}", option, value);
        }
    }

    private static void addOption(@NotNull List<@NotNull String> arguments, @NotNull String option, @Nullable Object value) {
        if (value != null) {
            arguments.add(option);
            arguments.add(value.toString());
        }
    }


    private final boolean help;
    private final @Nullable Path mod;

    private final @Nullable Path install;
    private final @Nullable Path settings;
    private final @Nullable Path storage;
    private final @Nullable Path log;

    private final @Nullable Path account;
    private final @Nullable Path seedsFile;
    private final @NotNull List<@NotNull String> seeds;
    private final @Nullable Path peersFile;
    private final boolean portMapping;

    private final @Nullable Path launcherLink;
    private final @Nullable String translationPreset;
    private final @Nullable String translationDevice;
    private final @Nullable Locale language;

    private final @Nullable String task;
    private final @Nullable Path replay;
    private final @Nullable String join;
    private final @Nullable Path inputScript;
    private final @Nullable String tool;

    private final @NotNull List<@NotNull String> modArguments;

    /**
     * Creates a {@link RuntimeArguments} instance.
     *
     * @param builder the builder
     */
    private RuntimeArguments(@NotNull Builder builder) {
        this.help = builder.help;
        this.mod  = builder.mod;

        this.install  = builder.install;
        this.settings = builder.settings;
        this.storage  = builder.storage;
        this.log      = builder.log;

        this.account     = builder.account;
        this.seedsFile   = builder.seedsFile;
        this.seeds       = List.copyOf(builder.seeds);
        this.peersFile   = builder.peersFile;
        this.portMapping = builder.portMapping;

        this.launcherLink      = builder.launcherLink;
        this.translationPreset = builder.translationPreset;
        this.translationDevice = builder.translationDevice;
        this.language          = builder.language;

        this.task        = builder.task;
        this.replay      = builder.replay;
        this.join        = builder.join;
        this.inputScript = builder.inputScript;
        this.tool        = builder.tool;

        this.modArguments = List.copyOf(builder.modArguments);
    }

    /**
     * @return {@code true} if {@code --help} was given, {@code false} otherwise
     */
    public boolean isHelp() {
        return this.help;
    }

    /**
     * @return the absolute mod jar path ({@code --mod}), or {@code null} only with {@code --help}
     */
    public @Nullable Path getMod() {
        return this.mod;
    }

    /**
     * @return the install folder ({@code --install}), or {@code null} to detect it from the runtime location
     */
    public @Nullable Path getInstall() {
        return this.install;
    }

    /**
     * @return the settings value file ({@code --settings}), or {@code null} for the install's default
     */
    public @Nullable Path getSettings() {
        return this.settings;
    }

    /**
     * @return the mod's storage folder ({@code --storage}), or {@code null} for the install's default
     */
    public @Nullable Path getStorage() {
        return this.storage;
    }

    /**
     * @return the log folder ({@code --log}), or {@code null} for the install's default
     */
    public @Nullable Path getLog() {
        return this.log;
    }

    /**
     * @return the account folder of the run ({@code --account}), or {@code null} for a guest
     */
    public @Nullable Path getAccount() {
        return this.account;
    }

    /**
     * @return the node list of seeds ({@code --seeds}), or {@code null} if none is given
     */
    public @Nullable Path getSeedsFile() {
        return this.seedsFile;
    }

    /**
     * @return the seeds named one by one ({@code --seed}) as written, in command line order
     */
    public @NotNull List<@NotNull String> getSeeds() {
        return this.seeds;
    }

    /**
     * @return the shared peers file ({@code --peers}), or {@code null} if none is given
     */
    public @Nullable Path getPeersFile() {
        return this.peersFile;
    }

    /**
     * @return {@code true} if the Beacon.Link sessions map their socket on the router, {@code false} if {@code --no-port-mapping} was given
     */
    public boolean isPortMapping() {
        return this.portMapping;
    }

    /**
     * @return {@code true} if the command line names a seed source ({@code --seeds}, {@code --seed} or {@code --peers}), {@code false} otherwise
     */
    public boolean hasSeedSource() {
        return this.seedsFile != null || !this.seeds.isEmpty() || this.peersFile != null;
    }

    /**
     * @return the socket of the launcher's link ({@code --launcher-link}), or {@code null} for a run without a launcher
     */
    public @Nullable Path getLauncherLink() {
        return this.launcherLink;
    }

    /**
     * @return the id of the translation preset used without the launcher ({@code --translation-preset}), or {@code null} for none
     */
    public @Nullable String getTranslationPreset() {
        return this.translationPreset;
    }

    /**
     * @return the device the model of the translation preset runs on as written ({@code --translation-device}), or {@code null} for the default
     */
    public @Nullable String getTranslationDevice() {
        return this.translationDevice;
    }

    /**
     * @return the player's language ({@code --language}), or {@code null} for the operating system's
     */
    public @Nullable Locale getLanguage() {
        return this.language;
    }

    /**
     * @return the headless task to run ({@code --task}), or {@code null} to run the mod's client
     */
    public @Nullable String getTask() {
        return this.task;
    }

    /**
     * @return the replay to play ({@code --replay}), or {@code null} for none
     */
    public @Nullable Path getReplay() {
        return this.replay;
    }

    /**
     * @return the game to join as written ({@code --join}), or {@code null} for none
     */
    public @Nullable String getJoin() {
        return this.join;
    }

    /**
     * @return the input script of the client ({@code --input-script}), or {@code null} for none
     */
    public @Nullable Path getInputScript() {
        return this.inputScript;
    }

    /**
     * @return the id of the mod's tool to run ({@code --tool}), or {@code null} to run the game
     */
    public @Nullable String getTool() {
        return this.tool;
    }

    /**
     * @return the arguments after {@code --}, for the mod, its task or its tool
     */
    public @NotNull List<@NotNull String> getModArguments() {
        return this.modArguments;
    }


    /**
     * Writes the command line as process arguments, each path one argument: the install, the mod and its files, the language, Beacon.Link,
     * the launcher's link and translation, then what to run and the mod arguments; {@link #parse} reads them back to an equal command line.
     *
     * @return the arguments
     */
    public @NotNull List<@NotNull String> toArguments() {
        List<String> arguments = new ArrayList<>();

        if (this.help) {
            arguments.add(HELP_OPTION);
        }

        addOption(arguments, INSTALL_OPTION, this.install);
        addOption(arguments, MOD_OPTION, this.mod);
        addOption(arguments, SETTINGS_OPTION, this.settings);
        addOption(arguments, STORAGE_OPTION, this.storage);
        addOption(arguments, LOG_OPTION, this.log);
        addOption(arguments, LANGUAGE_OPTION, this.language == null ? null : this.language.toLanguageTag());

        addOption(arguments, ACCOUNT_OPTION, this.account);
        addOption(arguments, SEEDS_OPTION, this.seedsFile);

        for (String seed : this.seeds) {
            addOption(arguments, SEED_OPTION, seed);
        }

        addOption(arguments, PEERS_OPTION, this.peersFile);

        if (!this.portMapping) {
            arguments.add(NO_PORT_MAPPING_OPTION);
        }

        addOption(arguments, LAUNCHER_LINK_OPTION, this.launcherLink);
        addOption(arguments, TRANSLATION_PRESET_OPTION, this.translationPreset);
        addOption(arguments, TRANSLATION_DEVICE_OPTION, this.translationDevice);

        addOption(arguments, TASK_OPTION, this.task);
        addOption(arguments, REPLAY_OPTION, this.replay);
        addOption(arguments, JOIN_OPTION, this.join);
        addOption(arguments, INPUT_SCRIPT_OPTION, this.inputScript);
        addOption(arguments, TOOL_OPTION, this.tool);

        if (!this.modArguments.isEmpty()) {
            arguments.add(MOD_ARGUMENTS_SEPARATOR);
            arguments.addAll(this.modArguments);
        }

        return arguments;
    }
}
