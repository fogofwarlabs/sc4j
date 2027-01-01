package org.fogofwarlabs.sc4j.launcher.catalog;

import org.fogofwarlabs.sc4j.base.version.Sc4jVersion;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.launcher.testmod.ClosedMod;
import org.fogofwarlabs.sc4j.launcher.testmod.CodeModUtils;
import org.fogofwarlabs.sc4j.launcher.testmod.DependentMod;
import org.fogofwarlabs.sc4j.launcher.testmod.OpenMod;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationProblem;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Tests {@link ModCodeChecker}: code that is open to mods passes, closed and missing code is a problem, a result is kept until the jar or a
 * required jar changes, and no jar stays open.
 */
final class ModCodeCheckerTest {
    private static @NotNull List<@NotNull ProblemCode> listCodes(@NotNull ValidationResult result) {
        return result.getProblems().stream().map(ValidationProblem::getCode).distinct().toList();
    }

    @Test
    void check_should_tell_closed_code_from_open_code(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory);
        ModCodeChecker checker = new ModCodeChecker(install);

        CodeModUtils.writeRuntime(install);

        Path open = CodeModUtils.writeMod(install, "open", OpenMod.class);
        Path closed = CodeModUtils.writeMod(install, "closed", ClosedMod.class);

        Assertions.assertEquals(List.of(), checker.check(open, List.of()).getProblems());
        Assertions.assertEquals(List.of(ProblemCode.CODE_REFUSED), listCodes(checker.check(closed, List.of())));
    }

    @Test
    void check_should_report_what_the_runtime_does_not_have(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory);

        CodeModUtils.writeRuntime(install, Sc4jVersion.class);

        ValidationResult result = new ModCodeChecker(install).check(CodeModUtils.writeMod(install, "example", OpenMod.class), List.of());

        Assertions.assertEquals(List.of(ProblemCode.CODE_MISSING), listCodes(result), "the launcher's own classes do not count");
    }

    @Test
    void check_should_check_a_jar_again_only_after_it_or_a_required_jar_changed(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory);
        ModCodeChecker checker = new ModCodeChecker(install);

        CodeModUtils.writeRuntime(install);

        Path required = CodeModUtils.writeMod(install, "open", OpenMod.class);
        Path jar = CodeModUtils.writeMod(install, "example", ClosedMod.class);
        ValidationResult first = checker.check(jar, List.of(required));

        Assertions.assertFalse(first.isValid());
        Assertions.assertSame(first, checker.check(jar, List.of(required)));

        CodeModUtils.writeMod(install, "open", DependentMod.class);

        Assertions.assertNotSame(first, checker.check(jar, List.of(required)));

        CodeModUtils.writeMod(install, "example", OpenMod.class);

        Assertions.assertTrue(checker.check(jar, List.of(required)).isValid());
    }

    @Test
    void check_should_leave_no_jar_open(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory);
        ModCodeChecker checker = new ModCodeChecker(install);
        Path library = CodeModUtils.writeRuntime(install);
        Path open = CodeModUtils.writeMod(install, "open", OpenMod.class);
        Path dependent = CodeModUtils.writeMod(install, "dependent", DependentMod.class);
        Path broken = Files.writeString(install.getModsDirectory().resolve("broken.jar"), "no jar");

        Assertions.assertTrue(checker.check(dependent, List.of(open)).isValid());
        Assertions.assertThrows(IOException.class, () -> checker.check(dependent, List.of(open, broken)));

        // Windows deletes no file that is open.
        for (Path file : List.of(library, open, dependent, broken)) {
            Files.delete(file);
        }
    }

    @Test
    void check_should_pass_every_jar_of_an_install_without_a_runtime(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory);

        Assertions.assertTrue(new ModCodeChecker(install).check(CodeModUtils.writeMod(install, "closed", ClosedMod.class), List.of()).isValid());
    }
}
