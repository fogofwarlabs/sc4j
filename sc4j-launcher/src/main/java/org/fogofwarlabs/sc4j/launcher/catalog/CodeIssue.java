package org.fogofwarlabs.sc4j.launcher.catalog;

import org.fogofwarlabs.sc4j.launcher.i18n.LauncherTexts;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationProblem;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Reports that the code of a mod did not pass the check: it uses what is not open to mods, or what this engine version does not have. The user
 * reads one sentence; the elements are for the author.
 */
public final class CodeIssue implements ModIssue {
    private static final @NotNull String REFUSED_KEY = "issue.code.refused";
    private static final @NotNull String UNFIT_KEY = "issue.code.unfit";
    private static final @NotNull String DETAIL_SEPARATOR = "; ";
    private static final int SHOWN_PROBLEMS = 3;

    private final @NotNull ValidationResult result;

    /**
     * Creates a {@link CodeIssue} instance.
     *
     * @param result the result of the check, with at least one problem
     */
    public CodeIssue(@NotNull ValidationResult result) {
        this.result = result;
    }

    /**
     * @return the result of the check
     */
    public @NotNull ValidationResult getResult() {
        return this.result;
    }

    /**
     * @return {@link ModStatus#ERROR}
     */
    @Override
    public @NotNull ModStatus getStatus() {
        return ModStatus.ERROR;
    }

    /**
     * Describes the issue for the user.
     *
     * @param texts the launcher texts of the display language
     * @return the localized reason
     */
    @Override
    public @NotNull String describe(@NotNull LauncherTexts texts) {
        boolean unfit = this.result.getProblems().stream().allMatch(problem -> problem.getCode() == ProblemCode.CODE_MISSING);

        return texts.get(unfit ? UNFIT_KEY : REFUSED_KEY);
    }

    /**
     * Describes the first problems on one line in English, for the console and for copied reports.
     *
     * @return the technical description, such as {@code code.refused (java.nio.file.Files): Use LocalFile. In: org.example.Saver}
     */
    @Override
    public @NotNull String describeDetail() {
        List<ValidationProblem> problems = this.result.getProblems();
        List<String> parts = new ArrayList<>();

        for (ValidationProblem problem : problems.subList(0, Math.min(SHOWN_PROBLEMS, problems.size()))) {
            parts.add(problem.describe());
        }

        if (problems.size() > SHOWN_PROBLEMS) {
            parts.add(problems.size() - SHOWN_PROBLEMS + " more");
        }

        return String.join(DETAIL_SEPARATOR, parts);
    }
}
