package org.fogofwarlabs.sc4j.catalog.github;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.io.DigestUtils;
import org.fogofwarlabs.sc4j.base.json.JsonFieldException;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.base.json.JsonReader;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.function.DoubleConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads releases of GitHub repositories through the GitHub REST API with the JDK's HTTP client: the latest release of a repository
 * ({@code GET <api>/repos/<owner>/<name>/releases/latest}, without drafts and pre-releases), the list of its releases
 * ({@code GET <api>/repos/<owner>/<name>/releases}), small files such as checksum files and catalogs, and release files.
 * <p>
 * A downloaded file is kept only when its SHA-256 checksum equals the one in the release's checksum file ({@code <file>.sha256}, holding
 * the {@code sha256sum} output or the bare checksum). Redirects are followed, every answer is limited in size, and a download stops when
 * its thread is interrupted. API answers are kept with their entity tags and requested again only on condition that they changed.
 */
public final class ReleaseClient {
    /**
     * The address of the GitHub REST API.
     */
    public static final @NotNull URI GITHUB_API = URI.create("https://api.github.com/");

    private static final @NotNull String LATEST_RELEASE_PATH = "repos/{0}/{1}/releases/latest";
    private static final @NotNull String RELEASES_PATH = "repos/{0}/{1}/releases?per_page={2}";
    /**
     * The number of releases {@link #findReleases} reads: one page of the GitHub REST API at its largest size.
     */
    private static final int RELEASE_PAGE_SIZE = 100;

    private static final @NotNull Duration CONNECT_TIMEOUT = Duration.ofSeconds(15);
    private static final @NotNull Duration RESPONSE_TIMEOUT = Duration.ofSeconds(30);

    private static final @NotNull String USER_AGENT_HEADER = "User-Agent";
    private static final @NotNull String USER_AGENT = "SC4J";
    private static final @NotNull String ACCEPT_HEADER = "Accept";
    private static final @NotNull String CONTENT_LENGTH_HEADER = "Content-Length";
    private static final @NotNull String GITHUB_JSON = "application/vnd.github+json";
    private static final @NotNull String ENTITY_TAG_HEADER = "ETag";
    private static final @NotNull String IF_NONE_MATCH_HEADER = "If-None-Match";

    private static final int OK_STATUS = 200;
    private static final int NOT_MODIFIED_STATUS = 304;
    private static final int NOT_FOUND_STATUS = 404;

    /**
     * The number of API answers kept for conditional requests, the least recently used one being dropped first.
     */
    private static final int MAXIMUM_KEPT_ANSWERS = 32;
    private static final int MAXIMUM_RELEASE_SIZE = 4 * 1024 * 1024;
    private static final int MAXIMUM_RELEASE_LIST_SIZE = 16 * 1024 * 1024;
    private static final int MAXIMUM_CHECKSUM_SIZE = 4 * 1024;
    private static final int BUFFER_SIZE = 64 * 1024;

    private static final @NotNull Pattern CHECKSUM_PATTERN = Pattern.compile("(?<![0-9A-Fa-f])[0-9A-Fa-f]{64}(?![0-9A-Fa-f])");
    private static final @NotNull String PARTIAL_SUFFIX = ".part";

    private static final @NotNull String RELEASE_LOCATION = "release";
    private static final @NotNull String RELEASES_LOCATION = "releases";
    private static final @NotNull String TAG_FIELD = "tag_name";
    private static final @NotNull String PUBLISHED_FIELD = "published_at";
    private static final @NotNull String NOTES_FIELD = "body";
    private static final @NotNull String ASSETS_FIELD = "assets";
    private static final @NotNull String NAME_FIELD = "name";
    private static final @NotNull String ADDRESS_FIELD = "browser_download_url";
    private static final @NotNull String SIZE_FIELD = "size";
    private static final @NotNull String DRAFT_FIELD = "draft";
    private static final @NotNull String PRE_RELEASE_FIELD = "prerelease";

    private static @NotNull Object parseJson(@NotNull ReleaseRepository repository, byte @NotNull [] contents) throws ReleaseException {
        try {
            return JsonReader.parse(contents);
        } catch (IOException exception) {
            throw new ReleaseException(ReleaseProblem.INVALID_RESPONSE, Exceptions.format("The release of {0} is not JSON", repository), exception);
        }
    }

    private static @NotNull Release parseRelease(@NotNull ReleaseRepository repository, @NotNull JsonObjectReader release) throws ReleaseException,
                                                                                                                                  JsonFieldException {
        String tag = release.getText(TAG_FIELD);
        String assetsLocation = release.getLocation(ASSETS_FIELD);
        List<?> files = JsonObjectReader.toArray(release.get(ASSETS_FIELD), assetsLocation);
        List<ReleaseAsset> assets = new ArrayList<>(files.size());

        for (int index = 0; index < files.size(); index++) {
            ReleaseAsset asset = parseAsset(files.get(index), JsonObjectReader.getElementLocation(assetsLocation, index));

            if (asset != null) {
                assets.add(asset);
            }
        }

        String notes = release.findText(NOTES_FIELD);

        return new Release(repository, tag, parseTime(release.findText(PUBLISHED_FIELD)), notes != null ? notes : "", assets);
    }

    /**
     * Reads a release file; a file without a name or an address, or with a size that is not an integer, is left out.
     */
    private static @Nullable ReleaseAsset parseAsset(@Nullable Object value, @NotNull String location) throws ReleaseException {
        String name;
        String address;
        Long size;

        try {
            JsonObjectReader asset = JsonObjectReader.of(value, location);

            name    = asset.getText(NAME_FIELD);
            address = asset.getText(ADDRESS_FIELD);
            size    = asset.findLong(SIZE_FIELD);
        } catch (JsonFieldException exception) {
            return null;
        }

        try {
            return new ReleaseAsset(name, URI.create(address), size != null ? size : 0);
        } catch (IllegalArgumentException exception) {
            throw new ReleaseException(ReleaseProblem.INVALID_RESPONSE, Exceptions.format("Invalid address of {0}", name), exception);
        }
    }

    private static @NotNull ReleaseException newNotReleaseException(@NotNull ReleaseRepository repository, @NotNull JsonFieldException cause) {
        return new ReleaseException(ReleaseProblem.INVALID_RESPONSE,
                                    Exceptions.format("The answer for {0} is not a release: {1}", repository, cause.getMessage()), cause);
    }

    private static @Nullable Instant parseTime(@Nullable String text) {
        if (text == null) {
            return null;
        }

        try {
            return Instant.parse(text);
        } catch (DateTimeParseException exception) {
            return null;
        }
    }

    private static @NotNull String parseChecksum(@NotNull ReleaseAsset checksum, byte @NotNull [] contents) throws ReleaseException {
        Matcher matcher = CHECKSUM_PATTERN.matcher(new String(contents, StandardCharsets.US_ASCII));

        if (!matcher.find()) {
            throw new ReleaseException(ReleaseProblem.INVALID_RESPONSE, Exceptions.format("{0} holds no SHA-256 checksum", checksum.getName()));
        }

        return matcher.group().toLowerCase(Locale.ROOT);
    }


    /**
     * An API answer with its entity tag, sent again when the server answers a conditional request with "not modified".
     */
    private static final class KeptAnswer {
        private final @NotNull String entityTag;
        private final byte @NotNull [] contents;

        private KeptAnswer(@NotNull String entityTag, byte @NotNull [] contents) {
            this.entityTag = entityTag;
            this.contents  = contents;
        }
    }


    private final @NotNull URI api;
    private final @NotNull HttpClient http;
    private final @NotNull Map<@NotNull URI, @NotNull KeptAnswer> keptAnswers;

    /**
     * Creates a {@link ReleaseClient} instance.
     *
     * @param api      the address of the GitHub REST API, normally {@link #GITHUB_API}, ending with {@code /}
     * @param executor the executor of the HTTP client's tasks, such as a blocking {@link org.fogofwarlabs.sc4j.base.work.WorkLane}
     */
    public ReleaseClient(@NotNull URI api, @NotNull Executor executor) {
        this.api         = api;
        this.http        = HttpClient.newBuilder()
                                     .executor(executor)
                                     .followRedirects(HttpClient.Redirect.NORMAL)
                                     .connectTimeout(CONNECT_TIMEOUT)
                                     .build();
        this.keptAnswers = new LinkedHashMap<>(MAXIMUM_KEPT_ANSWERS, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(@NotNull Map.Entry<@NotNull URI, @NotNull KeptAnswer> eldest) {
                return this.size() > MAXIMUM_KEPT_ANSWERS;
            }
        };
    }

    /**
     * Reads the latest release of a repository.
     *
     * @param repository the repository
     * @return the release
     * @throws ReleaseException if the repository has no release, GitHub cannot be reached or its answer is not a release
     */
    public @NotNull Release findLatestRelease(@NotNull ReleaseRepository repository) throws ReleaseException {
        URI address = this.api.resolve(Exceptions.format(LATEST_RELEASE_PATH, repository.getOwner(), repository.getName()));
        Object parsed = parseJson(repository, this.read(address, GITHUB_JSON, MAXIMUM_RELEASE_SIZE));

        try {
            return parseRelease(repository, JsonObjectReader.of(parsed, RELEASE_LOCATION));
        } catch (JsonFieldException exception) {
            throw newNotReleaseException(repository, exception);
        }
    }

    /**
     * Reads the releases of a repository, newest first, without drafts and pre-releases; the first one is the latest release
     * ({@link #findLatestRelease}). Only the first page of the list is read, at most 100 releases.
     *
     * @param repository the repository
     * @return the releases, newest first; empty when the repository has none
     * @throws ReleaseException if the repository does not exist, GitHub cannot be reached or its answer is not a list of releases
     */
    public @NotNull List<@NotNull Release> findReleases(@NotNull ReleaseRepository repository) throws ReleaseException {
        URI address = this.api.resolve(Exceptions.format(RELEASES_PATH, repository.getOwner(), repository.getName(), RELEASE_PAGE_SIZE));
        Object parsed = parseJson(repository, this.read(address, GITHUB_JSON, MAXIMUM_RELEASE_LIST_SIZE));
        List<?> listed;

        try {
            listed = JsonObjectReader.toArray(parsed, RELEASES_LOCATION);
        } catch (JsonFieldException exception) {
            throw new ReleaseException(ReleaseProblem.INVALID_RESPONSE, Exceptions.format("The answer for {0} is not a list of releases", repository),
                                       exception);
        }

        List<Release> releases = new ArrayList<>(listed.size());

        try {
            for (int index = 0; index < listed.size(); index++) {
                JsonObjectReader release = JsonObjectReader.of(listed.get(index), JsonObjectReader.getElementLocation(RELEASES_LOCATION, index));

                if (release.getBoolean(DRAFT_FIELD, false) || release.getBoolean(PRE_RELEASE_FIELD, false)) {
                    continue;
                }

                releases.add(parseRelease(repository, release));
            }
        } catch (JsonFieldException exception) {
            throw newNotReleaseException(repository, exception);
        }

        return releases;
    }

    /**
     * Reads a small file.
     *
     * @param address     the file's address
     * @param maximumSize the largest size read, in bytes
     * @return the file contents
     * @throws ReleaseException if the file does not exist, cannot be read or is larger than the limit
     */
    public byte @NotNull [] read(@NotNull URI address, int maximumSize) throws ReleaseException {
        return this.read(address, null, maximumSize);
    }

    /**
     * Downloads a release file and keeps it only when its SHA-256 checksum equals the one of its checksum file.
     * <p>
     * The file is written next to the target and replaces the target once it is checked; the folder is created when missing.
     *
     * @param file        the release file
     * @param checksum    the release's checksum file of the file
     * @param target      the file to write
     * @param maximumSize the largest size downloaded, in bytes
     * @param progress    receives the share downloaded, from {@code 0} to {@code 1}, on the downloading thread
     * @throws ReleaseException if a file cannot be downloaded, is too large or does not match the checksum
     * @throws IOException      if the target cannot be written
     */
    public void download(@NotNull ReleaseAsset file, @NotNull ReleaseAsset checksum, @NotNull Path target, long maximumSize,
                         @NotNull DoubleConsumer progress) throws IOException {
        String expected = parseChecksum(checksum, this.read(checksum.getAddress(), MAXIMUM_CHECKSUM_SIZE));
        Path partial = target.resolveSibling(target.getFileName() + PARTIAL_SUFFIX);

        Files.createDirectories(partial.toAbsolutePath().getParent());

        HttpResponse<InputStream> response = this.send(file.getAddress(), null, null, HttpResponse.BodyHandlers.ofInputStream());
        long total = file.getSize() > 0 ? file.getSize() : response.headers().firstValueAsLong(CONTENT_LENGTH_HEADER).orElse(0);
        MessageDigest digest = DigestUtils.newSha256();
        byte[] buffer = new byte[BUFFER_SIZE];
        long written = 0;

        try (InputStream input = response.body(); OutputStream output = Files.newOutputStream(partial)) {
            int read = input.read(buffer);

            while (read >= 0) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new InterruptedIOException("The download was stopped.");
                }

                written += read;

                if (written > maximumSize) {
                    throw new ReleaseException(ReleaseProblem.TOO_LARGE, Exceptions.format("{0} is larger than {1} bytes", file.getName(), maximumSize));
                }

                digest.update(buffer, 0, read);
                output.write(buffer, 0, read);

                if (total > 0) {
                    progress.accept(Math.min(1.0, (double) written / total));
                }

                read = input.read(buffer);
            }
        } catch (ReleaseException exception) {
            Files.deleteIfExists(partial);

            throw exception;
        } catch (IOException exception) {
            Files.deleteIfExists(partial);

            throw new ReleaseException(ReleaseProblem.UNAVAILABLE, Exceptions.format("Cannot download {0}: {1}", file.getName(), exception.getMessage()),
                                       exception);
        }

        String actual = HexFormat.of().formatHex(digest.digest());

        if (!actual.equals(expected)) {
            Files.deleteIfExists(partial);

            throw new ReleaseException(ReleaseProblem.CHECKSUM_MISMATCH,
                                       Exceptions.format("{0} has the checksum {1}, expected {2}", file.getName(), actual, expected));
        }

        Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING);
    }

    /**
     * Reads an answer. An API answer ({@code accept} given) is requested on condition that it changed since the kept one; the kept contents
     * are returned when it did not.
     */
    private byte @NotNull [] read(@NotNull URI address, @Nullable String accept, int maximumSize) throws ReleaseException {
        KeptAnswer kept;

        synchronized (this.keptAnswers) {
            kept = accept == null ? null : this.keptAnswers.get(address);
        }

        HttpResponse<InputStream> response = this.send(address, accept, kept == null ? null : kept.entityTag, HttpResponse.BodyHandlers.ofInputStream());

        try (InputStream input = response.body()) {
            if (kept != null && response.statusCode() == NOT_MODIFIED_STATUS) {
                return kept.contents;
            }

            byte[] contents = input.readNBytes(maximumSize + 1);

            if (contents.length > maximumSize) {
                throw new ReleaseException(ReleaseProblem.TOO_LARGE, Exceptions.format("{0} is larger than {1} bytes", address, maximumSize));
            }

            Optional<String> entityTag = response.headers().firstValue(ENTITY_TAG_HEADER);

            if (accept != null && entityTag.isPresent()) {
                synchronized (this.keptAnswers) {
                    this.keptAnswers.put(address, new KeptAnswer(entityTag.get(), contents));
                }
            }

            return contents;
        } catch (ReleaseException exception) {
            throw exception;
        } catch (IOException exception) {
            throw new ReleaseException(ReleaseProblem.UNAVAILABLE, Exceptions.format("Cannot read {0}: {1}", address, exception.getMessage()), exception);
        }
    }

    /**
     * Sends a request and returns its answer when it is {@code 200}, or {@code 304} for a conditional request ({@code entityTag} given).
     */
    private <T> @NotNull HttpResponse<T> send(@NotNull URI address, @Nullable String accept, @Nullable String entityTag,
                                              @NotNull HttpResponse.BodyHandler<T> body) throws ReleaseException {
        HttpResponse<T> response;

        try {
            HttpRequest.Builder request = HttpRequest.newBuilder(address).timeout(RESPONSE_TIMEOUT).header(USER_AGENT_HEADER, USER_AGENT).GET();

            if (accept != null) {
                request.header(ACCEPT_HEADER, accept);
            }

            if (entityTag != null) {
                request.header(IF_NONE_MATCH_HEADER, entityTag);
            }

            response = this.http.send(request.build(), body);
        } catch (IllegalArgumentException exception) {
            throw new ReleaseException(ReleaseProblem.INVALID_RESPONSE, Exceptions.format("Invalid address {0}", address), exception);
        } catch (IOException exception) {
            throw new ReleaseException(ReleaseProblem.UNAVAILABLE, Exceptions.format("Cannot reach {0}: {1}", address, exception.getMessage()), exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();

            throw new ReleaseException(ReleaseProblem.UNAVAILABLE, Exceptions.format("Interrupted while reaching {0}", address), exception);
        }

        if (response.statusCode() == OK_STATUS || entityTag != null && response.statusCode() == NOT_MODIFIED_STATUS) {
            return response;
        }

        if (response.body() instanceof InputStream input) {
            try {
                input.close();
            } catch (IOException exception) {
                // The answer is refused anyway.
            }
        }

        if (response.statusCode() == NOT_FOUND_STATUS) {
            throw new ReleaseException(ReleaseProblem.NOT_FOUND, Exceptions.format("{0} was not found", address));
        }

        throw new ReleaseException(ReleaseProblem.UNAVAILABLE, Exceptions.format("{0} answered with status {1}", address, response.statusCode()));
    }
}
