package org.fogofwarlabs.sc4j.engine.script.inspector;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.script.ScriptDebugger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Represents the target that the inspector is attached to, with the execution contexts that DevTools evaluates in, each with the id that the
 * inspector gave it, and the script files that DevTools lists, in name order.
 */
final class InspectedTarget {
    private static final @NotNull String SCRIPT_ID_SEPARATOR = "/";
    private static final @NotNull String UNIQUE_ID_SEPARATOR = ".";
    private static final @NotNull List<String> SOURCE_MAP_PREFIXES = List.of("//# sourceMappingURL=", "//@ sourceMappingURL=");

    /**
     * An execution context of DevTools: a context of the target with its id.
     */
    static final class ExecutionContext {
        private final int id;
        private final @NotNull String uniqueId;

        private final @NotNull ScriptInspectorContext context;
        private final boolean defaultContext;

        private ExecutionContext(int id, @NotNull String uniqueId, @NotNull ScriptInspectorContext context, boolean defaultContext) {
            this.id       = id;
            this.uniqueId = uniqueId;

            this.context        = context;
            this.defaultContext = defaultContext;
        }

        /**
         * @return the id of the context
         */
        int getId() {
            return this.id;
        }

        /**
         * @return the id of the context that is unique among the inspector's targets
         */
        @NotNull String getUniqueId() {
            return this.uniqueId;
        }

        /**
         * @return the context of the target
         */
        @NotNull ScriptInspectorContext getContext() {
            return this.context;
        }

        /**
         * Creates the {@code ExecutionContextDescription} of the Chrome DevTools Protocol.
         *
         * @return the description
         */
        @NotNull Map<String, Object> createDescription() {
            Map<String, Object> description = new LinkedHashMap<>();
            Map<String, Object> auxiliaryData = new LinkedHashMap<>();

            auxiliaryData.put("isDefault", this.defaultContext);
            auxiliaryData.put("type", "default");

            description.put("id", this.id);
            description.put("origin", "");
            description.put("name", this.context.getName());
            description.put("uniqueId", this.uniqueId);
            description.put("auxData", auxiliaryData);

            return description;
        }
    }


    /**
     * Finds the URL of the source map of a script: the comment {@code //# sourceMappingURL=<url>} or {@code //@ sourceMappingURL=<url>} on its
     * last line that is not blank, with no space in the URL.
     */
    private static @Nullable String findSourceMapUrl(@NotNull String source) {
        String lastLine = source.substring(source.stripTrailing().lastIndexOf('\n') + 1).strip();

        for (String prefix : SOURCE_MAP_PREFIXES) {
            if (lastLine.startsWith(prefix) && lastLine.length() > prefix.length() && lastLine.indexOf(' ', prefix.length()) < 0) {
                return lastLine.substring(prefix.length());
            }
        }

        return null;
    }


    private final @NotNull ScriptInspectorTarget target;
    private final @NotNull ScriptDebugger debugger;

    private final @NotNull SortedMap<String, String> sources;
    private final @NotNull List<ExecutionContext> contexts;

    /**
     * Creates an {@link InspectedTarget} instance with the execution contexts of a target.
     *
     * @param target         the target
     * @param firstContextId the id of the first execution context, the next ones following it
     * @param targetId       the id of the inspector's target, which the unique ids of the contexts start with
     * @throws IllegalArgumentException if the target has no execution context
     */
    InspectedTarget(@NotNull ScriptInspectorTarget target, int firstContextId, @NotNull String targetId) {
        List<ScriptInspectorContext> declared = target.getContexts();

        if (declared.isEmpty()) {
            throw Exceptions.newIllegalArgumentException("The target {0} has no execution context", target.getName());
        }

        this.target   = target;
        this.debugger = target.getDebugger();

        this.sources  = new TreeMap<>(target.getSources());
        this.contexts = new ArrayList<>();

        for (int index = 0; index < declared.size(); index++) {
            int id = firstContextId + index;

            this.contexts.add(new ExecutionContext(id, targetId + UNIQUE_ID_SEPARATOR + id, declared.get(index), index == 0));
        }
    }

    /**
     * @return the target
     */
    @NotNull ScriptInspectorTarget getTarget() {
        return this.target;
    }

    /**
     * @return the debugger of the target's machine
     */
    @NotNull ScriptDebugger getDebugger() {
        return this.debugger;
    }

    /**
     * @return the sources of the script files by file name, in name order
     */
    @NotNull SortedMap<String, String> getSources() {
        return this.sources;
    }

    /**
     * @return the execution contexts, the default one first
     */
    @NotNull List<ExecutionContext> getContexts() {
        return this.contexts;
    }

    /**
     * @return the default execution context
     */
    @NotNull ExecutionContext getDefaultContext() {
        return this.contexts.getFirst();
    }

    /**
     * Checks whether a file belongs to the host's own code ({@link ScriptInspectorTarget#isHostFile}).
     *
     * @param fileName the file name
     * @return {@code true} if the file is of the host's own code, {@code false} otherwise
     */
    boolean isHostFile(@NotNull String fileName) {
        return this.target.isHostFile(fileName);
    }

    /**
     * Creates the parameters of the {@code Debugger.scriptParsed} event of each script file, in name order. A script's id is the unique id of
     * the default context and the file name; its URL is the file name, as in the stack traces. A script with a source map comment has the
     * URL of the comment as its {@code sourceMapURL}.
     *
     * @return the parameters
     */
    @NotNull List<Map<String, Object>> createScriptDescriptions() {
        List<Map<String, Object>> descriptions = new ArrayList<>();

        for (Map.Entry<String, String> script : this.sources.entrySet()) {
            String source = script.getValue();
            String sourceMapUrl = findSourceMapUrl(source);
            Map<String, Object> description = new LinkedHashMap<>();

            description.put("scriptId", this.getScriptId(script.getKey()));
            description.put("url", script.getKey());
            description.put("startLine", 0);
            description.put("startColumn", 0);
            description.put("endLine", (int) source.chars().filter(character -> character == '\n').count());
            description.put("endColumn", source.length() - (source.lastIndexOf('\n') + 1));
            description.put("executionContextId", this.getDefaultContext().getId());
            description.put("hash", Integer.toHexString(source.hashCode()));
            description.put("isModule", false);
            description.put("length", source.length());
            description.put("scriptLanguage", "JavaScript");

            if (sourceMapUrl != null) {
                description.put("sourceMapURL", sourceMapUrl);
            }

            descriptions.add(description);
        }

        return descriptions;
    }

    /**
     * Creates the id of a script in the {@code Debugger.scriptParsed} event: the unique id of the default context and the file name.
     *
     * @param fileName the file name
     * @return the id
     */
    @NotNull String getScriptId(@NotNull String fileName) {
        return this.getDefaultContext().getUniqueId() + SCRIPT_ID_SEPARATOR + fileName;
    }

    /**
     * Finds the source of a script by the id of its {@code Debugger.scriptParsed} event.
     *
     * @param scriptId the script id
     * @return the source, or {@code null} if the id names no script of the target
     */
    @Nullable String findScriptSource(@NotNull String scriptId) {
        String prefix = this.getDefaultContext().getUniqueId() + SCRIPT_ID_SEPARATOR;

        return scriptId.startsWith(prefix) ? this.sources.get(scriptId.substring(prefix.length())) : null;
    }

    /**
     * Finds an execution context by its id or unique id.
     *
     * @param contextId the id, or {@code -1} for none
     * @param uniqueId  the unique id, or {@code null} for none
     * @return the context with the unique id, else with the id, else the default context when neither is given; {@code null} if the given id names no context of the target
     */
    @Nullable ExecutionContext findContext(int contextId, @Nullable String uniqueId) {
        if (uniqueId == null && contextId < 0) {
            return this.getDefaultContext();
        }

        for (ExecutionContext context : this.contexts) {
            if (uniqueId != null ? context.uniqueId.equals(uniqueId) : context.id == contextId) {
                return context;
            }
        }

        return null;
    }
}
