package org.fogofwarlabs.sc4j.runtime.session;

import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.ModFiles;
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
 * Tests the commands of new runs of the runtime with the running mod: the runtime options of the mod and the mod arguments, and the program of
 * a run from the class path.
 */
final class ModRuntimeStarterTest {
    @Test
    void create_command_should_name_the_install_the_mod_and_its_files_before_the_mod_arguments(@TempDir @NotNull Path directory) {
        InstallLayout install = InstallLayout.of(directory);
        ModFiles files = install.getModFiles("example");
        Path modJar = directory.resolve("mods").resolve("example.jar");
        ClasspathRuntimeProgram program = ClasspathRuntimeProgram.create(directory, false, List.of(), List.of(directory), "main.Main");
        RuntimeCommand command = new ModRuntimeStarter(program, install, modJar, files, Locale.KOREAN).createCommand(List.of("--ums", "map.scx"))
                                                                                                      .build();
        RuntimeArguments arguments = RuntimeArguments.parse(command.getArguments().toArray(String[]::new));

        Assertions.assertSame(program, command.getProgram());
        Assertions.assertEquals(install.getRoot(), arguments.getInstall());
        Assertions.assertEquals(modJar, arguments.getMod());
        Assertions.assertEquals(files.getSettingsFile(), arguments.getSettings());
        Assertions.assertEquals(files.getStorageDirectory(), arguments.getStorage());
        Assertions.assertEquals(files.getLogDirectory(), arguments.getLog());
        Assertions.assertEquals(Locale.KOREAN, arguments.getLanguage());
        Assertions.assertEquals(List.of("--ums", "map.scx"), arguments.getModArguments());
        Assertions.assertEquals(install.getRoot(), command.getWorkingDirectory());
    }

    @Test
    void find_current_program_should_use_the_class_path_outside_the_install(@TempDir @NotNull Path directory) {
        RuntimeProgram program = ModRuntimeStarter.findCurrentProgram(InstallLayout.of(directory));

        Assertions.assertInstanceOf(ClasspathRuntimeProgram.class, program);
        Assertions.assertEquals(RuntimeMain.class.getName(), program.createArguments(List.of()).getLast());
    }
}
