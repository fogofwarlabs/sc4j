package org.fogofwarlabs.sc4j.engine.script.inspector;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonReader;
import org.fogofwarlabs.sc4j.base.json.JsonWriterUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

/**
 * Represents a client of a script inspector for tests. It reads the target from {@code /json/list}, opens its WebSocket, sends Chrome DevTools
 * Protocol requests and waits for answers and events. While it waits, it repeatedly runs the supplied {@code pump}, which executes the work of
 * the host's thread.
 */
public final class DevToolsClientScenario implements AutoCloseable {
    private static final long TIMEOUT_MILLIS = 20_000;
    private static final long POLL_MILLIS = 5;

    /**
     * Reads the discovery list of an inspector.
     *
     * @param port the port of the inspector
     * @return the targets
     * @throws IOException          if the request fails
     * @throws InterruptedException if the thread is interrupted while it waits for the answer
     */
    public static @NotNull List<Map<String, Object>> readTargets(int port) throws IOException, InterruptedException {
        HttpClient client = HttpClient.newHttpClient();
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/json/list")).build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

        Assertions.assertEquals(200, response.statusCode(), response.body());

        List<Map<String, Object>> targets = new ArrayList<>();

        for (Object target : (List<?>) Objects.requireNonNull(JsonReader.parse(response.body().getBytes(StandardCharsets.UTF_8)))) {
            targets.add(asObject(target));
        }

        return targets;
    }

    /**
     * Creates a {@link DevToolsClientScenario} instance that is connected to the target of an inspector.
     *
     * @param port the port of the inspector
     * @param pump the work of the host's thread, run while the client waits
     * @return the created {@link DevToolsClientScenario} instance
     * @throws IOException          if the discovery list cannot be read
     * @throws InterruptedException if the thread is interrupted while it waits for the discovery list
     */
    public static @NotNull DevToolsClientScenario connect(int port, @NotNull Runnable pump) throws IOException, InterruptedException {
        String url = (String) readTargets(port).getFirst().get("webSocketDebuggerUrl");

        return new DevToolsClientScenario(url, pump);
    }

    /**
     * Casts a JSON value to an object and fails if it has another type.
     *
     * @param value the value
     * @return the object
     */
    @SuppressWarnings("unchecked")
    public static @NotNull Map<String, Object> asObject(@Nullable Object value) {
        Assertions.assertInstanceOf(Map.class, value);

        return (Map<String, Object>) value;
    }

    /**
     * Copies a JSON array into a list and fails if the value has another type.
     *
     * @param value the value
     * @return the elements
     */
    public static @NotNull List<Object> asList(@Nullable Object value) {
        Assertions.assertInstanceOf(List.class, value);

        return new ArrayList<>((List<?>) value);
    }


    private final @NotNull BlockingQueue<Map<String, Object>> received;
    private final @NotNull List<Map<String, Object>> events;
    private final @NotNull Map<Long, Map<String, Object>> answers;

    private final @NotNull Runnable pump;

    private final @NotNull WebSocket webSocket;

    private long nextId;

    private DevToolsClientScenario(@NotNull String url, @NotNull Runnable pump) {
        this.received = new LinkedBlockingQueue<>();
        this.events   = new ArrayList<>();
        this.answers  = new HashMap<>();

        this.pump = pump;

        StringBuilder message = new StringBuilder();

        this.webSocket = HttpClient.newHttpClient().newWebSocketBuilder().buildAsync(URI.create(url), new WebSocket.Listener() {
            @Override
            public @Nullable CompletionStage<?> onText(@NotNull WebSocket webSocket, @NotNull CharSequence data, boolean last) {
                message.append(data);

                if (last) {
                    try {
                        DevToolsClientScenario.this.received.add(asObject(JsonReader.parse(message.toString().getBytes(StandardCharsets.UTF_8))));
                    } catch (IOException exception) {
                        throw Exceptions.newUncheckedIOException(exception);
                    }

                    message.setLength(0);
                }

                webSocket.request(1);

                return null;
            }
        }).join();

        this.nextId = 1;
    }

    /**
     * Sends a request without waiting for its answer.
     *
     * @param method     the method
     * @param parameters the parameters
     * @return the id of the request
     */
    public long post(@NotNull String method, @NotNull Map<String, Object> parameters) {
        long id = this.nextId++;
        Map<String, Object> request = new LinkedHashMap<>();

        request.put("id", id);
        request.put("method", method);
        request.put("params", parameters);

        this.webSocket.sendText(JsonWriterUtils.write(request), true).join();

        return id;
    }

    /**
     * Waits for the answer to a request. Returns immediately if the answer was already received.
     *
     * @param id the id of the request
     * @return the answer: {@code result} or {@code error}
     */
    public @NotNull Map<String, Object> awaitAnswer(long id) {
        Map<String, Object> answer = this.answers.remove(id);

        return answer != null ? answer : this.await(message -> Long.valueOf(id).equals(message.get("id")), "request " + id);
    }

    /**
     * Runs the pump once, polls for one message and checks whether the answer to a request was received.
     *
     * @param id the id of the request
     * @return {@code true} if the answer was received, {@code false} otherwise
     */
    public boolean isAnswered(long id) {
        Map<String, Object> message = this.poll();

        if (message != null) {
            this.keep(message);
        }

        return this.answers.containsKey(id);
    }

    /**
     * Sends a request and waits for its answer.
     *
     * @param method     the method
     * @param parameters the parameters
     * @return the answer: {@code result} or {@code error}
     */
    public @NotNull Map<String, Object> send(@NotNull String method, @NotNull Map<String, Object> parameters) {
        return this.awaitAnswer(this.post(method, parameters));
    }

    /**
     * Sends a request and returns its result.
     *
     * @param method     the method
     * @param parameters the parameters
     * @return the result
     */
    public @NotNull Map<String, Object> call(@NotNull String method, @NotNull Map<String, Object> parameters) {
        Map<String, Object> answer = this.send(method, parameters);

        Assertions.assertNull(answer.get("error"), () -> method + " failed: " + answer);

        return asObject(answer.get("result"));
    }

    /**
     * Evaluates an expression in the default context with a preview.
     *
     * @param expression the expression
     * @return the result of {@code Runtime.evaluate}
     */
    public @NotNull Map<String, Object> evaluate(@NotNull String expression) {
        return this.call("Runtime.evaluate", Map.of("expression", expression, "objectGroup", "console", "includeCommandLineAPI", true,
                                                    "generatePreview", true));
    }

    /**
     * Evaluates an expression in the default context and returns the remote object of its value, and fails if it threw.
     *
     * @param expression the expression
     * @return the remote object
     */
    public @NotNull Map<String, Object> evaluateValue(@NotNull String expression) {
        Map<String, Object> result = this.evaluate(expression);

        Assertions.assertNull(result.get("exceptionDetails"), () -> expression + " threw: " + result);

        return asObject(result.get("result"));
    }

    /**
     * Waits for an event. Returns immediately if an event that no earlier call returned was already received.
     *
     * @param method the method of the event
     * @return the parameters of the event
     */
    public @NotNull Map<String, Object> awaitEvent(@NotNull String method) {
        for (Iterator<Map<String, Object>> iterator = this.events.iterator(); iterator.hasNext(); ) {
            Map<String, Object> event = iterator.next();

            if (method.equals(event.get("method"))) {
                iterator.remove();

                return asObject(event.get("params"));
            }
        }

        return asObject(this.await(message -> method.equals(message.get("method")), method).get("params"));
    }

    /**
     * Counts the received events of a method that {@link #awaitEvent} has not returned.
     *
     * @param method the method of the events
     * @return the number of the events
     */
    public int countEvents(@NotNull String method) {
        return (int) this.events.stream().filter(event -> method.equals(event.get("method"))).count();
    }

    /**
     * Waits for a message that matches and stores the messages before it.
     *
     * @param matching    tests whether a message is the awaited one
     * @param description the awaited message, for the failure message
     * @return the matching message
     */
    private @NotNull Map<String, Object> await(@NotNull Predicate<Map<String, Object>> matching, @NotNull String description) {
        long deadline = System.currentTimeMillis() + TIMEOUT_MILLIS;

        while (System.currentTimeMillis() < deadline) {
            Map<String, Object> message = this.poll();

            if (message == null) {
                continue;
            }

            if (matching.test(message)) {
                return message;
            }

            this.keep(message);
        }

        return Assertions.fail("No answer to " + description);
    }

    /**
     * Runs the pump, then waits up to {@value #POLL_MILLIS} milliseconds for a message.
     */
    private @Nullable Map<String, Object> poll() {
        this.pump.run();

        try {
            return this.received.poll(POLL_MILLIS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();

            return Assertions.fail(exception);
        }
    }

    private void keep(@NotNull Map<String, Object> message) {
        if (message.get("id") instanceof Long id) {
            this.answers.put(id, message);
        } else {
            this.events.add(message);
        }
    }


    /**
     * Sends the close frame and ignores a failure to send it.
     */
    @Override
    public void close() {
        this.webSocket.sendClose(WebSocket.NORMAL_CLOSURE, "").exceptionally(failure -> null).join();
    }
}
