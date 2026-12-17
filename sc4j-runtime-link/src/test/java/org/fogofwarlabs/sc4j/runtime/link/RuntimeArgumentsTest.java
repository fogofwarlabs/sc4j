package org.fogofwarlabs.sc4j.runtime.link;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Tests the runtime command line: every option, the repeatable {@code --seed}, the mod arguments after {@code --}, the input script, writing and
 * reading back, the rejected forms and the exit codes.
 */
final class RuntimeArgumentsTest {
    @Test
    void parse_should_read_every_option_and_the_mod_arguments() {
        RuntimeArguments arguments = RuntimeArguments.parse(new String[]{
                "--mod", "mods/my-mod.jar", "--install", "install", "--settings", "my-mod.json", "--storage", "storage", "--log", "logs",
                "--account", "accounts/0123456789abcdef", "--seeds", "seeds.json", "--seed", "127.0.0.1:7455", "--seed", "[::1]:7456",
                "--peers", "peers.json", "--no-port-mapping", "--launcher-link", "userdata/run/launcher-1234.sock",
                "--translation-preset", "index-translate-2b", "--translation-device", "cpu", "--language", "ko",
                "--task", "simulate", "--replay", "game.sc4r", "--join", "192.0.2.2:6121", "--", "--skirmish", "--mod", "x"
        });

        Assertions.assertEquals(Path.of("mods/my-mod.jar").toAbsolutePath(), arguments.getMod());
        Assertions.assertEquals(Path.of("install").toAbsolutePath(), arguments.getInstall());
        Assertions.assertEquals(Path.of("my-mod.json").toAbsolutePath(), arguments.getSettings());
        Assertions.assertEquals(Path.of("storage").toAbsolutePath(), arguments.getStorage());
        Assertions.assertEquals(Path.of("logs").toAbsolutePath(), arguments.getLog());
        Assertions.assertEquals(Path.of("accounts/0123456789abcdef").toAbsolutePath(), arguments.getAccount());
        Assertions.assertEquals(Path.of("seeds.json").toAbsolutePath(), arguments.getSeedsFile());
        Assertions.assertEquals(List.of("127.0.0.1:7455", "[::1]:7456"), arguments.getSeeds());
        Assertions.assertEquals(Path.of("peers.json").toAbsolutePath(), arguments.getPeersFile());
        Assertions.assertTrue(arguments.hasSeedSource());
        Assertions.assertFalse(arguments.isPortMapping());
        Assertions.assertEquals(Path.of("userdata/run/launcher-1234.sock").toAbsolutePath(), arguments.getLauncherLink());
        Assertions.assertEquals("index-translate-2b", arguments.getTranslationPreset());
        Assertions.assertEquals("cpu", arguments.getTranslationDevice());
        Assertions.assertEquals(Locale.KOREAN, arguments.getLanguage());
        Assertions.assertEquals("simulate", arguments.getTask());
        Assertions.assertEquals(Path.of("game.sc4r").toAbsolutePath(), arguments.getReplay());
        Assertions.assertEquals("192.0.2.2:6121", arguments.getJoin());
        Assertions.assertNull(arguments.getTool());
        Assertions.assertEquals(List.of("--skirmish", "--mod", "x"), arguments.getModArguments());
        Assertions.assertFalse(arguments.isHelp());
    }

    @Test
    void parse_should_leave_defaults_to_the_runtime_and_offer_no_beacon_link() {
        RuntimeArguments arguments = RuntimeArguments.parse(new String[]{"--mod", "my-mod.jar"});

        Assertions.assertNull(arguments.getInstall());
        Assertions.assertNull(arguments.getSettings());
        Assertions.assertNull(arguments.getStorage());
        Assertions.assertNull(arguments.getLog());
        Assertions.assertNull(arguments.getAccount());
        Assertions.assertNull(arguments.getSeedsFile());
        Assertions.assertEquals(List.of(), arguments.getSeeds());
        Assertions.assertNull(arguments.getPeersFile());
        Assertions.assertFalse(arguments.hasSeedSource(), "a run without a seed source offers no Beacon.Link");
        Assertions.assertTrue(arguments.isPortMapping(), "Beacon.Link sessions map their socket unless told not to");
        Assertions.assertNull(arguments.getLauncherLink(), "a run without a launcher has no link");
        Assertions.assertNull(arguments.getTranslationPreset());
        Assertions.assertNull(arguments.getTranslationDevice());
        Assertions.assertNull(arguments.getLanguage());
        Assertions.assertNull(arguments.getTask());
        Assertions.assertEquals(List.of(), arguments.getModArguments());
        Assertions.assertEquals("check", RuntimeArguments.parse(new String[]{"--mod", "a.jar", "--tool", "check"}).getTool());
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
        Assertions.assertEquals(Path.of("mods", "my mod.jar").toAbsolutePath(), read.getMod());
        Assertions.assertEquals(Locale.KOREA, read.getLanguage());
        Assertions.assertEquals("maps", read.getTool());
        Assertions.assertEquals(List.of("--all"), read.getModArguments());
    }

    @Test
    void parse_should_read_the_input_script_of_a_client_run_and_write_it_back() {
        RuntimeArguments arguments = RuntimeArguments.parse(new String[]{"--mod", "a.jar", "--input-script", "steps.txt", "--", "--ums", "x"});

        Assertions.assertEquals(Path.of("steps.txt").toAbsolutePath(), arguments.getInputScript());
        Assertions.assertEquals(arguments.toArguments(), RuntimeArguments.parse(arguments.toArguments().toArray(String[]::new)).toArguments());
        Assertions.assertNull(RuntimeArguments.parse(new String[]{"--mod", "a.jar"}).getInputScript());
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
