package org.fogofwarlabs.sc4j.engine.script.inspector;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonReader;
import org.fogofwarlabs.sc4j.engine.script.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Creates the remote objects of the Chrome DevTools Protocol for the script values of one DevTools session: describes a value, assigns an object
 * an id in an object group, lists the properties of an object by id, and describes script errors.
 * <p>
 * A host object ({@link ScriptInspectorTarget}) is described by its {@code toString}; its preview and its internal properties are the values
 * of its methods of the host's files. Any other object is described by the name of its constructor, and its preview holds its own
 * enumerable properties. The stacks of errors do not contain the frames of the host's files.
 * <p>
 * The methods that read a script value operate the debugger: they run on the host's thread between the calls of the machine, or within a
 * pause of the debugger. The objects with ids are held until their release.
 */
final class InspectorObjects {
    private static final int OBJECT_PREVIEW_PROPERTIES = 5;
    private static final int ARRAY_PREVIEW_PROPERTIES = 100;
    private static final int PREVIEW_STRING_LENGTH = 100;
    private static final @NotNull String PREVIEW_STRING_END = "...";

    private static final double LARGEST_EXACT_INTEGER = 0x1.0p53;
    private static final @NotNull String BIG_INT_SUFFIX = "n";
    private static final @NotNull String PROTOTYPE_PROPERTY = "[[Prototype]]";
    private static final @NotNull Pattern ARRAY_INDEX = Pattern.compile("0|[1-9]\\d*");

    private static final @NotNull String UNCAUGHT_TEXT = "Uncaught";
    private static final @NotNull String ERROR_CLASS = "Error";
    private static final @NotNull String STACK_LINE_PREFIX = "at ";
    private static final @NotNull String STACK_LINE_INDENT = "\n    ";

    private static final int ALL_HOST_VALUES = Integer.MAX_VALUE;
    /**
     * The function that finds the methods of a host object: called on an object, it returns {@code null} if the object has no {@code toString}
     * function of a file, else {@code [file, methods]}: the file of its {@code toString}, and the methods without parameters whose names are
     * {@code exists} or start with {@code get}, {@code is} or {@code has} and a capital letter, each name followed by the file of the method,
     * nearer objects of the prototype chain first.
     */
    private static final @NotNull String HOST_METHODS_FUNCTION = """
                                                                 function () {
                                                                     var fileName = Object.getOwnPropertyDescriptor(Function.prototype, 'fileName');
                                                                     var findFile = function (target) {
                                                                         try {
                                                                             var name = typeof target === 'function' && fileName !== undefined ? fileName.get.call(target) : undefined;
                                                                             return typeof name === 'string' ? name : null;
                                                                         } catch (error) {
                                                                             return null;
                                                                         }
                                                                     };
                                                                     var toString;
                                                                     for (var owner = this; owner !== null && toString === undefined; owner = Object.getPrototypeOf(owner)) {
                                                                         var own = Object.getOwnPropertyDescriptor(owner, 'toString');
                                                                         if (own !== undefined) {
                                                                             toString = 'value' in own ? own.value : null;
                                                                         }
                                                                     }
                                                                     var toStringFile = findFile(toString);
                                                                     if (toStringFile === null) {
                                                                         return null;
                                                                     }
                                                                     var methods = [];
                                                                     var seen = Object.create(null);
                                                                     for (var current = this; current !== null; current = Object.getPrototypeOf(current)) {
                                                                         var names = Object.getOwnPropertyNames(current);
                                                                         for (var index = 0; index < names.length; index++) {
                                                                             var name = names[index];
                                                                             if (seen[name] === true) {
                                                                                 continue;
                                                                             }
                                                                             seen[name] = true;
                                                                             var descriptor = Object.getOwnPropertyDescriptor(current, name);
                                                                             if (!/^((get|is|has)[A-Z].*|exists)$/.test(name) || descriptor === undefined || !('value' in descriptor) ||
                                                                                 typeof descriptor.value !== 'function' || descriptor.value.length !== 0) {
                                                                                 continue;
                                                                             }
                                                                             var methodFile = findFile(descriptor.value);
                                                                             if (methodFile !== null) {
                                                                                 methods.push(name, methodFile);
                                                                             }
                                                                         }
                                                                     }
                                                                     return [toStringFile, methods];
                                                                 }
                                                                 """;
    /**
     * The function that describes a host object: called on it with a limit and method names, it returns {@code [description, values,
     * overflow]}, the values as pairs of a method name with {@code ()} and its value, up to the limit.
     */
    private static final @NotNull String HOST_VALUES_FUNCTION = """
                                                                function (limit, names) {
                                                                    var description;
                                                                    try {
                                                                        description = String(this.toString());
                                                                    } catch (error) {
                                                                        description = undefined;
                                                                    }
                                                                    var values = [];
                                                                    var overflow = false;
                                                                    for (var index = 0; index < names.length; index++) {
                                                                        if (values.length / 2 >= limit) {
                                                                            overflow = true;
                                                                            break;
                                                                        }
                                                                        try {
                                                                            values.push(names[index] + '()', this[names[index]]());
                                                                        } catch (error) {
                                                                            // A value that cannot be read, such as of a removed object, is skipped.
                                                                        }
                                                                    }
                                                                    return [description, values, overflow];
                                                                }
                                                                """;
    /**
     * The function that returns the JSON text of its {@code this} value.
     */
    private static final @NotNull String JSON_FUNCTION = "function () { return JSON.stringify(this); }";
    private static final @NotNull String NO_JSON_MESSAGE = "Object couldn't be returned by value";

    /**
     * Represents the origin of a remote object: its object group, without which it has no id, the execution context whose code reads its
     * properties, and whether that code runs as an inspection.
     */
    static final class Origin {
        private final @Nullable String group;
        private final @NotNull InspectedTarget.ExecutionContext context;
        private final boolean inspection;

        /**
         * Creates an {@link Origin} instance.
         *
         * @param group      the object group, or {@code null} for objects without ids
         * @param context    the execution context
         * @param inspection whether the context reads the properties as an inspection
         */
        Origin(@Nullable String group, @NotNull InspectedTarget.ExecutionContext context, boolean inspection) {
            this.group      = group;
            this.context    = context;
            this.inspection = inspection;
        }

        /**
         * @return the execution context
         */
        @NotNull InspectedTarget.ExecutionContext getContext() {
            return this.context;
        }

        /**
         * @return {@code true} if the context reads the properties as an inspection, {@code false} otherwise
         */
        boolean isInspection() {
            return this.inspection;
        }
    }

    /**
     * An object that has an id.
     */
    static final class Entry {
        private final @NotNull ScriptDebugValue value;
        private final @NotNull Origin origin;

        private Entry(@NotNull ScriptDebugValue value, @NotNull Origin origin) {
            this.value  = value;
            this.origin = origin;
        }

        /**
         * @return the object
         */
        @NotNull ScriptDebugValue getValue() {
            return this.value;
        }

        /**
         * @return the group and execution context of the object
         */
        @NotNull Origin getOrigin() {
            return this.origin;
        }
    }

    /**
     * The value of a method of a host object, named with {@code ()}.
     */
    private static final class HostValue {
        private final @NotNull String name;
        private final @NotNull ScriptDebugValue value;

        private HostValue(@NotNull String name, @NotNull ScriptDebugValue value) {
            this.name  = name;
            this.value = value;
        }
    }

    /**
     * The description of a host object: its text and the values of its methods, which are released or moved to a remote object.
     */
    private static final class HostObject {
        private final @Nullable String description;
        private final @NotNull List<@NotNull HostValue> values;
        private final boolean overflow;

        private HostObject(@Nullable String description, @NotNull List<@NotNull HostValue> values, boolean overflow) {
            this.description = description;
            this.values      = values;
            this.overflow    = overflow;
        }
    }


    /**
     * Finds the name of a subtype in the Chrome DevTools Protocol, or returns {@code null} for {@link ScriptDebugValue.Subtype#NONE}.
     */
    private static @Nullable String findSubtypeName(@NotNull ScriptDebugValue.Subtype subtype) {
        return switch (subtype) {
            case NONE -> null;
            case ARRAY -> "array";
            case ERROR -> "error";
            case REGEXP -> "regexp";
            case MAP -> "map";
            case SET -> "set";
            case WEAK_MAP -> "weakmap";
            case WEAK_SET -> "weakset";
            case TYPED_ARRAY -> "typedarray";
            case ARRAY_BUFFER -> "arraybuffer";
            case DATA_VIEW -> "dataview";
            case PROMISE -> "promise";
            case GENERATOR -> "generator";
        };
    }

    /**
     * Creates the remote object of a primitive value, or returns {@code null} for a value that holds an object, function, symbol or big
     * integer.
     */
    private static @Nullable Map<String, Object> createPrimitiveObject(@NotNull ScriptDebugValue value) {
        Map<String, Object> remote = new LinkedHashMap<>();

        switch (value.getType()) {
            case UNDEFINED -> remote.put("type", "undefined");
            case NULL -> {
                remote.put("type", "object");
                remote.put("subtype", "null");
                remote.put("value", null);
            }
            case BOOLEAN -> {
                remote.put("type", "boolean");
                remote.put("value", value.findPrimitive());
            }
            case NUMBER -> {
                double number = value.findPrimitive() instanceof Number primitive ? primitive.doubleValue() : Double.NaN;
                String unserializable = findUnserializableNumber(number);

                remote.put("type", "number");

                if (unserializable == null) {
                    remote.put("value", toJsonNumber(number));
                } else {
                    remote.put("unserializableValue", unserializable);
                }

                remote.put("description", value.getDescription());
            }
            case STRING -> {
                remote.put("type", "string");
                remote.put("value", value.findPrimitive());
            }
            default -> {
                return null;
            }
        }

        return remote;
    }

    private static void putBigInt(@NotNull Map<String, Object> remote, @NotNull ScriptDebugValue value) {
        String text = value.getDescription() + BIG_INT_SUFFIX;

        remote.put("type", "bigint");
        remote.put("unserializableValue", text);
        remote.put("description", text);
    }

    private static @Nullable String findUnserializableNumber(double value) {
        if (Double.isNaN(value)) {
            return "NaN";
        }

        if (Double.isInfinite(value)) {
            return value > 0 ? "Infinity" : "-Infinity";
        }

        return value == 0 && Double.doubleToRawLongBits(value) != 0 ? "-0" : null;
    }

    private static @NotNull Object toJsonNumber(double value) {
        return value == Math.rint(value) && Math.abs(value) <= LARGEST_EXACT_INTEGER ? (Object) (long) value : (Object) value;
    }

    /**
     * Returns the description of an error without the frames of the host's files.
     */
    private static @NotNull String describeError(@NotNull InspectedTarget target, @NotNull String description) {
        String[] lines = description.split("\n");
        StringBuilder text = new StringBuilder(lines[0]);

        for (int index = 1; index < lines.length; index++) {
            String frame = lines[index].strip();

            if (frame.startsWith(STACK_LINE_PREFIX) && !isHostFrame(target, frame)) {
                text.append(STACK_LINE_INDENT).append(frame);
            }
        }

        return text.toString();
    }

    private static boolean isHostFrame(@NotNull InspectedTarget target, @NotNull String stackLine) {
        return ScriptStackFrame.parse(stackLine).stream().anyMatch(frame -> target.isHostFile(frame.getFileName()));
    }

    /**
     * Reads the frames of the stack of an error description, without those of the host's files, as the call frames of a {@code StackTrace}.
     */
    private static @NotNull List<Object> readCallFrames(@NotNull InspectedTarget target, @NotNull String description) {
        List<Object> callFrames = new ArrayList<>();

        for (ScriptStackFrame frame : ScriptStackFrame.parse(description)) {
            if (target.isHostFile(frame.getFileName())) {
                continue;
            }

            Map<String, Object> callFrame = new LinkedHashMap<>();

            callFrame.put("functionName", Objects.requireNonNullElse(frame.findFunctionName(), ""));
            callFrame.put("scriptId", "0");
            callFrame.put("url", frame.getFileName());
            callFrame.put("lineNumber", Math.max(frame.getLine() - 1, 0));
            callFrame.put("columnNumber", Math.max(frame.getColumn() - 1, 0));
            callFrames.add(callFrame);
        }

        return callFrames;
    }

    private static @NotNull String shorten(@NotNull String text) {
        return text.length() > PREVIEW_STRING_LENGTH ? text.substring(0, PREVIEW_STRING_LENGTH) + PREVIEW_STRING_END : text;
    }

    private static @NotNull Map<String, Object> createPropertyPreview(@NotNull String name, @NotNull ScriptDebugValue value) {
        Map<String, Object> property = new LinkedHashMap<>();
        Map<String, Object> primitive = createPrimitiveObject(value);

        property.put("name", name);

        if (primitive != null) {
            property.put("type", primitive.get("type"));
            property.put("value", shorten(value.getDescription()));

            if (primitive.containsKey("subtype")) {
                property.put("subtype", primitive.get("subtype"));
            }

            return property;
        }

        switch (value.getType()) {
            case BIG_INT -> {
                property.put("type", "bigint");
                property.put("value", value.getDescription() + BIG_INT_SUFFIX);
            }
            case SYMBOL -> {
                property.put("type", "symbol");
                property.put("value", value.getDescription());
            }
            case FUNCTION -> {
                property.put("type", "function");
                property.put("value", "");
            }
            default -> {
                String subtype = findSubtypeName(value.getSubtype());

                property.put("type", "object");
                property.put("value", value.getSubtype() == ScriptDebugValue.Subtype.ERROR ? value.getClassName() : shorten(value.getDescription()));

                if (subtype != null) {
                    property.put("subtype", subtype);
                }
            }
        }

        return property;
    }

    private static @Nullable ScriptDebugValue findValue(@NotNull List<ScriptDebugProperty> properties, @NotNull String name) {
        for (ScriptDebugProperty property : properties) {
            if (property.getName().equals(name)) {
                return property.findValue();
            }
        }

        return null;
    }

    private static void releaseHostValues(@NotNull ScriptDebugger debugger, @NotNull List<HostValue> values) {
        for (HostValue value : values) {
            debugger.release(value.value);
        }
    }

    private static void releaseProperties(@NotNull ScriptDebugger debugger, @NotNull List<ScriptDebugProperty> properties) {
        for (ScriptDebugProperty property : properties) {
            releaseProperty(debugger, property);
        }
    }

    private static void releaseProperty(@NotNull ScriptDebugger debugger, @NotNull ScriptDebugProperty property) {
        for (ScriptDebugValue value : new ScriptDebugValue[]{property.findValue(), property.findGetter(), property.findSetter()}) {
            if (value != null) {
                debugger.release(value);
            }
        }
    }


    private final @NotNull Map<String, Entry> entries;
    private long nextObjectId;
    private int nextExceptionId;

    /**
     * Creates an {@link InspectorObjects} instance without objects.
     */
    InspectorObjects() {
        this.entries         = new HashMap<>();
        this.nextObjectId    = 1;
        this.nextExceptionId = 1;
    }

    /**
     * Finds an object by id.
     *
     * @param objectId the id
     * @return the object's entry, or {@code null} if no object has the id
     */
    synchronized @Nullable Entry findEntry(@NotNull String objectId) {
        return this.entries.get(objectId);
    }

    /**
     * Releases an object.
     *
     * @param target   the target whose debugger holds the object
     * @param objectId the object's id
     */
    void release(@NotNull InspectedTarget target, @NotNull String objectId) {
        Entry entry;

        synchronized (this) {
            entry = this.entries.remove(objectId);
        }

        if (entry != null) {
            target.getDebugger().release(entry.value);
        }
    }

    /**
     * Releases the objects of a group.
     *
     * @param target the target whose debugger holds the objects
     * @param group  the group
     */
    void releaseGroup(@NotNull InspectedTarget target, @NotNull String group) {
        List<Entry> released = new ArrayList<>();

        synchronized (this) {
            for (Iterator<Entry> iterator = this.entries.values().iterator(); iterator.hasNext(); ) {
                Entry entry = iterator.next();

                if (group.equals(entry.origin.group)) {
                    released.add(entry);
                    iterator.remove();
                }
            }
        }

        for (Entry entry : released) {
            target.getDebugger().release(entry.value);
        }
    }

    /**
     * Releases every object.
     *
     * @param target the target whose debugger holds the objects
     */
    void releaseAll(@NotNull InspectedTarget target) {
        List<Entry> released;

        synchronized (this) {
            released = List.copyOf(this.entries.values());

            this.entries.clear();
        }

        for (Entry entry : released) {
            target.getDebugger().release(entry.value);
        }
    }

    /**
     * Removes every object without releasing it in the machine. Called when the target changes.
     */
    synchronized void clear() {
        this.entries.clear();
    }

    /**
     * Creates the remote object of a value: a primitive by value, an object with an id in the origin's group; without a group the value is
     * released.
     *
     * @param target  the target whose debugger holds the value
     * @param value   the value
     * @param origin  the group and execution context of the objects
     * @param preview whether an object gets a preview of its properties
     * @return the remote object
     * @throws ScriptException if the memory or the budget runs out
     */
    @NotNull Map<String, Object> createRemoteObject(@NotNull InspectedTarget target, @NotNull ScriptDebugValue value, @NotNull Origin origin,
                                                    boolean preview) throws ScriptException {
        Map<String, Object> primitive = createPrimitiveObject(value);

        if (primitive != null) {
            return primitive;
        }

        ScriptDebugger debugger = target.getDebugger();
        Map<String, Object> remote = new LinkedHashMap<>();

        try {
            switch (value.getType()) {
                case BIG_INT -> {
                    putBigInt(remote, value);

                    debugger.release(value);

                    return remote;
                }
                case SYMBOL -> {
                    remote.put("type", "symbol");
                    remote.put("description", value.getDescription());
                }
                case FUNCTION -> {
                    remote.put("type", "function");
                    remote.put("className", "Function");
                    remote.put("description", value.getDescription());
                }
                default -> {
                    HostObject hostObject = this.findHostObject(target, value, OBJECT_PREVIEW_PROPERTIES);
                    String description = this.describeObject(target, value, hostObject);
                    String subtype = findSubtypeName(value.getSubtype());

                    remote.put("type", "object");

                    if (subtype != null) {
                        remote.put("subtype", subtype);
                    }

                    remote.put("className", value.getClassName());
                    remote.put("description", description);

                    if (preview) {
                        remote.put("preview", this.createPreview(debugger, value, hostObject, description));
                    }

                    if (hostObject != null) {
                        releaseHostValues(debugger, hostObject.values);
                    }
                }
            }
        } catch (ScriptException | RuntimeException failure) {
            debugger.release(value);

            throw failure;
        }

        if (origin.group == null) {
            debugger.release(value);

            return remote;
        }

        synchronized (this) {
            String objectId = Long.toString(this.nextObjectId++);

            this.entries.put(objectId, new Entry(value, origin));
            remote.put("objectId", objectId);
        }

        return remote;
    }

    private @NotNull String describeObject(@NotNull InspectedTarget target, @NotNull ScriptDebugValue value, @Nullable HostObject hostObject) {
        if (hostObject != null && hostObject.description != null) {
            return hostObject.description;
        }

        boolean error = ERROR_CLASS.equals(value.getClassName()) || value.getSubtype() == ScriptDebugValue.Subtype.ERROR;

        return error ? describeError(target, value.getDescription()) : value.getDescription();
    }

    /**
     * Describes a host object, or returns {@code null} for any other object.
     */
    private @Nullable HostObject findHostObject(@NotNull InspectedTarget target, @NotNull ScriptDebugValue object, int limit) throws ScriptException {
        ScriptDebugger debugger = target.getDebugger();
        List<String> names = this.findHostMethods(target, object);

        if (names == null) {
            return null;
        }

        ScriptDebugResult result = debugger.callFunction(HOST_VALUES_FUNCTION, object, limit, names);
        ScriptDebugValue described = result.getValue();

        if (result.isThrown() || !described.isObject()) {
            debugger.release(described);

            return null;
        }

        try {
            List<ScriptDebugProperty> parts = debugger.getProperties(described, true);
            ScriptDebugValue text = findValue(parts, "0");
            ScriptDebugValue values = findValue(parts, "1");
            ScriptDebugValue overflow = findValue(parts, "2");
            List<ScriptDebugProperty> pairs = values != null && values.isObject() ? debugger.getProperties(values, true) : List.of();
            List<HostValue> hostValues = new ArrayList<>();

            for (int index = 0; index < pairs.size(); index++) {
                ScriptDebugProperty name = pairs.get(index);
                ScriptDebugProperty value = index + 1 < pairs.size() ? pairs.get(index + 1) : null;
                boolean pair = index % 2 == 0 && value != null && ARRAY_INDEX.matcher(value.getName()).matches() && value.findValue() != null &&
                               name.findValue() != null && name.findValue().findPrimitive() instanceof String;

                if (pair) {
                    hostValues.add(new HostValue((String) Objects.requireNonNull(name.findValue().findPrimitive()), value.findValue()));

                    index++;
                } else {
                    releaseProperty(debugger, name);
                }
            }

            releaseProperties(debugger, parts);

            return new HostObject(text != null && text.findPrimitive() instanceof String description ? description : null, hostValues,
                                  overflow != null && Boolean.TRUE.equals(overflow.findPrimitive()));
        } finally {
            debugger.release(described);
        }
    }

    /**
     * Finds the names of the methods of a host object that the host's files define, or returns {@code null} if the object is no host object.
     */
    private @Nullable List<String> findHostMethods(@NotNull InspectedTarget target, @NotNull ScriptDebugValue object) throws ScriptException {
        ScriptDebugger debugger = target.getDebugger();
        ScriptDebugResult result = debugger.callFunction(HOST_METHODS_FUNCTION, object);
        Object found;

        try {
            found = result.isThrown() || !result.getValue().isObject() ? null : debugger.findPlainValue(result.getValue());
        } finally {
            debugger.release(result.getValue());
        }

        if (!(found instanceof List<?> parts) || parts.size() != 2 || !(parts.getFirst() instanceof String file) || !target.isHostFile(file)) {
            return null;
        }

        List<String> names = new ArrayList<>();
        List<?> methods = parts.get(1) instanceof List<?> list ? list : List.of();

        for (int index = 0; index + 1 < methods.size(); index += 2) {
            if (methods.get(index) instanceof String name && methods.get(index + 1) instanceof String methodFile && target.isHostFile(methodFile)) {
                names.add(name);
            }
        }

        return names;
    }

    /**
     * Creates the preview of an object: the values of a host object, else its own enumerable properties, up to a few for an object and more
     * for an array.
     */
    private @NotNull Map<String, Object> createPreview(@NotNull ScriptDebugger debugger, @NotNull ScriptDebugValue object,
                                                       @Nullable HostObject hostObject, @NotNull String description) throws ScriptException {
        List<Object> properties = new ArrayList<>();
        boolean overflow = false;

        if (hostObject != null) {
            for (HostValue value : hostObject.values) {
                properties.add(createPropertyPreview(value.name, value.value));
            }

            overflow = hostObject.overflow;
        } else {
            int limit = object.getSubtype() == ScriptDebugValue.Subtype.ARRAY ? ARRAY_PREVIEW_PROPERTIES : OBJECT_PREVIEW_PROPERTIES;
            List<ScriptDebugProperty> own = debugger.getProperties(object, true);

            for (ScriptDebugProperty property : own) {
                if (!property.isEnumerable() || property.isSymbol()) {
                    continue;
                }

                if (properties.size() == limit) {
                    overflow = true;
                    break;
                }

                if (property.isAccessor()) {
                    properties.add(new LinkedHashMap<>(Map.of("name", property.getName(), "type", "accessor")));
                } else {
                    properties.add(createPropertyPreview(property.getName(), Objects.requireNonNull(property.findValue())));
                }
            }

            releaseProperties(debugger, own);
        }

        Map<String, Object> preview = new LinkedHashMap<>();
        String subtype = findSubtypeName(object.getSubtype());

        preview.put("type", "object");

        if (subtype != null) {
            preview.put("subtype", subtype);
        }

        preview.put("description", description);
        preview.put("overflow", overflow);
        preview.put("properties", properties);

        return preview;
    }

    /**
     * Lists the properties of an object by id, as {@code Runtime.getProperties} does.
     *
     * @param target                 the target whose debugger holds the object
     * @param entry                  the object's entry
     * @param ownProperties          whether only the object's own properties are listed, with its prototype and the values of a host object as internal properties
     * @param accessorPropertiesOnly whether only the accessor properties of the object's prototypes are listed
     * @param nonIndexedOnly         whether the properties of array indices are excluded
     * @param preview                whether the objects of the values get previews
     * @return the result of {@code Runtime.getProperties}: {@code result} and {@code internalProperties}
     * @throws ScriptException if the memory or the budget runs out or a proxy trap throws
     */
    @NotNull Map<String, Object> getProperties(@NotNull InspectedTarget target, @NotNull Entry entry, boolean ownProperties,
                                               boolean accessorPropertiesOnly, boolean nonIndexedOnly, boolean preview) throws ScriptException {
        ScriptDebugger debugger = target.getDebugger();
        Map<String, Object> result = new LinkedHashMap<>();
        List<Object> properties = new ArrayList<>();

        result.put("result", properties);

        if (!entry.value.isObject() || entry.value.getType() == ScriptDebugValue.Type.SYMBOL) {
            return result;
        }

        List<ScriptDebugProperty> listed = debugger.getProperties(entry.value, ownProperties && !accessorPropertiesOnly);

        for (ScriptDebugProperty property : listed) {
            boolean skipped = accessorPropertiesOnly && (property.isOwn() || !property.isAccessor()) ||
                              nonIndexedOnly && ARRAY_INDEX.matcher(property.getName()).matches() && !property.isSymbol();

            if (skipped) {
                releaseProperty(debugger, property);

                continue;
            }

            properties.add(this.createPropertyDescriptor(target, property, entry.origin, preview));
        }

        if (!ownProperties || accessorPropertiesOnly) {
            return result;
        }

        List<Object> internalProperties = new ArrayList<>();
        HostObject hostObject = this.findHostObject(target, entry.value, ALL_HOST_VALUES);

        if (hostObject != null) {
            for (int index = 0; index < hostObject.values.size(); index++) {
                HostValue value = hostObject.values.get(index);

                try {
                    internalProperties.add(this.createInternalProperty(target, value.name, value.value, entry.origin, preview));
                } catch (ScriptException | RuntimeException failure) {
                    releaseHostValues(debugger, hostObject.values.subList(index + 1, hostObject.values.size()));

                    throw failure;
                }
            }
        }

        ScriptDebugValue prototype = debugger.findPrototype(entry.value);

        if (prototype != null) {
            internalProperties.add(this.createInternalProperty(target, PROTOTYPE_PROPERTY, prototype, entry.origin, preview));
        }

        result.put("internalProperties", internalProperties);

        return result;
    }

    private @NotNull Map<String, Object> createPropertyDescriptor(@NotNull InspectedTarget target, @NotNull ScriptDebugProperty property,
                                                                  @NotNull Origin origin, boolean preview) throws ScriptException {
        Map<String, Object> descriptor = new LinkedHashMap<>();

        descriptor.put("name", property.getName());

        if (property.isAccessor()) {
            descriptor.put("get", this.createRemoteObject(target, Objects.requireNonNull(property.findGetter()), origin, false));
            descriptor.put("set", this.createRemoteObject(target, Objects.requireNonNull(property.findSetter()), origin, false));
        } else {
            descriptor.put("value", this.createRemoteObject(target, Objects.requireNonNull(property.findValue()), origin, preview));
            descriptor.put("writable", property.isWritable());
        }

        descriptor.put("configurable", property.isConfigurable());
        descriptor.put("enumerable", property.isEnumerable());
        descriptor.put("isOwn", property.isOwn());

        return descriptor;
    }

    private @NotNull Map<String, Object> createInternalProperty(@NotNull InspectedTarget target,
                                                                @NotNull String name, @NotNull ScriptDebugValue value,
                                                                @NotNull Origin origin, boolean preview) throws ScriptException {
        Map<String, Object> property = new LinkedHashMap<>();

        property.put("name", name);
        property.put("value", this.createRemoteObject(target, value, origin, preview));

        return property;
    }

    /**
     * Creates the remote object of a value with its JSON value ({@code returnByValue}) and releases the value.
     *
     * @param debugger the debugger that holds the value
     * @param value    the value
     * @return the remote object, with the value as the JSON value of {@code JSON.stringify}
     * @throws ScriptException          if the memory or the budget runs out
     * @throws IllegalArgumentException if {@code JSON.stringify} throws or returns no text for the value, such as for a cyclic object, a function or a symbol
     */
    @NotNull Map<String, Object> createValueObject(@NotNull ScriptDebugger debugger, @NotNull ScriptDebugValue value) throws ScriptException {
        Map<String, Object> primitive = createPrimitiveObject(value);

        if (primitive != null) {
            return primitive;
        }

        Map<String, Object> remote = new LinkedHashMap<>();

        try {
            if (value.getType() == ScriptDebugValue.Type.BIG_INT) {
                putBigInt(remote, value);

                return remote;
            }

            if (value.getType() == ScriptDebugValue.Type.SYMBOL) {
                throw Exceptions.newIllegalArgumentException(NO_JSON_MESSAGE);
            }

            ScriptDebugResult json = debugger.callFunction(JSON_FUNCTION, value);

            debugger.release(json.getValue());

            if (json.isThrown() || !(json.getValue().findPrimitive() instanceof String text)) {
                throw Exceptions.newIllegalArgumentException(NO_JSON_MESSAGE);
            }

            remote.put("type", value.getType() == ScriptDebugValue.Type.FUNCTION ? "function" : "object");
            remote.put("value", JsonReader.parse(text.getBytes(StandardCharsets.UTF_8)));

            return remote;
        } catch (IOException exception) {
            throw Exceptions.newIllegalStateException(exception, "JSON.stringify wrote no JSON: {0}", exception.getMessage());
        } finally {
            debugger.release(value);
        }
    }

    /**
     * Describes a thrown value as the {@code exceptionDetails} of the Chrome DevTools Protocol: the value as a remote object, and the location
     * and stack of an error outside the host's files.
     *
     * @param target the target whose debugger holds the value
     * @param thrown the thrown value
     * @param origin the group and execution context of the thrown object
     * @return the exception details
     * @throws ScriptException if the memory or the budget runs out
     */
    @NotNull Map<String, Object> createExceptionDetails(@NotNull InspectedTarget target, @NotNull ScriptDebugValue thrown, @NotNull Origin origin) throws ScriptException {
        String description = thrown.getDescription();

        return this.createExceptionDetails(readCallFrames(target, description), this.createRemoteObject(target, thrown, origin, false));
    }

    /**
     * Describes a script error as the {@code exceptionDetails} of the Chrome DevTools Protocol without running script code: an error object
     * of the error's name, message and stack outside the host's files.
     *
     * @param target    the target that the error comes from
     * @param exception the script error
     * @return the exception details
     */
    @NotNull Map<String, Object> createExceptionDetails(@NotNull InspectedTarget target, @NotNull ScriptException exception) {
        String name = Objects.requireNonNullElse(exception.findErrorName(), ERROR_CLASS);
        String message = Objects.requireNonNullElse(exception.findErrorMessage(), String.valueOf(exception.getMessage()));
        String stack = exception.findScriptStack();

        return this.createErrorDetails(target, name, name + ": " + message + (stack == null ? "" : "\n" + stack));
    }

    /**
     * Describes an error from its text as the {@code exceptionDetails} of the Chrome DevTools Protocol, without running script code.
     *
     * @param target      the target that the error comes from
     * @param className   the class name of the error
     * @param description the text of the error, with its stack
     * @return the exception details
     */
    @NotNull Map<String, Object> createErrorDetails(@NotNull InspectedTarget target, @NotNull String className, @NotNull String description) {
        Map<String, Object> thrown = new LinkedHashMap<>();

        thrown.put("type", "object");
        thrown.put("subtype", "error");
        thrown.put("className", className);
        thrown.put("description", describeError(target, description));

        return this.createExceptionDetails(readCallFrames(target, description), thrown);
    }

    private synchronized @NotNull Map<String, Object> createExceptionDetails(@NotNull List<Object> callFrames, @NotNull Map<String, Object> thrown) {
        Map<String, Object> details = new LinkedHashMap<>();

        details.put("exceptionId", this.nextExceptionId++);
        details.put("text", UNCAUGHT_TEXT);

        if (!callFrames.isEmpty() && callFrames.getFirst() instanceof Map<?, ?> first) {
            details.put("lineNumber", first.get("lineNumber"));
            details.put("columnNumber", first.get("columnNumber"));
            details.put("url", first.get("url"));
            details.put("stackTrace", Map.of("callFrames", callFrames));
        } else {
            details.put("lineNumber", 0);
            details.put("columnNumber", 0);
        }

        details.put("exception", thrown);

        return details;
    }
}
