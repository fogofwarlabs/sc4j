package org.fogofwarlabs.sc4j.base.prompt;

import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.permission.PermissionPrompt;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests that the prompts of a run without anyone to ask end every question at once.
 */
final class UserPromptTest {
    @Test
    void unavailable_should_allow_nothing() {
        UserPrompt prompt = UserPrompt.unavailable();

        Assertions.assertTrue(prompt.ask(List.of(Permission.ofNetwork())).isCompletedExceptionally());
        Assertions.assertTrue(prompt.choose(FileChoiceKind.FILE, new FileChoice.Builder().build()).isCompletedExceptionally());
        Assertions.assertTrue(prompt.openWebsite("https://example.com").isCompletedExceptionally());
        Assertions.assertEquals(List.of(), PermissionPrompt.unavailable().ask(List.of(Permission.ofNetwork())).join());
    }
}
