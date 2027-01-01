package org.fogofwarlabs.sc4j.translate.link;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.fogofwarlabs.sc4j.runtime.link.LauncherLinkClient;
import org.fogofwarlabs.sc4j.translate.Translation;
import org.fogofwarlabs.sc4j.translate.TranslationRequest;
import org.fogofwarlabs.sc4j.translate.TranslationStatus;
import org.fogofwarlabs.sc4j.translate.Translator;
import org.fogofwarlabs.sc4j.translate.service.TranslationService;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * Translates through the {@value TranslationLinkService#SERVICE_NAME} service of the launcher that started the runtime; each request carries
 * its whole context. Once the link is closed, and for a request that failed because the link closed, it translates with a local
 * {@link TranslationService} that it creates from its factory on the first such request; without a factory those requests answer
 * {@link TranslationStatus#UNAVAILABLE}. A request that the launcher fails while the link is open, whose answer cannot be read, or that the
 * local service cannot translate, also answers {@link TranslationStatus#UNAVAILABLE}.
 */
public final class LinkTranslator implements Translator, AutoCloseable {
    private static final @NotNull Logger LOGGER = Logger.of(LinkTranslator.class);

    private final @NotNull LauncherLinkClient link;
    private final @Nullable Supplier<@NotNull TranslationService> localFactory;

    private final @NotNull Object lock;
    private @Nullable TranslationService local;
    private boolean closed;

    /**
     * Creates a {@link LinkTranslator} instance.
     *
     * @param link         the link to the launcher, which the caller closes
     * @param localFactory creates the local service used once the link is closed, or {@code null} when there is none
     */
    public LinkTranslator(@NotNull LauncherLinkClient link, @Nullable Supplier<@NotNull TranslationService> localFactory) {
        this.link         = link;
        this.localFactory = localFactory;

        this.lock   = new Object();
        this.local  = null;
        this.closed = false;
    }

    /**
     * @return {@code true} if the translator has created its local service, {@code false} otherwise
     */
    public boolean isLocal() {
        synchronized (this.lock) {
            return this.local != null;
        }
    }

    /**
     * Translates a text.
     *
     * @param request the request
     * @return the future of the translation, completed on a worker thread or at once
     */
    @Override
    public @NotNull CompletableFuture<@NotNull Translation> translate(@NotNull TranslationRequest request) {
        CompletableFuture<Translation> answer = new CompletableFuture<>();

        if (this.link.isClosed()) {
            this.completeLocally(request, answer);

            return answer;
        }

        this.link.request(TranslationLinkService.SERVICE_NAME, TranslationCodecUtils.encodeRequest(request)).whenComplete((payload, failure) -> {
            if (failure == null) {
                try {
                    answer.complete(TranslationCodecUtils.decodeTranslation(payload));
                } catch (IOException exception) {
                    LOGGER.warning("TRANSLATION: the launcher's answer cannot be read: {0}", exception.getMessage());
                    answer.complete(Translation.untranslated(request.getText(), null, TranslationStatus.UNAVAILABLE));
                }
            } else if (this.link.isClosed()) {
                this.completeLocally(request, answer);
            } else {
                LOGGER.warning("TRANSLATION: the launcher failed a request: {0}", failure.getMessage());
                answer.complete(Translation.untranslated(request.getText(), null, TranslationStatus.UNAVAILABLE));
            }
        });

        return answer;
    }

    /**
     * Completes the answer of a request made after the link closed or that the closing link failed: with the local translation, or with
     * {@link TranslationStatus#UNAVAILABLE} if the local service cannot be created or fails the request.
     *
     * @param request the request
     * @param answer  the future of the translation that the caller holds
     */
    private void completeLocally(@NotNull TranslationRequest request, @NotNull CompletableFuture<@NotNull Translation> answer) {
        CompletableFuture<Translation> pending;

        try {
            pending = this.translateLocally(request);
        } catch (RuntimeException exception) {
            pending = CompletableFuture.failedFuture(exception);
        }

        pending.whenComplete((translation, failure) -> {
            if (failure == null) {
                answer.complete(translation);
            } else {
                LOGGER.warning("TRANSLATION: the local service failed a request: {0}", failure.getMessage());
                answer.complete(Translation.untranslated(request.getText(), null, TranslationStatus.UNAVAILABLE));
            }
        });
    }

    private @NotNull CompletableFuture<@NotNull Translation> translateLocally(@NotNull TranslationRequest request) {
        TranslationService service;

        synchronized (this.lock) {
            if (this.closed || this.localFactory == null) {
                return CompletableFuture.completedFuture(Translation.untranslated(request.getText(), null, TranslationStatus.UNAVAILABLE));
            }

            if (this.local == null) {
                this.local = this.localFactory.get();

                LOGGER.info("TRANSLATION: the launcher link is closed, translating here with {0}", this.local.getPreset().getId());
            }

            service = this.local;
        }

        return service.translate(request);
    }

    /**
     * Closes the local service when it was created; later requests answer {@link TranslationStatus#UNAVAILABLE} unless the link is open.
     */
    @OpenToMods("Ends only the translation of this run.")
    @Override
    public void close() {
        TranslationService service;

        synchronized (this.lock) {
            service     = this.local;
            this.local  = null;
            this.closed = true;
        }

        if (service != null) {
            service.close();
        }
    }
}
