package org.fogofwarlabs.sc4j.runtime.session;

import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.permission.PermissionPrompt;
import org.fogofwarlabs.sc4j.base.permission.PermissionStore;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.ModLayout;
import org.fogofwarlabs.sc4j.install.runtime.ClasspathRuntimeProgram;
import org.fogofwarlabs.sc4j.install.runtime.RuntimeCommand;
import org.fogofwarlabs.sc4j.install.runtime.RuntimeProgram;
import org.fogofwarlabs.sc4j.runtime.RuntimeMain;
import org.fogofwarlabs.sc4j.runtime.link.RuntimeArguments;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Tests the commands of new runs of the runtime with the running mod: the runtime options of the mod, what the running run may do and the mod
 * arguments, and the program of a run from the class path.
 */
final class ModRuntimeStarterTest {
    private static @NotNull RuntimeArguments parse(@NotNull RuntimeCommand command) {
        return RuntimeArguments.parse(command.getArguments().toArray(String[]::new));
    }

    @Test
    void create_command_should_name_the_install_the_mod_and_its_files_before_the_mod_arguments(@TempDir @NotNull Path directory) {
        InstallLayout install = InstallLayout.of(directory);
        ModLayout modLayout = install.getModLayout("example");
        Path modJar = directory.resolve("mods").resolve("example.jar");
        PermissionStore permissions = new PermissionStore(modLayout.getStorageDirectory(), PermissionPrompt.unavailable(), Runnable::run);
        RuntimeArguments running = new RuntimeArguments.Builder().setMod(modJar).setLanguage(Locale.KOREAN).build();
        ClasspathRuntimeProgram program = ClasspathRuntimeProgram.create(directory, false, List.of(), List.of(directory), "main.Main");
        ModRuntimeStarter starter = new ModRuntimeStarter(program, install, modJar, modLayout, permissions, running);
        RuntimeCommand command = starter.createCommand(List.of("--ums", "map.scx"));
        RuntimeArguments arguments = parse(command);

        Assertions.assertSame(program, command.getProgram());
        Assertions.assertEquals(install.getRoot(), arguments.findInstall());
        Assertions.assertEquals(modJar, arguments.findMod());
        Assertions.assertEquals(modLayout.getSettingsFile(), arguments.findSettings());
        Assertions.assertEquals(modLayout.getStorageDirectory(), arguments.findStorage());
        Assertions.assertEquals(modLayout.getLogDirectory(), arguments.findLog());
        Assertions.assertEquals(Locale.KOREAN, arguments.findLanguage());
        Assertions.assertEquals(List.of("--ums", "map.scx"), arguments.getModArguments());
        Assertions.assertEquals(Path.of("").toAbsolutePath(), command.findWorkingDirectory(), "relative paths name the same files");
    }

    @Test
    void create_command_should_pass_on_what_the_run_may_do_and_nothing_the_mod_adds(@TempDir @NotNull Path directory) {
        InstallLayout install = InstallLayout.of(directory);
        ModLayout modLayout = install.getModLayout("example");
        Path modJar = directory.resolve("mods").resolve("example.jar");
        PermissionStore permissions = new PermissionStore(modLayout.getStorageDirectory(), PermissionPrompt.unavailable(), Runnable::run);
        RuntimeProgram program = ModRuntimeStarter.findCurrentProgram(install);
        List<Permission> grants = List.of(Permission.ofNetwork(), Permission.ofReadFolder(directory.resolve("maps").toString()));
        RuntimeArguments plain = new RuntimeArguments.Builder().setMod(modJar).build();
        RuntimeArguments open = new RuntimeArguments.Builder().setMod(modJar)
                                                              .setEverythingAllowed(true)
                                                              .setControlPort(0)
                                                              .addTypedSetting("volume=7")
                                                              .addTypedSetting("data=data")
                                                              .build();

        grants.forEach(permissions::grant);

        List<String> modArguments = List.of("--allow", "all", "--play", "secret.txt");
        RuntimeArguments started = parse(new ModRuntimeStarter(program, install, modJar, modLayout, permissions, plain).createCommand(modArguments));
        RuntimeArguments startedOpen = parse(new ModRuntimeStarter(program, install, modJar, modLayout, permissions, open).createCommand(List.of()));

        Assertions.assertEquals(grants, started.getAllowed());
        Assertions.assertFalse(started.isEverythingAllowed());
        Assertions.assertTrue(started.isStartedByMod());
        Assertions.assertEquals(modArguments, started.getModArguments());

        Assertions.assertTrue(startedOpen.isEverythingAllowed());
        Assertions.assertEquals(List.of("volume=7", "data=data"), startedOpen.getTypedSettings());
        Assertions.assertNull(startedOpen.findControlPort());
    }

    @Test
    void find_current_program_should_use_the_class_path_outside_the_install(@TempDir @NotNull Path directory) {
        RuntimeProgram program = ModRuntimeStarter.findCurrentProgram(InstallLayout.of(directory));

        Assertions.assertInstanceOf(ClasspathRuntimeProgram.class, program);
        Assertions.assertEquals(RuntimeMain.class.getName(), program.createArguments(List.of()).getLast());
    }
}
