package org.fogofwarlabs.sc4j.runtime.link;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.permission.PermissionKind;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.*;

/**
 * Holds the command line of the runtime process, which the program that starts the runtime (the launcher) writes and the runtime reads:
 * {@snippet lang = "text":
 * sc4j-runtime --mod <jar> [--install <dir>] [--settings <json>] [--setting <key>=<value>]... [--storage <dir>] [--log <dir>]
 *              [--account <dir>] [--seeds <file>] [--seed <host:port>]... [--peers <file>] [--no-port-mapping]
 *              [--launcher-link <file>] [--translation-preset <id>] [--translation-device automatic|cpu] [--language <tag>]
 *              [--allow <permission>]... [--started-by-mod]
 *              [--task <name>] [--replay <file>] [--join <address>|beaconlink:<room id>] [--input-script <file>] [--control <port>]
 *              [--hidden] [--tool <id>]
 *              [-- <mod, task or tool arguments>]
 *}
 * {@link #parse} reads a process's arguments, {@link #toArguments} writes them back. Paths are absolute and normalized.
 * <p>
 * Every argument after {@code --} belongs to the mod, its task or its tool. For the client of a mod that declares launch options they are
 * those options, added with {@link Builder#addModArguments}: {@code --<key> <value>} each or a declared alias in place of {@code --<key>}, a
 * yes-or-no option as a flag.
 * <p>
 * {@code --allow} grants the mod a permission from the start of the run: {@code network}, or {@code read-file}, {@code write-file},
 * {@code read-folder} or {@code write-folder} with {@code =} and the path. {@code --allow all} answers every question for a permission with
 * yes instead.
 * <p>
 * {@code --setting} sets the value of one of the mod's settings for this run. It overrides the settings value file and does not change the file. The
 * mod host validates the value.
 * <p>
 * Only {@code --setting}, {@code --seed} and {@code --allow} may be given more than once. A setting, a node address, a game to join and a translation
 * device are kept as written. {@code --task} runs a task of the mod instead of its client; {@code --input-script} feeds the client's input from a
 * script file. {@code --control} opens a port through which a program on this computer controls the client and cannot be combined with
 * {@code --input-script}, and {@code --hidden} runs the client without showing its window and without sound. None of the three can be combined with
 * {@code --task}. {@code --tool} runs a tool of the mod and cannot be combined with these three, {@code --task}, {@code --replay} or {@code --join}.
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
                                                  --setting <key>=<value>    a setting of the mod for this run; overrides the settings value file
                                                                             (repeatable)
                                                  --storage <dir>            the mod's storage folder (default: <install>/userdata/mods/<modId>)
                                                  --log <dir>                the log folder (default: <install>/userdata/logs/<modId>)
                                                  --account <dir>            the Beacon.Link account folder (default: a guest account for this run only)
                                                  --seeds <file>             a Beacon.Link node list to contact first
                                                  --seed <host:port>         a Beacon.Link node to contact first (repeatable)
                                                  --peers <file>             the Beacon.Link peers file shared with the computer's other programs (default: none kept)
                                                  --no-port-mapping          do not ask the router to open the Beacon.Link port
                                                  --launcher-link <file>     the socket of the launcher that started the run (token in SC4J_LAUNCHER_LINK_TOKEN)
                                                  --translation-preset <id>  the installed translation preset used without the launcher
                                                  --translation-device <d>   the device of that preset's model: automatic (default) or cpu
                                                  --language <tag>           the user's language, such as en or ko (default: the system's)
                                                  --allow <permission>       a permission of the mod for this run (repeatable): network,
                                                                             read-file=<file>, write-file=<file>, read-folder=<dir> or
                                                                             write-folder=<dir>; all answers every question with yes
                                                  --started-by-mod           a mod started the run: the paths after -- are not the user's
                                                  --task <name>              run a task of the mod, such as simulate, play-replay or network-test
                                                  --replay <file>            play a replay (passed to the client or the task)
                                                  --join <target>            join a game at host:port or beaconlink:<room id> (passed to the client or the task)
                                                  --input-script <file>      feed the client's input from an input script, such as for automated tests
                                                  --control <port>           open a port through which a program on this computer controls the client;
                                                                             0 selects a free port
                                                  --hidden                   run the client without showing its window and without sound
                                                  --tool <id>                run a tool of the mod with the arguments after --, instead of the game
                                                  --help                     print this text
                                                Beacon.Link is offered only with --seeds, --seed or --peers.
                                                Exit codes: 0 normal, 1 run failure, 2 command line or settings error, 3 mod load or validation failure;
                                                a tool that runs to its end sets its own exit code.
                                                """;

    /**
     * The option that grants the mod a permission, or answers every question for one with yes.
     */
    public static final @NotNull String ALLOW_OPTION = "--allow";

    private static final @NotNull String MOD_OPTION = "--mod";
    private static final @NotNull String INSTALL_OPTION = "--install";
    private static final @NotNull String SETTINGS_OPTION = "--settings";
    private static final @NotNull String SETTING_OPTION = "--setting";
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
    private static final @NotNull String STARTED_BY_MOD_OPTION = "--started-by-mod";
    private static final @NotNull String TASK_OPTION = "--task";
    private static final @NotNull String REPLAY_OPTION = "--replay";
    private static final @NotNull String JOIN_OPTION = "--join";
    private static final @NotNull String INPUT_SCRIPT_OPTION = "--input-script";
    private static final @NotNull String CONTROL_OPTION = "--control";
    private static final @NotNull String HIDDEN_OPTION = "--hidden";
    private static final @NotNull String TOOL_OPTION = "--tool";
    private static final @NotNull String HELP_OPTION = "--help";
    private static final @NotNull String SHORT_HELP_OPTION = "-h";
    private static final @NotNull String MOD_ARGUMENTS_SEPARATOR = "--";

    private static final @NotNull Set<@NotNull String> REPEATABLE_OPTIONS = Set.of(SETTING_OPTION, SEED_OPTION, ALLOW_OPTION);

    private static final @NotNull String ALLOW_ALL = "all";
    private static final char PERMISSION_SEPARATOR = '=';
    private static final char SETTING_SEPARATOR = '=';

    private static final int MAXIMUM_PORT = 65535;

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
        private final @NotNull List<@NotNull String> typedSettings;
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

        private final @NotNull List<@NotNull Permission> allowed;
        private boolean everythingAllowed;
        private boolean startedByMod;

        private @Nullable String task;
        private @Nullable Path replay;
        private @Nullable String join;
        private @Nullable Path inputScript;
        private @Nullable Integer controlPort;
        private boolean hidden;
        private @Nullable String tool;

        private final @NotNull List<@NotNull String> modArguments;

        /**
         * Creates a {@link Builder} instance of a command line without options, with port mapping.
         */
        public Builder() {
            this.help = false;
            this.mod  = null;

            this.install       = null;
            this.settings      = null;
            this.typedSettings = new ArrayList<>();
            this.storage       = null;
            this.log           = null;

            this.account     = null;
            this.seedsFile   = null;
            this.seeds       = new ArrayList<>();
            this.peersFile   = null;
            this.portMapping = true;

            this.launcherLink      = null;
            this.translationPreset = null;
            this.translationDevice = null;
            this.language          = null;

            this.allowed           = new ArrayList<>();
            this.everythingAllowed = false;
            this.startedByMod      = false;

            this.task        = null;
            this.replay      = null;
            this.join        = null;
            this.inputScript = null;
            this.controlPort = null;
            this.hidden      = false;
            this.tool        = null;

            this.modArguments = new ArrayList<>();
        }

        /**
         * Sets whether the command line requests the usage ({@code --help}).
         *
         * @param help whether the usage is requested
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
         * Adds a value of one of the mod's settings for this run ({@code --setting}).
         *
         * @param setting the setting as written, {@code key=value}
         * @return this instance for chaining
         */
        public @NotNull Builder addTypedSetting(@NotNull String setting) {
            this.typedSettings.add(setting);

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
         * @param account the folder, or {@code null} for a guest account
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
         * Sets the user's language ({@code --language}).
         *
         * @param language the language, or {@code null} for the operating system's
         * @return this instance for chaining
         */
        public @NotNull Builder setLanguage(@Nullable Locale language) {
            this.language = language;

            return this;
        }

        /**
         * Adds a permission the mod has from the start of the run ({@code --allow}).
         *
         * @param permission the permission
         * @return this instance for chaining
         */
        public @NotNull Builder addAllowed(@NotNull Permission permission) {
            this.allowed.add(permission);

            return this;
        }

        /**
         * Sets whether every question for a permission is answered with yes ({@code --allow all}), for a run without the launcher.
         *
         * @param everythingAllowed whether every question is answered with yes
         * @return this instance for chaining
         */
        public @NotNull Builder setEverythingAllowed(boolean everythingAllowed) {
            this.everythingAllowed = everythingAllowed;

            return this;
        }

        /**
         * Sets whether a mod started the run ({@code --started-by-mod}): the paths after {@code --} are not the user's.
         *
         * @param startedByMod whether a mod started the run
         * @return this instance for chaining
         */
        public @NotNull Builder setStartedByMod(boolean startedByMod) {
            this.startedByMod = startedByMod;

            return this;
        }

        /**
         * Sets the task to run ({@code --task}).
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
         * Sets the port of this computer through which a program controls the client ({@code --control}).
         *
         * @param controlPort the port, {@code 0} for a free one, or {@code null} for no control port
         * @return this instance for chaining
         */
        public @NotNull Builder setControlPort(@Nullable Integer controlPort) {
            this.controlPort = controlPort;

            return this;
        }

        /**
         * Sets whether the client runs without showing its window and without sound ({@code --hidden}).
         *
         * @param hidden whether the client is hidden
         * @return this instance for chaining
         */
        public @NotNull Builder setHidden(boolean hidden) {
            this.hidden = hidden;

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
         * @throws IllegalArgumentException if the mod jar is missing without {@code --help}, a tool comes with a task, a replay, a game to join, an input script, {@code --control} or {@code --hidden}, a task comes with an input script, {@code --control} or {@code --hidden}, {@code --control} comes with an input script, or the control port is not from {@code 0} to {@code 65535}
         */
        public @NotNull RuntimeArguments build() {
            if (this.mod == null && !this.help) {
                throw Exceptions.newIllegalArgumentException("The option {0} is required.", MOD_OPTION);
            }

            boolean clientOnly = this.inputScript != null || this.controlPort != null || this.hidden;

            if (this.tool != null && (this.task != null || this.replay != null || this.join != null || clientOnly)) {
                throw Exceptions.newIllegalArgumentException("The option {0} cannot be combined with {1}, {2}, {3}, {4}, {5} or {6}.",
                                                             TOOL_OPTION, TASK_OPTION, REPLAY_OPTION, JOIN_OPTION,
                                                             INPUT_SCRIPT_OPTION, CONTROL_OPTION, HIDDEN_OPTION);
            }

            if (this.task != null && clientOnly) {
                throw Exceptions.newIllegalArgumentException("The option {0} cannot be combined with {1}, {2} or {3}.",
                                                             TASK_OPTION, INPUT_SCRIPT_OPTION, CONTROL_OPTION, HIDDEN_OPTION);
            }

            if (this.controlPort != null && this.inputScript != null) {
                throw Exceptions.newIllegalArgumentException("The option {0} cannot be combined with {1}.", CONTROL_OPTION, INPUT_SCRIPT_OPTION);
            }

            if (this.controlPort != null && (this.controlPort < 0 || this.controlPort > MAXIMUM_PORT)) {
                throw Exceptions.newIllegalArgumentException("The option {0} requires a port from 0 to {1}, not {2}.",
                                                             CONTROL_OPTION, MAXIMUM_PORT, this.controlPort);
            }

            return new RuntimeArguments(this);
        }
    }

    /**
     * Parses the runtime's process arguments. Every option except {@code --setting}, {@code --seed} and {@code --allow} may be given once, and
     * {@code --mod} is required unless {@code --help} is given. The options that cannot be combined are those of {@link Builder#build()}. A
     * relative path starts at the current folder; a path in a setting is kept as written.
     *
     * @param arguments the process arguments
     * @return the created {@link RuntimeArguments} instance
     * @throws IllegalArgumentException if an option is unknown or lacks its value, a value is invalid, or a rule above is broken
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

            if (!seen.add(argument) && !REPEATABLE_OPTIONS.contains(argument)) {
                throw Exceptions.newIllegalArgumentException("The option {0} is given twice.", argument);
            }

            switch (argument) {
                case NO_PORT_MAPPING_OPTION -> builder.setPortMapping(false);
                case STARTED_BY_MOD_OPTION -> builder.setStartedByMod(true);
                case HIDDEN_OPTION -> builder.setHidden(true);
                case HELP_OPTION, SHORT_HELP_OPTION -> builder.setHelp(true);
                case MOD_OPTION, INSTALL_OPTION, SETTINGS_OPTION, SETTING_OPTION, STORAGE_OPTION, LOG_OPTION,
                     ACCOUNT_OPTION, SEEDS_OPTION, SEED_OPTION, PEERS_OPTION,
                     LAUNCHER_LINK_OPTION, TRANSLATION_PRESET_OPTION, TRANSLATION_DEVICE_OPTION, LANGUAGE_OPTION,
                     ALLOW_OPTION,
                     TASK_OPTION, REPLAY_OPTION, JOIN_OPTION, INPUT_SCRIPT_OPTION, CONTROL_OPTION, TOOL_OPTION -> {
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
            case SETTING_OPTION -> builder.addTypedSetting(parseSetting(value));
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
            case ALLOW_OPTION -> {
                if (value.equals(ALLOW_ALL)) {
                    builder.setEverythingAllowed(true);
                } else {
                    builder.addAllowed(parsePermission(value));
                }
            }
            case TASK_OPTION -> builder.setTask(value);
            case REPLAY_OPTION -> builder.setReplay(parsePath(option, value));
            case JOIN_OPTION -> builder.setJoin(value);
            case INPUT_SCRIPT_OPTION -> builder.setInputScript(parsePath(option, value));
            case CONTROL_OPTION -> builder.setControlPort(parsePort(value));
            default -> builder.setTool(value);
        }
    }

    /**
     * Describes a permission as the option {@value #ALLOW_OPTION} accepts it, such as {@code read-folder=C:\Data}.
     *
     * @param permission the permission
     * @return the value of the option
     */
    public static @NotNull String describePermission(@NotNull Permission permission) {
        String name = getOptionName(permission.getKind());

        return permission.findLocation() == null ? name : name + PERMISSION_SEPARATOR + permission.findLocation();
    }

    private static @NotNull String parseSetting(@NotNull String value) {
        if (value.indexOf(SETTING_SEPARATOR) <= 0) {
            throw Exceptions.newIllegalArgumentException("The option {0} requires <key>=<value>, not {1}.", SETTING_OPTION, value);
        }

        return value;
    }

    private static @NotNull Locale parseLanguage(@NotNull String value) {
        Locale locale = Locale.forLanguageTag(value);

        if (locale.getLanguage().isEmpty()) {
            throw Exceptions.newIllegalArgumentException("The option {0} names no language: {1}", LANGUAGE_OPTION, value);
        }

        return locale;
    }

    private static int parsePort(@NotNull String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            throw Exceptions.newIllegalArgumentException(exception, "The option {0} requires a port, not {1}.", CONTROL_OPTION, value);
        }
    }

    private static @NotNull Permission parsePermission(@NotNull String value) {
        int separator = value.indexOf(PERMISSION_SEPARATOR);
        String name = separator < 0 ? value : value.substring(0, separator);
        String location = separator < 0 ? "" : value.substring(separator + 1);

        for (PermissionKind kind : PermissionKind.values()) {
            if (!name.equals(getOptionName(kind))) {
                continue;
            }

            if (kind == PermissionKind.NETWORK && separator < 0) {
                return Permission.ofNetwork();
            }

            if (kind != PermissionKind.NETWORK && !location.isEmpty()) {
                return Permission.of(kind, parsePath(ALLOW_OPTION, location).toAbsolutePath().toString());
            }
        }

        throw Exceptions.newIllegalArgumentException("The option {0} requires network, read-file=<file>, write-file=<file>, read-folder=<dir>, " +
                                                     "write-folder=<dir> or all, not {1}.", ALLOW_OPTION, value);
    }

    private static @NotNull Path parsePath(@NotNull String option, @NotNull String value) {
        try {
            return Path.of(value);
        } catch (InvalidPathException exception) {
            throw Exceptions.newIllegalArgumentException(exception, "The option {0} has an invalid path: {1}", option, value);
        }
    }

    private static @NotNull String getOptionName(@NotNull PermissionKind kind) {
        return kind.name().toLowerCase(Locale.ROOT).replace('_', '-');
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
    private final @NotNull List<@NotNull String> typedSettings;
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

    private final @NotNull List<@NotNull Permission> allowed;
    private final boolean everythingAllowed;
    private final boolean startedByMod;

    private final @Nullable String task;
    private final @Nullable Path replay;
    private final @Nullable String join;
    private final @Nullable Path inputScript;
    private final @Nullable Integer controlPort;
    private final boolean hidden;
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

        this.install       = builder.install;
        this.settings      = builder.settings;
        this.typedSettings = List.copyOf(builder.typedSettings);
        this.storage       = builder.storage;
        this.log           = builder.log;

        this.account     = builder.account;
        this.seedsFile   = builder.seedsFile;
        this.seeds       = List.copyOf(builder.seeds);
        this.peersFile   = builder.peersFile;
        this.portMapping = builder.portMapping;

        this.launcherLink      = builder.launcherLink;
        this.translationPreset = builder.translationPreset;
        this.translationDevice = builder.translationDevice;
        this.language          = builder.language;

        this.allowed           = List.copyOf(builder.allowed);
        this.everythingAllowed = builder.everythingAllowed;
        this.startedByMod      = builder.startedByMod;

        this.task        = builder.task;
        this.replay      = builder.replay;
        this.join        = builder.join;
        this.inputScript = builder.inputScript;
        this.controlPort = builder.controlPort;
        this.hidden      = builder.hidden;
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
    public @Nullable Path findMod() {
        return this.mod;
    }

    /**
     * @return the install folder ({@code --install}), or {@code null} to detect it from the runtime location
     */
    public @Nullable Path findInstall() {
        return this.install;
    }

    /**
     * @return the settings value file ({@code --settings}), or {@code null} for the install's default
     */
    public @Nullable Path findSettings() {
        return this.settings;
    }

    /**
     * @return the values of the mod's settings for this run ({@code --setting}) as written, {@code key=value}, in command line order
     */
    public @NotNull List<@NotNull String> getTypedSettings() {
        return this.typedSettings;
    }

    /**
     * @return the mod's storage folder ({@code --storage}), or {@code null} for the install's default
     */
    public @Nullable Path findStorage() {
        return this.storage;
    }

    /**
     * @return the log folder ({@code --log}), or {@code null} for the install's default
     */
    public @Nullable Path findLog() {
        return this.log;
    }

    /**
     * @return the account folder of the run ({@code --account}), or {@code null} for a guest account
     */
    public @Nullable Path findAccount() {
        return this.account;
    }

    /**
     * @return the node list of seeds ({@code --seeds}), or {@code null} if none is given
     */
    public @Nullable Path findSeedsFile() {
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
    public @Nullable Path findPeersFile() {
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
    public @Nullable Path findLauncherLink() {
        return this.launcherLink;
    }

    /**
     * @return the id of the translation preset used without the launcher ({@code --translation-preset}), or {@code null} for none
     */
    public @Nullable String findTranslationPreset() {
        return this.translationPreset;
    }

    /**
     * @return the device the model of the translation preset runs on as written ({@code --translation-device}), or {@code null} for the default
     */
    public @Nullable String findTranslationDevice() {
        return this.translationDevice;
    }

    /**
     * @return the user's language ({@code --language}), or {@code null} for the operating system's
     */
    public @Nullable Locale findLanguage() {
        return this.language;
    }

    /**
     * @return the permissions the mod has from the start of the run ({@code --allow}), in command line order
     */
    public @NotNull List<@NotNull Permission> getAllowed() {
        return this.allowed;
    }

    /**
     * @return {@code true} if every question for a permission is answered with yes ({@code --allow all}), {@code false} otherwise
     */
    public boolean isEverythingAllowed() {
        return this.everythingAllowed;
    }

    /**
     * @return {@code true} if a mod started the run ({@code --started-by-mod}), {@code false} if the user or the launcher did
     */
    public boolean isStartedByMod() {
        return this.startedByMod;
    }

    /**
     * @return the task to run ({@code --task}), or {@code null} to run the mod's client
     */
    public @Nullable String findTask() {
        return this.task;
    }

    /**
     * @return the replay to play ({@code --replay}), or {@code null} for none
     */
    public @Nullable Path findReplay() {
        return this.replay;
    }

    /**
     * @return the game to join as written ({@code --join}), or {@code null} for none
     */
    public @Nullable String findJoin() {
        return this.join;
    }

    /**
     * @return the input script of the client ({@code --input-script}), or {@code null} for none
     */
    public @Nullable Path findInputScript() {
        return this.inputScript;
    }

    /**
     * @return the port of this computer through which a program controls the client ({@code --control}), {@code 0} for a free one, or {@code null} for none
     */
    public @Nullable Integer findControlPort() {
        return this.controlPort;
    }

    /**
     * @return {@code true} if the client runs without showing its window and without sound ({@code --hidden}), {@code false} otherwise
     */
    public boolean isHidden() {
        return this.hidden;
    }

    /**
     * @return the id of the mod's tool to run ({@code --tool}), or {@code null} to run the game
     */
    public @Nullable String findTool() {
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
     * the launcher's link and translation, the permissions, then what to run and the mod arguments. {@link #parse} reads them back to an equal
     * command line.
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

        for (String setting : this.typedSettings) {
            addOption(arguments, SETTING_OPTION, setting);
        }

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

        for (Permission permission : this.allowed) {
            addOption(arguments, ALLOW_OPTION, describePermission(permission));
        }

        if (this.everythingAllowed) {
            addOption(arguments, ALLOW_OPTION, ALLOW_ALL);
        }

        if (this.startedByMod) {
            arguments.add(STARTED_BY_MOD_OPTION);
        }

        addOption(arguments, TASK_OPTION, this.task);
        addOption(arguments, REPLAY_OPTION, this.replay);
        addOption(arguments, JOIN_OPTION, this.join);
        addOption(arguments, INPUT_SCRIPT_OPTION, this.inputScript);
        addOption(arguments, CONTROL_OPTION, this.controlPort);

        if (this.hidden) {
            arguments.add(HIDDEN_OPTION);
        }

        addOption(arguments, TOOL_OPTION, this.tool);

        if (!this.modArguments.isEmpty()) {
            arguments.add(MOD_ARGUMENTS_SEPARATOR);
            arguments.addAll(this.modArguments);
        }

        return arguments;
    }
}
