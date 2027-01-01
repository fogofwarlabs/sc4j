package org.fogofwarlabs.sc4j.engine.script.inspector;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonReader;
import org.fogofwarlabs.sc4j.base.json.JsonWriterUtils;
import org.fogofwarlabs.sc4j.engine.script.WasmtimeTestResources;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Tests added domains of {@link ScriptInspector} without a script machine: requests, answers, events, the closing of a connection and the stop
 * of the inspector.
 */
final class ScriptInspectorDomainTest {
    private static final @NotNull String INSPECTOR_NAME = "Test inspector";
    private static final @NotNull Duration STOP_LIMIT = Duration.ofSeconds(10);
    private static final @NotNull Duration ANSWER_LIMIT = Duration.ofSeconds(20);

    /**
     * Represents a domain that stores the requests of {@code hold} and answers the other ones at once.
     */
    private static final class ClockDomain implements ScriptInspectorDomain {
        private final @NotNull List<ScriptInspectorRequest> held;
        private @Nullable Thread thread;

        private ClockDomain() {
            this.held   = new ArrayList<>();
            this.thread = null;
        }

        /**
         * @return the name of the domain, the text before the dot of its methods and events
         */
        @Override
        public @NotNull String getName() {
            return "Clock";
        }

        /**
         * Handles a request on the thread that calls {@link ScriptInspector#runRequests()}, never within a pause of the debugger. The requests
         * of a connection are handled in the order in which they were sent. The request may be answered later and from any thread.
         *
         * @param request the request
         * @throws ScriptInspectorParameterException if a parameter of the request is missing or has a wrong type or value
         */
        @Override
        public void handleRequest(@NotNull ScriptInspectorRequest request) {
            this.thread = Thread.currentThread();

            switch (request.getMethod()) {
                case "add" -> request.reply(Map.of("ticks", request.getInt("ticks", 1) + 1, "label", request.getText("label")));
                case "fill" -> request.reply(Map.of("text", "x".repeat(request.getInt("length", 0))));
                case "set" -> request.reply(Map.of("hour", request.getInt("hour"), "speed", request.getDouble("speed"),
                                                   "running", request.getBoolean("running")));
                case "hold" -> this.held.add(request);
                case "break" -> throw Exceptions.newIllegalStateException("The clock is broken.");
                default -> request.failUnknownMethod();
            }
        }
    }

    /**
     * Represents a DevTools connection that reads one part of the messages at a time and sends a request before each part.
     */
    private static final class SlowClient implements WebSocket.Listener {
        private static final @NotNull String END_OF_MESSAGE = "\n";
        private static final long POLL_MILLIS = 5;

        private final @NotNull BlockingQueue<@NotNull String> parts;
        private final @NotNull WebSocket webSocket;

        private long requestCount;

        private SlowClient(@NotNull String url) {
            this.parts     = new LinkedBlockingQueue<>();
            this.webSocket = HttpClient.newHttpClient().newWebSocketBuilder().buildAsync(URI.create(url), this).join();

            this.requestCount = 0;
        }

        /**
         * Called when the {@link WebSocket} is connected.
         *
         * @param webSocket the {@link WebSocket} that is connected
         */
        @Override
        public void onOpen(@NotNull WebSocket webSocket) {
            // readAnswers requests each part.
        }

        /**
         * Called when textual data is received.
         *
         * @param webSocket the {@link WebSocket} on which the data is received
         * @param data      the data
         * @param last      whether this is the last part of the message
         * @return a {@link CompletionStage} that completes when the data may be reclaimed, or {@code null} if it may be reclaimed immediately
         */
        @Override
        public @Nullable CompletionStage<?> onText(@NotNull WebSocket webSocket, @NotNull CharSequence data, boolean last) {
            this.parts.add(last ? data + END_OF_MESSAGE : data.toString());

            return null;
        }

        private void post(@NotNull String method, @NotNull Map<String, Object> parameters) {
            this.requestCount++;

            this.webSocket.sendText(JsonWriterUtils.write(Map.of("id", this.requestCount, "method", method, "params", parameters)), true).join();
        }

        /**
         * Reads the answers to all requests. Sends one more request before each part until the given number of answers is read.
         *
         * @param busyAnswerCount the number of answers after which no further request is sent
         * @param pump            the work of the host's thread, run while the client waits
         * @return the answers by the id of their request
         */
        private @NotNull Map<Object, Map<String, Object>> readAnswers(int busyAnswerCount, @NotNull Runnable pump) throws IOException, InterruptedException {
            Map<Object, Map<String, Object>> answers = new HashMap<>();
            StringBuilder message = new StringBuilder();

            while (answers.size() < this.requestCount) {
                if (answers.size() < busyAnswerCount) {
                    this.post("Clock.add", Map.of("label", "small"));
                }

                this.webSocket.request(1);

                String part = this.awaitPart(pump);

                message.append(part);

                if (part.endsWith(END_OF_MESSAGE)) {
                    Map<String, Object> answer = DevToolsClientScenario.asObject(JsonReader.parse(message.toString().getBytes(StandardCharsets.UTF_8)));

                    answers.put(answer.get("id"), answer);
                    message.setLength(0);
                }
            }

            return answers;
        }

        private @NotNull String awaitPart(@NotNull Runnable pump) throws InterruptedException {
            String part = null;

            while (part == null) {
                pump.run();
                part = this.parts.poll(POLL_MILLIS, TimeUnit.MILLISECONDS);
            }

            return part;
        }
    }

    private static @NotNull Object readError(@NotNull Map<String, Object> answer) {
        Map<String, Object> error = DevToolsClientScenario.asObject(answer.get("error"));

        return List.of(error.get("code"), error.get("message"));
    }

    private static void awaitClosed(@NotNull ScriptInspectorRequest request) {
        long deadline = System.nanoTime() + STOP_LIMIT.toNanos();

        while (request.isConnected() && System.nanoTime() < deadline) {
            Thread.onSpinWait();
        }
    }


    private final @NotNull ScriptInspector inspector;
    private final @NotNull ClockDomain clock;

    ScriptInspectorDomainTest() {
        this.inspector = new ScriptInspector(INSPECTOR_NAME, WasmtimeTestResources.getWork());
        this.clock     = new ClockDomain();

        this.inspector.addDomain(this.clock);
    }

    @AfterEach
    void stopInspector() {
        this.inspector.stop();
    }

    private @NotNull DevToolsClientScenario connect() throws IOException, InterruptedException {
        return DevToolsClientScenario.connect(this.inspector.start(0), this.inspector::runRequests);
    }


    @Test
    void a_domain_answers_requests_on_the_thread_that_runs_them() throws Exception {
        try (DevToolsClientScenario client = this.connect()) {
            Assertions.assertEquals(Map.of("ticks", 6L, "label", "a"), client.call("Clock.add", Map.of("ticks", 5, "label", "a")));
            Assertions.assertEquals(Map.of("ticks", 2L, "label", "b"), client.call("Clock.add", Map.of("label", "b")));
            Assertions.assertSame(Thread.currentThread(), this.clock.thread);
        }
    }

    @Test
    void a_domain_may_answer_later_and_from_another_thread() throws Exception {
        try (DevToolsClientScenario client = this.connect()) {
            long held = client.post("Clock.hold", Map.of());

            client.call("Clock.add", Map.of("label", "after"));

            Assertions.assertFalse(client.isAnswered(held));

            ScriptInspectorRequest request = this.clock.held.getFirst();
            Thread answering = Thread.ofVirtual().start(() -> request.reply(Map.of("time", 7)));

            Assertions.assertEquals(Map.of("time", 7L), client.awaitAnswer(held).get("result"));

            answering.join();
            request.fail("The second answer does nothing.");

            Assertions.assertTrue(request.isAnswered());
            Assertions.assertTrue(client.call("Clock.add", Map.of("label", "still open")).containsKey("ticks"));
        }
    }

    @Test
    void unknown_methods_answer_an_error() throws Exception {
        try (DevToolsClientScenario client = this.connect()) {
            Assertions.assertEquals(List.of(-32601L, "'Clock.rewind' wasn't found"), readError(client.send("Clock.rewind", Map.of())));

            for (String method : List.of("Profiler.enable", "Clok.add", "Runtime.runScript", "Debugger.setBreakpoint", "add")) {
                Assertions.assertEquals(List.of(-32601L, "'" + method + "' wasn't found"), readError(client.send(method, Map.of())));
            }
        }
    }

    @Test
    void a_wrong_parameter_is_an_error_that_names_it() throws Exception {
        try (DevToolsClientScenario client = this.connect()) {
            for (Object ticks : List.of("5", 1.5, 1e12)) {
                Assertions.assertEquals(List.of(-32602L, "'ticks' must be a whole number."),
                                        readError(client.send("Clock.add", Map.of("ticks", ticks, "label", "a"))));
            }

            Assertions.assertEquals(List.of(-32602L, "'label' must be a string."), readError(client.send("Clock.add", Map.of("ticks", 5))));
        }
    }

    @Test
    void an_absent_required_parameter_is_an_error_that_names_it() throws Exception {
        Map<String, Object> parameters = Map.of("hour", 3, "speed", 1.5, "running", true);
        Map<String, String> expected = Map.of("hour", "a whole number", "speed", "a number", "running", "true or false");

        try (DevToolsClientScenario client = this.connect()) {
            Assertions.assertEquals(Map.of("hour", 3L, "speed", 1.5, "running", true), client.call("Clock.set", parameters));

            for (Map.Entry<String, String> entry : expected.entrySet()) {
                Map<String, Object> incomplete = new HashMap<>(parameters);

                incomplete.remove(entry.getKey());

                Assertions.assertEquals(List.of(-32602L, "'" + entry.getKey() + "' must be " + entry.getValue() + "."),
                                        readError(client.send("Clock.set", incomplete)));
            }
        }
    }

    @Test
    void events_reach_only_connections_that_enabled_the_domain() throws Exception {
        try (DevToolsClientScenario listening = this.connect();
             DevToolsClientScenario other = this.connect()) {
            listening.call("Clock.enable", Map.of());
            other.call("Clock.enable", Map.of());
            other.call("Clock.disable", Map.of());

            this.inspector.sendEvent(this.clock, "struck", Map.of("hour", 3));

            Assertions.assertEquals(Map.of("hour", 3L), listening.awaitEvent("Clock.struck"));

            other.call("Clock.enable", Map.of());
            this.inspector.sendEvent(this.clock, "struck", Map.of("hour", 4));

            Assertions.assertEquals(Map.of("hour", 4L), other.awaitEvent("Clock.struck"));
        }
    }

    @Test
    void a_failing_domain_answers_an_error_and_the_next_request_runs() throws Exception {
        try (DevToolsClientScenario client = this.connect()) {
            long broken = client.post("Clock.break", Map.of());

            Assertions.assertEquals(2L, client.call("Clock.add", Map.of("label", "a")).get("ticks"));
            Assertions.assertEquals(List.of(-32000L, "The clock is broken."), readError(client.awaitAnswer(broken)));
        }
    }

    @Test
    void is_connected_should_return_false_when_the_connection_is_closed() throws Exception {
        try (DevToolsClientScenario client = this.connect()) {
            client.post("Clock.hold", Map.of());
            client.call("Clock.add", Map.of("label", "after"));

            Assertions.assertTrue(this.clock.held.getFirst().isConnected());
        }

        ScriptInspectorRequest request = this.clock.held.getFirst();

        awaitClosed(request);

        Assertions.assertFalse(request.isConnected());
        Assertions.assertFalse(request.isAnswered());

        request.reply(Map.of());
    }

    @Test
    void stop_should_send_the_queued_messages() throws Exception {
        int count = 2_000;

        try (DevToolsClientScenario client = this.connect()) {
            client.call("Clock.enable", Map.of());

            long held = client.post("Clock.hold", Map.of());

            client.call("Clock.add", Map.of("label", "after"));

            for (int hour = 0; hour < count; hour++) {
                this.inspector.sendEvent(this.clock, "struck", Map.of("hour", hour));
            }

            this.inspector.stop();

            for (int hour = 0; hour < count; hour++) {
                Assertions.assertEquals(Map.of("hour", (long) hour), client.awaitEvent("Clock.struck"));
            }

            Assertions.assertEquals(List.of(-32000L, "The inspector stopped."), readError(client.awaitAnswer(held)));
            Assertions.assertTrue(this.clock.held.getFirst().isAnswered());
        }
    }

    @Test
    void large_answers_arrive_while_a_slow_connection_keeps_sending_requests() throws IOException {
        int count = 4;
        int length = 3_000_000;

        this.inspector.start(0);

        SlowClient client = new SlowClient(this.inspector.findSocketUrl());

        try {
            Assertions.assertTimeoutPreemptively(ANSWER_LIMIT, () -> {
                for (int index = 0; index < count; index++) {
                    client.post("Clock.fill", Map.of("length", length));
                }

                Map<Object, Map<String, Object>> answers = client.readAnswers(count, this.inspector::runRequests);

                for (long id = 1; id <= client.requestCount; id++) {
                    Map<String, Object> result = DevToolsClientScenario.asObject(answers.get(id).get("result"));

                    Assertions.assertEquals(id <= count ? length : "small".length(), ((String) result.get(id <= count ? "text" : "label")).length());
                }
            });
        } finally {
            client.webSocket.abort();
        }
    }

    @Test
    void stop_should_end_within_its_time_limit_when_a_connection_does_not_read() throws Exception {
        this.inspector.start(0);

        // The listener requests no message; the client reads nothing.
        WebSocket silent = HttpClient.newHttpClient().newWebSocketBuilder()
                                     .buildAsync(URI.create(this.inspector.findSocketUrl()), new WebSocket.Listener() {
                                         @Override
                                         public void onOpen(@NotNull WebSocket webSocket) {
                                         }
                                     })
                                     .join();

        silent.sendText("{\"id\": 1, \"method\": \"Clock.enable\"}", true).join();
        silent.sendText("{\"id\": 2, \"method\": \"Clock.hold\"}", true).join();

        long deadline = System.nanoTime() + STOP_LIMIT.toNanos();

        while (this.clock.held.isEmpty() && System.nanoTime() < deadline) {
            this.inspector.runRequests();
        }

        String text = "x".repeat(100_000);

        for (int index = 0; index < 500; index++) {
            this.inspector.sendEvent(this.clock, "struck", Map.of("text", text));
        }

        Assertions.assertTimeout(STOP_LIMIT, this.inspector::stop);
        Assertions.assertFalse(this.clock.held.getFirst().isConnected());

        silent.abort();
    }

    @Test
    void add_domain_should_reject_built_in_and_duplicate_names() {
        ScriptInspectorDomain runtime = new ScriptInspectorDomain() {
            @Override
            public @NotNull String getName() {
                return "Runtime";
            }

            @Override
            public void handleRequest(@NotNull ScriptInspectorRequest request) {
            }
        };

        Assertions.assertThrows(IllegalArgumentException.class, () -> this.inspector.addDomain(runtime));
        Assertions.assertThrows(IllegalArgumentException.class, () -> this.inspector.addDomain(new ClockDomain()));
    }

    @Test
    void send_event_should_reject_a_domain_that_was_not_added() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> this.inspector.sendEvent(new ClockDomain(), "struck", Map.of()));
    }
}
