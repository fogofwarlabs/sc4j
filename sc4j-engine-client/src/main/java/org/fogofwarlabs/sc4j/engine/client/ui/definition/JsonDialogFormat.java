package org.fogofwarlabs.sc4j.engine.client.ui.definition;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.client.ui.TextAlignment;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.resource.RawFile;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.*;

/**
 * Reads the engine's JSON dialog files ({@value #FILE_SUFFIX}): the dialog's bounds ({@code x} and {@code y}, by default {@code 0}, {@code width},
 * {@code height}) and its {@code controls}. A control has a {@code kind} (the name of a kind of the registry, for example {@code "list-box"}), its
 * bounds relative to its parent, and optionally an {@code id} and a {@code name} (each unique in the dialog), a {@code text}, its {@code align}ment
 * ({@code "left"}, {@code "center"} or {@code "right"}, by default left), its {@code properties} (an object of the properties its kind declares, by
 * name, each value as its property's codec reads it, for example {@code {"default": true, "hotkey": "o"}}) and its {@code children}. An unknown
 * field, kind, property or alignment, or an id or name used twice, is an error naming its place in the file.
 */
public final class JsonDialogFormat implements DialogFormat {
    /**
     * The format name.
     */
    public static final @NotNull String NAME = "sc4j-json";
    /**
     * The name suffix of the format's files.
     */
    public static final @NotNull String FILE_SUFFIX = ".json";

    private static final @NotNull String X_FIELD = "x";
    private static final @NotNull String Y_FIELD = "y";
    private static final @NotNull String WIDTH_FIELD = "width";
    private static final @NotNull String HEIGHT_FIELD = "height";
    private static final @NotNull String CONTROLS_FIELD = "controls";
    private static final @NotNull String ID_FIELD = "id";
    private static final @NotNull String NAME_FIELD = "name";
    private static final @NotNull String KIND_FIELD = "kind";
    private static final @NotNull String TEXT_FIELD = "text";
    private static final @NotNull String ALIGN_FIELD = "align";
    private static final @NotNull String PROPERTIES_FIELD = "properties";
    private static final @NotNull String CHILDREN_FIELD = "children";

    private static final @NotNull Set<@NotNull String> DIALOG_FIELDS = Set.of(X_FIELD, Y_FIELD, WIDTH_FIELD, HEIGHT_FIELD, CONTROLS_FIELD);
    private static final @NotNull Set<@NotNull String> CONTROL_FIELDS = Set.of(ID_FIELD, NAME_FIELD, KIND_FIELD, X_FIELD, Y_FIELD, WIDTH_FIELD,
                                                                               HEIGHT_FIELD, TEXT_FIELD, ALIGN_FIELD, PROPERTIES_FIELD,
                                                                               CHILDREN_FIELD);

    /**
     * Reads the controls of one file: resolves their kinds and properties and checks that ids and names are unique.
     */
    private static final class ControlReader {
        private final @NotNull ControlKindRegistry kinds;

        private final @NotNull Set<@NotNull Integer> ids;
        private final @NotNull Set<@NotNull String> names;

        private ControlReader(@NotNull ControlKindRegistry kinds) {
            this.kinds = kinds;

            this.ids   = new HashSet<>();
            this.names = new HashSet<>();
        }

        private @NotNull List<@NotNull ControlDefinition> readControls(@NotNull JsonObjectReader parent, @NotNull String field) throws IOException {
            if (!parent.has(field)) {
                return List.of();
            }

            List<?> elements = parent.getArray(field);
            List<ControlDefinition> controls = new ArrayList<>(elements.size());

            for (int index = 0; index < elements.size(); index++) {
                String location = JsonObjectReader.getElementLocation(parent.getLocation(field), index);

                controls.add(this.readControl(JsonObjectReader.of(elements.get(index), location)));
            }

            return controls;
        }

        private @NotNull ControlDefinition readControl(@NotNull JsonObjectReader control) throws IOException {
            checkFields(control, CONTROL_FIELDS);

            ControlKind kind = this.readKind(control);
            int id = control.getInt(ID_FIELD, Widget.NO_ID);
            String name = control.findText(NAME_FIELD);
            String alignment = control.findText(ALIGN_FIELD);

            if (id != Widget.NO_ID && !this.ids.add(id)) {
                throw Exceptions.newIOException("{0}: the control id {1} is used twice.", control.getLocation(ID_FIELD), id);
            }

            if (name != null && !this.names.add(name)) {
                throw Exceptions.newIOException("{0}: the control name {1} is used twice.", control.getLocation(NAME_FIELD), name);
            }

            ControlDefinition.Builder builder = ControlDefinition.builder(kind).setId(id).setName(name).setText(control.findText(TEXT_FIELD));

            if (alignment != null) {
                builder.setTextAlignment(readAlignment(control, alignment));
            }

            readProperties(control, kind, builder);

            for (ControlDefinition child : this.readControls(control, CHILDREN_FIELD)) {
                builder.addChild(child);
            }

            try {
                return builder.setBounds(control.getInt(X_FIELD), control.getInt(Y_FIELD), control.getInt(WIDTH_FIELD), control.getInt(HEIGHT_FIELD))
                              .build();
            } catch (IllegalArgumentException exception) {
                throw Exceptions.newIOException(exception, "{0}: {1}", control.getLocation(), exception.getMessage());
            }
        }

        private @NotNull ControlKind readKind(@NotNull JsonObjectReader control) throws IOException {
            String name = control.getText(KIND_FIELD);
            ControlKind kind = this.kinds.find(name);

            if (kind == null) {
                throw Exceptions.newIOException("{0}: unknown control kind {1}.", control.getLocation(KIND_FIELD), name);
            }

            return kind;
        }
    }

    private static @NotNull TextAlignment readAlignment(@NotNull JsonObjectReader control, @NotNull String text) throws IOException {
        for (TextAlignment alignment : TextAlignment.values()) {
            if (alignment.name().toLowerCase(Locale.ROOT).equals(text)) {
                return alignment;
            }
        }

        throw Exceptions.newIOException("{0}: unknown alignment {1}.", control.getLocation(ALIGN_FIELD), text);
    }

    private static void readProperties(@NotNull JsonObjectReader control, @NotNull ControlKind kind, @NotNull ControlDefinition.Builder builder) throws IOException {
        JsonObjectReader properties = control.findObject(PROPERTIES_FIELD);

        if (properties == null) {
            return;
        }

        for (Object name : properties.getNames()) {
            String propertyName = String.valueOf(name);
            ControlProperty<?> property = kind.findProperty(propertyName);
            Object value = properties.get(propertyName);

            if (property == null) {
                throw Exceptions.newIOException("{0}: the control kind {1} has no property {2}.",
                                                properties.getLocation(propertyName), kind, propertyName);
            }

            if (value != null) {
                setProperty(builder, property, value, properties.getLocation(propertyName));
            }
        }
    }

    private static <T> void setProperty(@NotNull ControlDefinition.Builder builder,
                                        @NotNull ControlProperty<T> property, @NotNull Object value, @NotNull String location) throws IOException {
        builder.set(property, property.read(value, location));
    }

    private static void checkFields(@NotNull JsonObjectReader object, @NotNull Set<@NotNull String> known) throws IOException {
        for (Object name : object.getNames()) {
            if (!known.contains(String.valueOf(name))) {
                throw Exceptions.newIOException("{0}: unknown field.", object.getLocation(String.valueOf(name)));
            }
        }
    }


    /**
     * Creates a {@link JsonDialogFormat} instance.
     */
    public JsonDialogFormat() {
    }

    /**
     * @return the format name, for an explicit choice and for diagnostics
     */
    @Override
    public @NotNull String getName() {
        return NAME;
    }

    /**
     * @return the name suffix of the format's files, {@value #FILE_SUFFIX}
     */
    @Override
    public @NotNull String getFileSuffix() {
        return FILE_SUFFIX;
    }


    /**
     * Reads a dialog file; control kinds named in the file resolve through a registry.
     * <p>
     * Parses the read-only view of the contents ({@link RawFile#getContentBuffer()}) without a copy.
     *
     * @param file  the dialog file
     * @param name  the dialog's id, its name for diagnostics
     * @param kinds the control kinds the file may name
     * @return the dialog definition
     * @throws IOException if the contents are not JSON, a field, kind, property or alignment is unknown, a property value is invalid, or an id or name is used twice
     */
    @Override
    public @NotNull DialogDefinition read(@NotNull RawFile file, @NotNull String name, @NotNull ControlKindRegistry kinds) throws IOException {
        JsonObjectReader definition = JsonObjectReader.parse(file.getContentBuffer(), file.getLocation());

        checkFields(definition, DIALOG_FIELDS);

        List<ControlDefinition> controls = new ControlReader(kinds).readControls(definition, CONTROLS_FIELD);

        try {
            return new DialogDefinition(name, definition.getInt(X_FIELD, 0), definition.getInt(Y_FIELD, 0),
                                        definition.getInt(WIDTH_FIELD), definition.getInt(HEIGHT_FIELD), controls);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "{0}: {1}", definition.getLocation(), exception.getMessage());
        }
    }
}
