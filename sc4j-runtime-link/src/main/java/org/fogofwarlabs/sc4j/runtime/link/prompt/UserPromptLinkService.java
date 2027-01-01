package org.fogofwarlabs.sc4j.runtime.link.prompt;

import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.prompt.FileChoice;
import org.fogofwarlabs.sc4j.base.prompt.FileChoiceKind;
import org.fogofwarlabs.sc4j.base.prompt.UserPrompt;
import org.fogofwarlabs.sc4j.runtime.link.LinkRequestHandler;
import org.jetbrains.annotations.NotNull;

import java.io.DataInputStream;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Answers the questions that the runtime sends over the launcher link with the launcher's {@link UserPrompt}: the handler of the service
 * {@value #SERVICE_NAME}. A payload that is not a question answers with a failure. A question names no mod; the prompt belongs to the
 * launcher's run.
 */
public final class UserPromptLinkService implements LinkRequestHandler {
    /**
     * The name of the prompt service on the launcher link.
     */
    public static final @NotNull String SERVICE_NAME = "prompt";

    private final @NotNull UserPrompt prompt;

    /**
     * Creates a {@link UserPromptLinkService} instance.
     *
     * @param prompt the prompt that asks the user
     */
    public UserPromptLinkService(@NotNull UserPrompt prompt) {
        this.prompt = prompt;
    }

    /**
     * Handles a request. A future that fails, or an exception thrown here, answers the client with a failure that carries the message.
     *
     * @param payload the request payload
     * @return the future of the response payload
     */
    @Override
    public @NotNull CompletableFuture<byte @NotNull []> handle(byte @NotNull [] payload) {
        try (DataInputStream input = UserPromptCodecUtils.openPayload(payload)) {
            return switch (UserPromptCodecUtils.readEnum(input, UserPromptCodecUtils.Question.class)) {
                case PERMISSIONS -> {
                    List<Permission> permissions = UserPromptCodecUtils.readPermissions(input);

                    UserPromptCodecUtils.checkEnd(input);

                    yield this.prompt.ask(permissions).thenApply(UserPromptCodecUtils::encodePermissions);
                }
                case FILES -> {
                    FileChoiceKind kind = UserPromptCodecUtils.readEnum(input, FileChoiceKind.class);
                    FileChoice choice = UserPromptCodecUtils.readFileChoice(input);

                    UserPromptCodecUtils.checkEnd(input);

                    yield this.prompt.choose(kind, choice).thenApply(UserPromptCodecUtils::encodePermissions);
                }
                case WEBSITE -> {
                    String address = UserPromptCodecUtils.readText(input);

                    UserPromptCodecUtils.checkEnd(input);

                    yield this.prompt.openWebsite(address).thenApply(UserPromptCodecUtils::encodeOpened);
                }
            };
        } catch (IOException exception) {
            return CompletableFuture.failedFuture(exception);
        }
    }
}
