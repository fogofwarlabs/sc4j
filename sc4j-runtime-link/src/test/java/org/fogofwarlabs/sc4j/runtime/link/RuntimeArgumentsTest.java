package org.fogofwarlabs.sc4j.runtime.link;

import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Tests the runtime command line: every option, the repeatable {@code --setting}, {@code --seed} and {@code --allow}, the mod arguments after
 * {@code --}, the input script, the control port, writing and reading back, the rejected forms and the exit codes.
 */
final class RuntimeArgumentsTest {
    @Test
    void parse_should_read_every_option_and_the_mod_arguments() {
        RuntimeArguments arguments = RuntimeArguments.parse(new String[]{
                "--mod", "mods/my-mod.jar", "--install", "install", "--settings", "my-mod.json", "--storage", "storage", "--log", "logs",
                "--account", "accounts/0123456789abcdef", "--seeds", "seeds.json", "--seed", "127.0.0.1:7455", "--seed", "[::1]:7456",
                "--peers", "peers.json", "--no-port-mapping", "--launcher-link", "userdata/run/1234.sock",
                "--translation-preset", "index-translate-2b", "--translation-device", "cpu", "--language", "ko",
                "--task", "simulate", "--replay", "game.sc4r", "--join", "192.0.2.2:6121", "--", "--skirmish", "--mod", "x"
        });

        Assertions.assertEquals(Path.of("mods/my-mod.jar").toAbsolutePath(), arguments.findMod());
        Assertions.assertEquals(Path.of("install").toAbsolutePath(), arguments.findInstall());
        Assertions.assertEquals(Path.of("my-mod.json").toAbsolutePath(), arguments.findSettings());
        Assertions.assertEquals(Path.of("storage").toAbsolutePath(), arguments.findStorage());
        Assertions.assertEquals(Path.of("logs").toAbsolutePath(), arguments.findLog());
        Assertions.assertEquals(Path.of("accounts/0123456789abcdef").toAbsolutePath(), arguments.findAccount());
        Assertions.assertEquals(Path.of("seeds.json").toAbsolutePath(), arguments.findSeedsFile());
        Assertions.assertEquals(List.of("127.0.0.1:7455", "[::1]:7456"), arguments.getSeeds());
        Assertions.assertEquals(Path.of("peers.json").toAbsolutePath(), arguments.findPeersFile());
        Assertions.assertTrue(arguments.hasSeedSource());
        Assertions.assertFalse(arguments.isPortMapping());
        Assertions.assertEquals(Path.of("userdata/run/1234.sock").toAbsolutePath(), arguments.findLauncherLink());
        Assertions.assertEquals("index-translate-2b", arguments.findTranslationPreset());
        Assertions.assertEquals("cpu", arguments.findTranslationDevice());
        Assertions.assertEquals(Locale.KOREAN, arguments.findLanguage());
        Assertions.assertEquals("simulate", arguments.findTask());
        Assertions.assertEquals(Path.of("game.sc4r").toAbsolutePath(), arguments.findReplay());
        Assertions.assertEquals("192.0.2.2:6121", arguments.findJoin());
        Assertions.assertNull(arguments.findTool());
        Assertions.assertEquals(List.of("--skirmish", "--mod", "x"), arguments.getModArguments());
        Assertions.assertFalse(arguments.isHelp());
    }

    @Test
    void parse_should_leave_defaults_to_the_runtime_and_offer_no_beacon_link() {
        RuntimeArguments arguments = RuntimeArguments.parse(new String[]{"--mod", "my-mod.jar"});

        Assertions.assertNull(arguments.findInstall());
        Assertions.assertNull(arguments.findSettings());
        Assertions.assertNull(arguments.findStorage());
        Assertions.assertNull(arguments.findLog());
        Assertions.assertNull(arguments.findAccount());
        Assertions.assertNull(arguments.findSeedsFile());
        Assertions.assertEquals(List.of(), arguments.getSeeds());
        Assertions.assertNull(arguments.findPeersFile());
        Assertions.assertFalse(arguments.hasSeedSource(), "a run without a seed source offers no Beacon.Link");
        Assertions.assertTrue(arguments.isPortMapping(), "Beacon.Link sessions map their socket unless told not to");
        Assertions.assertNull(arguments.findLauncherLink(), "a run without a launcher has no link");
        Assertions.assertNull(arguments.findTranslationPreset());
        Assertions.assertNull(arguments.findTranslationDevice());
        Assertions.assertNull(arguments.findLanguage());
        Assertions.assertEquals(List.of(), arguments.getAllowed());
        Assertions.assertFalse(arguments.isEverythingAllowed());
        Assertions.assertFalse(arguments.isStartedByMod());
        Assertions.assertNull(arguments.findTask());
        Assertions.assertEquals(List.of(), arguments.getModArguments());
        Assertions.assertEquals("check", RuntimeArguments.parse(new String[]{"--mod", "a.jar", "--tool", "check"}).findTool());
        Assertions.assertTrue(RuntimeArguments.parse(new String[]{"--help"}).isHelp());
    }

    @Test
    void to_arguments_should_write_what_parse_reads_back() {
        RuntimeArguments written = new RuntimeArguments.Builder().setMod(Path.of("mods", "my mod.jar"))
                                                                 .setInstall(Path.of("install"))
                                                                 .addSeed("127.0.0.1:7455")
                                                                 .setPortMapping(false)
                                                                 .setLanguage(Locale.KOREA)
                                                                 .setTool("maps")
                                                                 .addModArguments(List.of("--all"))
                                                                 .build();
        RuntimeArguments read = RuntimeArguments.parse(written.toArguments().toArray(String[]::new));

        Assertions.assertEquals(written.toArguments(), read.toArguments());
        Assertions.assertEquals(Path.of("mods", "my mod.jar").toAbsolutePath(), read.findMod());
        Assertions.assertEquals(Locale.KOREA, read.findLanguage());
        Assertions.assertEquals("maps", read.findTool());
        Assertions.assertEquals(List.of("--all"), read.getModArguments());
    }

    @Test
    void parse_should_read_the_input_script_of_a_client_run_and_write_it_back() {
        RuntimeArguments arguments = RuntimeArguments.parse(new String[]{"--mod", "a.jar", "--input-script", "steps.txt", "--", "--ums", "x"});

        Assertions.assertEquals(Path.of("steps.txt").toAbsolutePath(), arguments.findInputScript());
        Assertions.assertEquals(arguments.toArguments(), RuntimeArguments.parse(arguments.toArguments().toArray(String[]::new)).toArguments());
        Assertions.assertNull(RuntimeArguments.parse(new String[]{"--mod", "a.jar"}).findInputScript());
    }

    @Test
    void parse_should_read_a_client_run_with_a_hidden_window_and_write_it_back() {
        RuntimeArguments arguments = RuntimeArguments.parse(new String[]{"--mod", "a.jar", "--hidden", "--", "--ums", "x"});

        Assertions.assertTrue(arguments.isHidden());
        Assertions.assertEquals(arguments.toArguments(), RuntimeArguments.parse(arguments.toArguments().toArray(String[]::new)).toArguments());
        Assertions.assertFalse(RuntimeArguments.parse(new String[]{"--mod", "a.jar", "--", "--hidden"}).isHidden());
    }

    @Test
    void parse_should_read_the_control_port_of_a_client_run_and_write_it_back() {
        RuntimeArguments arguments = RuntimeArguments.parse(new String[]{"--mod", "a.jar", "--control", "7460", "--hidden", "--replay", "x.sc4r"});

        Assertions.assertEquals(7460, arguments.findControlPort());
        Assertions.assertEquals(arguments.toArguments(), RuntimeArguments.parse(arguments.toArguments().toArray(String[]::new)).toArguments());
        Assertions.assertEquals(0, RuntimeArguments.parse(new String[]{"--mod", "a.jar", "--control", "0"}).findControlPort());
        Assertions.assertNull(RuntimeArguments.parse(new String[]{"--mod", "a.jar"}).findControlPort());
    }

    @Test
    void parse_should_reject_a_control_port_out_of_range_and_with_an_input_script_a_task_or_a_tool() {
        for (String port : List.of("", "-1", "65536", "any")) {
            Assertions.assertThrows(IllegalArgumentException.class,
                                    () -> RuntimeArguments.parse(new String[]{"--mod", "a.jar", "--control", port}), port);
        }

        for (List<String> other : List.of(List.of("--input-script", "a.txt"), List.of("--task", "simulate"), List.of("--tool", "check"))) {
            Assertions.assertThrows(IllegalArgumentException.class,
                                    () -> RuntimeArguments.parse(new String[]{"--mod", "a.jar", "--control", "0", other.getFirst(), other.getLast()}),
                                    other::toString);
        }
    }

    @Test
    void parse_should_keep_typed_settings_as_written_also_for_a_task_and_a_tool_and_write_them_back() {
        List<String> settings = List.of("dataFolder=data/a b", "server=a=b", "names=x", "names=y", "note=");

        for (List<String> other : List.of(List.<String>of(), List.of("--task", "simulate"), List.of("--tool", "check"))) {
            List<String> options = new ArrayList<>(List.of("--mod", "a.jar"));

            settings.forEach(setting -> options.addAll(List.of("--setting", setting)));
            options.addAll(other);

            RuntimeArguments arguments = RuntimeArguments.parse(options.toArray(String[]::new));

            Assertions.assertEquals(settings, arguments.getTypedSettings());
            Assertions.assertEquals(settings, RuntimeArguments.parse(arguments.toArguments().toArray(String[]::new)).getTypedSettings());
        }
    }

    @Test
    void parse_should_reject_a_typed_setting_without_a_key_or_an_equal_sign() {
        for (String setting : List.of("", "dataFolder", "=value")) {
            Assertions.assertThrows(IllegalArgumentException.class,
                                    () -> RuntimeArguments.parse(new String[]{"--mod", "a.jar", "--setting", setting}), setting);
        }
    }

    @Test
    void parse_should_read_the_permissions_and_options_of_a_run_started_by_a_mod_and_write_them_back() {
        Path folder = Path.of("maps").toAbsolutePath();
        RuntimeArguments arguments = RuntimeArguments.parse(new String[]{
                "--mod", "a.jar", "--allow", "network", "--allow", "read-folder=maps", "--allow", "write-folder=" + folder.resolve("a=b"),
                "--allow", "read-file=x.dat", "--allow", "write-file=saves/../y.dat", "--allow", "all",
                "--started-by-mod", "--tool", "check", "--", "--allow", "network"
        });

        Assertions.assertEquals(List.of(Permission.ofNetwork(),
                                        Permission.ofReadFolder(folder.toString()),
                                        Permission.ofWriteFolder(folder.resolve("a=b").toString()),
                                        Permission.ofReadFile(Path.of("x.dat").toAbsolutePath().toString()),
                                        Permission.ofWriteFile(Path.of("y.dat").toAbsolutePath().toString())), arguments.getAllowed());
        Assertions.assertTrue(arguments.isEverythingAllowed());
        Assertions.assertTrue(arguments.isStartedByMod());
        Assertions.assertEquals(List.of("--allow", "network"), arguments.getModArguments());

        RuntimeArguments read = RuntimeArguments.parse(arguments.toArguments().toArray(String[]::new));

        Assertions.assertEquals(arguments.toArguments(), read.toArguments());
        Assertions.assertEquals(arguments.getAllowed(), read.getAllowed());
        Assertions.assertTrue(read.isEverythingAllowed());
        Assertions.assertTrue(read.isStartedByMod());
    }

    @Test
    void parse_should_reject_permissions_of_another_form() {
        for (String permission : List.of("", "network=x", "read-file", "read-folder=", "READ_FILE=x", "files", "All")) {
            Assertions.assertThrows(IllegalArgumentException.class,
                                    () -> RuntimeArguments.parse(new String[]{"--mod", "a.jar", "--allow", permission}), permission);
        }

        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> RuntimeArguments.parse(new String[]{"--mod", "a.jar", "--started-by-mod", "--started-by-mod"}));
    }

    @Test
    void parse_should_reject_missing_mod_unknown_repeated_and_valueless_options() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> RuntimeArguments.parse(new String[]{"--task", "simulate"}));
        Assertions.assertThrows(IllegalArgumentException.class, () -> RuntimeArguments.parse(new String[]{"--mod", "a.jar", "--skirmish"}));
        Assertions.assertThrows(IllegalArgumentException.class, () -> RuntimeArguments.parse(new String[]{"--mod", "a.jar", "--mod", "b.jar"}));
        Assertions.assertThrows(IllegalArgumentException.class, () -> RuntimeArguments.parse(new String[]{"--mod"}));
        Assertions.assertThrows(IllegalArgumentException.class, () -> RuntimeArguments.parse(new String[]{"--mod", "a.jar", "--log"}));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> RuntimeArguments.parse(new String[]{"--mod", "a.jar", "--peers", "a.json", "--peers", "b.json"}));
        Assertions.assertThrows(IllegalArgumentException.class, () -> RuntimeArguments.parse(new String[]{"--mod", "a.jar", "--language", "!"}));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> RuntimeArguments.parse(new String[]{"--mod", "a.jar", "--tool", "check", "--join", "host:1"}));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> RuntimeArguments.parse(new String[]{"--mod", "a.jar", "--tool", "check", "--task", "simulate"}));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> RuntimeArguments.parse(new String[]{"--mod", "a.jar", "--tool", "check", "--input-script", "a.txt"}));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> RuntimeArguments.parse(new String[]{"--mod", "a.jar", "--task", "simulate", "--input-script", "a.txt"}));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> RuntimeArguments.parse(new String[]{"--mod", "a.jar", "--tool", "check", "--hidden"}));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> RuntimeArguments.parse(new String[]{"--mod", "a.jar", "--task", "simulate", "--hidden"}));
    }

    @Test
    void from_status_should_find_the_exit_codes_of_the_runtime_only() {
        for (RuntimeExitCode exitCode : RuntimeExitCode.values()) {
            Assertions.assertEquals(exitCode, RuntimeExitCode.fromStatus(exitCode.getStatus()));
        }

        Assertions.assertNull(RuntimeExitCode.fromStatus(-1));
        Assertions.assertNull(RuntimeExitCode.fromStatus(4));
    }
}
