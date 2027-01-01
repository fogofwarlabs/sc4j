package org.fogofwarlabs.sc4j.manifest.settings;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationProblem;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Defines a {@code list} setting, declared in code: a list of values of one element setting, with at least a minimum and at most a maximum
 * count of elements. The JSON value is an array of the element setting's JSON values; each element passes the element setting's checks,
 * reported as {@code name[index]}. The value is an unmodifiable list.
 *
 * @param <E> the Java type of the elements
 */
public final class ListSetting<E> extends SettingDefinition<List<E>> {
    private final @NotNull SettingDefinition<E> element;
    private final int minimumCount;
    private final int maximumCount;

    /**
     * Creates a {@link ListSetting} instance.
     *
     * @param key          the key of the value in the settings value file
     * @param label        the label of the form field
     * @param description  the longer description, or {@code null}
     * @param required     whether a value (or a default) must exist before the mod runs
     * @param defaultValue the list used when none is saved, or {@code null}
     * @param message      the localized message a form shows when a check fails, or {@code null} for the generic one
     * @param element      the setting of one element: its type, conversion and checks; its key, label and default are not used
     * @param minimumCount the fewest elements
     * @param maximumCount the most elements
     * @throws IllegalArgumentException if the minimum count is negative or above the maximum count
     */
    public ListSetting(@NotNull String key, @NotNull LocalizedText label, @Nullable LocalizedText description,
                       boolean required, @Nullable List<E> defaultValue, @Nullable LocalizedText message,
                       @NotNull SettingDefinition<E> element, int minimumCount, int maximumCount) {
        super(SettingKey.ofList(key, element.getKey().getValueType()), label, description, required,
              defaultValue == null ? null : List.copyOf(defaultValue), message);

        if (minimumCount < 0 || minimumCount > maximumCount) {
            throw Exceptions.newIllegalArgumentException("The list setting {0} has the counts {1} to {2}.", key, minimumCount, maximumCount);
        }

        this.element      = element;
        this.minimumCount = minimumCount;
        this.maximumCount = maximumCount;
    }

    /**
     * @return the type of the setting
     */
    @Override
    public @NotNull SettingType getType() {
        return SettingType.LIST;
    }

    /**
     * @return the setting of one element
     */
    public @NotNull SettingDefinition<E> getElement() {
        return this.element;
    }

    /**
     * @return the fewest elements
     */
    public int getMinimumCount() {
        return this.minimumCount;
    }

    /**
     * @return the most elements
     */
    public int getMaximumCount() {
        return this.maximumCount;
    }

    /**
     * Creates the same setting with another default value; the schema reader converts the manifest's {@code default} with the setting first.
     *
     * @param defaultValue the value used when none is saved, or {@code null}
     * @return the created setting
     */
    @Override
    @NotNull ListSetting<E> withDefaultValue(@Nullable List<E> defaultValue) {
        return new ListSetting<>(this.getName(), this.getLabel(), this.findDescription(), this.isRequired(), defaultValue, this.findMessage(),
                                 this.element, this.minimumCount, this.maximumCount);
    }

    /**
     * Creates the same setting whose checks also look at the file system, for elements that hold paths.
     *
     * @return the created setting
     */
    @Override
    @NotNull ListSetting<E> withPlaceChecks() {
        return new ListSetting<>(this.getName(), this.getLabel(), this.findDescription(), this.isRequired(), this.findDefaultValue(), this.findMessage(),
                                 this.element.withPlaceChecks(), this.minimumCount, this.maximumCount);
    }

    /**
     * Converts a parsed JSON value to the Java value of this setting's type. A value of the wrong JSON type is not valid.
     *
     * @param json the parsed JSON value
     * @return the unmodifiable list, or {@code null} if the JSON value is not an array of values of the element setting
     */
    @Override
    public @Nullable List<E> convert(@NotNull Object json) {
        if (!(json instanceof List<?> array)) {
            return null;
        }

        List<E> values = new ArrayList<>(array.size());

        for (Object item : array) {
            E value = item == null ? null : this.element.convert(item);

            if (value == null) {
                return null;
            }

            values.add(value);
        }

        return List.copyOf(values);
    }

    /**
     * Converts a value to its JSON value.
     *
     * @param value the value
     * @return the JSON value: an array of the elements' JSON values
     */
    @Override
    public @NotNull Object toJson(@NotNull List<E> value) {
        List<Object> array = new ArrayList<>(value.size());

        for (E item : value) {
            array.add(this.element.toJson(item));
        }

        return array;
    }

    /**
     * Runs the type's declarative checks on a value.
     *
     * @param value    the value
     * @param problems receives a problem for each failed check, with this setting's {@link #findMessage() message}
     */
    @Override
    public void check(@NotNull List<E> value, @NotNull ValidationResult.Builder problems) {
        int count = value.size();

        if (count < this.minimumCount || count > this.maximumCount) {
            problems.addCheckFailure(ProblemCode.VALUE_RANGE, this.getName(), this.findMessage(),
                                     "{0} elements are not {1} to {2}.", count, this.minimumCount, this.maximumCount);
        }

        for (int index = 0; index < count; index++) {
            ValidationResult.Builder elementProblems = new ValidationResult.Builder();
            E item = this.element.cast(value.get(index));

            this.element.check(item, elementProblems);

            for (ValidationProblem problem : elementProblems.build().getProblems()) {
                problems.add(new ValidationProblem(problem.getCode(), this.getName() + "[" + index + "]", problem.getText(), this.findMessage()));
            }
        }
    }
}
