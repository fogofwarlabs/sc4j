package org.fogofwarlabs.sc4j.engine.script.inspector;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonWriterUtils;
import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Represents a request of a connection of a {@link ScriptInspector}: the method, its parameters and the answer.
 * <p>
 * Only the first call of {@link #reply}, {@link #fail} or {@link #failUnknownMethod} sends an answer; later calls have no effect. No answer is
 * sent if the connection is closed. The parameter readers throw a {@link ScriptInspectorParameterException}, which the inspector answers with
 * an error. Any thread may call the methods.
 */
@OpenToMods("An answer is sent only to the connection of the request.")
public final class ScriptInspectorRequest {
    private static final int SERVER_ERROR = -32000;
    private static final int UNKNOWN_METHOD = -32601;
    private static final int INVALID_PARAMETERS = -32602;

    private static final char DOMAIN_SEPARATOR = '.';

    private static final @NotNull String TEXT = "a string";
    private static final @NotNull String WHOLE_NUMBER = "a whole number";
    private static final @NotNull String NUMBER = "a number";
    private static final @NotNull String BOOLEAN = "true or false";

    private final @NotNull InspectorSession session;
    private final long requestId;

    private final @NotNull String qualifiedMethod;
    private final @NotNull Map<@NotNull String, @Nullable Object> parameters;

    private final @NotNull AtomicBoolean answered;

    /**
     * Creates a {@link ScriptInspectorRequest} instance that is not answered.
     *
     * @param session         the session of the connection
     * @param requestId       the id of the request
     * @param qualifiedMethod the method with its domain, such as {@code Runtime.evaluate}
     * @param parameters      the parameters
     */
    ScriptInspectorRequest(@NotNull InspectorSession session, long requestId,
                           @NotNull String qualifiedMethod, @NotNull Map<@NotNull String, @Nullable Object> parameters) {
        this.session   = session;
        this.requestId = requestId;

        this.qualifiedMethod = qualifiedMethod;
        this.parameters      = Collections.unmodifiableMap(parameters);

        this.answered = new AtomicBoolean(false);
    }

    /**
     * @return the session of the connection
     */
    @NotNull InspectorSession getSession() {
        return this.session;
    }

    /**
     * @return the method with its domain, such as {@code Runtime.evaluate}
     */
    @NotNull String getQualifiedMethod() {
        return this.qualifiedMethod;
    }

    /**
     * @return the name of the domain, empty if the method has none
     */
    @NotNull String getDomainName() {
        return this.qualifiedMethod.substring(0, Math.max(this.qualifiedMethod.indexOf(DOMAIN_SEPARATOR), 0));
    }

    /**
     * @return the name of the method without its domain
     */
    public @NotNull String getMethod() {
        return this.qualifiedMethod.substring(this.qualifiedMethod.indexOf(DOMAIN_SEPARATOR) + 1);
    }

    /**
     * Returns the parameters. The values are {@link Map}, {@link List}, {@link String}, {@link Long}, {@link Double}, {@link Boolean} and
     * {@code null}.
     *
     * @return the parameters as JSON values
     */
    public @NotNull Map<@NotNull String, @Nullable Object> getParameters() {
        return this.parameters;
    }

    /**
     * @return {@code true} if the request was answered, {@code false} otherwise
     */
    public boolean isAnswered() {
        return this.answered.get();
    }

    /**
     * @return {@code true} if the connection of the request is open, {@code false} otherwise
     */
    public boolean isConnected() {
        return !this.session.isClosed();
    }


    /**
     * Finds a string parameter.
     *
     * @param name the name of the parameter
     * @return the string, or {@code null} if the parameter is absent or {@code null}
     * @throws ScriptInspectorParameterException if the parameter is no string
     */
    public @Nullable String findText(@NotNull String name) {
        Object value = this.parameters.get(name);

        if (value == null) {
            return null;
        }

        if (!(value instanceof String text)) {
            throw new ScriptInspectorParameterException(name, TEXT);
        }

        return text;
    }

    /**
     * Reads a string parameter.
     *
     * @param name the name of the parameter
     * @return the string
     * @throws ScriptInspectorParameterException if the parameter is absent or no string
     */
    public @NotNull String getText(@NotNull String name) {
        String text = this.findText(name);

        if (text == null) {
            throw new ScriptInspectorParameterException(name, TEXT);
        }

        return text;
    }

    /**
     * Reads a whole number.
     *
     * @param name the name of the parameter
     * @return the number
     * @throws ScriptInspectorParameterException if the parameter is absent or no whole number of the range of an {@code int}
     */
    public int getInt(@NotNull String name) {
        this.checkPresent(name, WHOLE_NUMBER);

        return this.getInt(name, 0);
    }

    /**
     * Reads a whole number.
     *
     * @param name         the name of the parameter
     * @param defaultValue the value of an absent or {@code null} parameter
     * @return the number
     * @throws ScriptInspectorParameterException if the parameter is no whole number of the range of an {@code int}
     */
    public int getInt(@NotNull String name, int defaultValue) {
        Object value = this.parameters.get(name);

        if (value == null) {
            return defaultValue;
        }

        if (!(value instanceof Number number) || number.doubleValue() != number.intValue()) {
            throw new ScriptInspectorParameterException(name, WHOLE_NUMBER);
        }

        return number.intValue();
    }

    /**
     * Reads a number.
     *
     * @param name the name of the parameter
     * @return the number
     * @throws ScriptInspectorParameterException if the parameter is absent or no number
     */
    public double getDouble(@NotNull String name) {
        this.checkPresent(name, NUMBER);

        return this.getDouble(name, 0);
    }

    /**
     * Reads a number.
     *
     * @param name         the name of the parameter
     * @param defaultValue the value of an absent or {@code null} parameter
     * @return the number
     * @throws ScriptInspectorParameterException if the parameter is no number
     */
    public double getDouble(@NotNull String name, double defaultValue) {
        Object value = this.parameters.get(name);

        if (value == null) {
            return defaultValue;
        }

        if (!(value instanceof Number number)) {
            throw new ScriptInspectorParameterException(name, NUMBER);
        }

        return number.doubleValue();
    }

    /**
     * Reads a boolean parameter.
     *
     * @param name the name of the parameter
     * @return the boolean
     * @throws ScriptInspectorParameterException if the parameter is absent or no boolean
     */
    public boolean getBoolean(@NotNull String name) {
        this.checkPresent(name, BOOLEAN);

        return this.getBoolean(name, false);
    }

    /**
     * Reads a boolean parameter.
     *
     * @param name         the name of the parameter
     * @param defaultValue the value of an absent or {@code null} parameter
     * @return the boolean
     * @throws ScriptInspectorParameterException if the parameter is no boolean
     */
    public boolean getBoolean(@NotNull String name, boolean defaultValue) {
        Object value = this.parameters.get(name);

        if (value == null) {
            return defaultValue;
        }

        if (!(value instanceof Boolean flag)) {
            throw new ScriptInspectorParameterException(name, BOOLEAN);
        }

        return flag;
    }

    private void checkPresent(@NotNull String name, @NotNull String expected) {
        if (this.parameters.get(name) == null) {
            throw new ScriptInspectorParameterException(name, expected);
        }
    }

    /**
     * Answers the request with a result. The values are {@link Map}, {@link List}, {@link String}, {@link Long}, {@link Integer}, finite
     * {@link Double}, {@link Boolean} and {@code null}.
     *
     * @param result the result
     * @throws IllegalArgumentException if the result contains another value
     */
    public void reply(@NotNull Map<@NotNull String, @Nullable Object> result) {
        this.answer("result", result);
    }

    /**
     * Answers the request with an error.
     *
     * @param message the message
     */
    public void fail(@NotNull String message) {
        this.fail(SERVER_ERROR, message);
    }

    /**
     * Answers the request with the error for an unknown method.
     */
    public void failUnknownMethod() {
        this.fail(UNKNOWN_METHOD, Exceptions.format("'{0}' wasn't found", this.qualifiedMethod));
    }

    /**
     * Answers the request with an error that has the message of an exception.
     *
     * @param failure the exception
     */
    void fail(@NotNull RuntimeException failure) {
        this.fail(failure instanceof ScriptInspectorParameterException ? INVALID_PARAMETERS : SERVER_ERROR, String.valueOf(failure.getMessage()));
    }

    private void fail(int code, @NotNull String message) {
        Map<String, Object> error = new LinkedHashMap<>();

        error.put("code", code);
        error.put("message", message);

        this.answer("error", error);
    }

    private void answer(@NotNull String key, @NotNull Map<String, @Nullable Object> value) {
        Map<String, Object> response = new LinkedHashMap<>();

        response.put("id", this.requestId);
        response.put(key, value);

        String message = JsonWriterUtils.write(response);

        if (this.answered.compareAndSet(false, true)) {
            this.session.sendAnswer(this, message);
        }
    }
}
