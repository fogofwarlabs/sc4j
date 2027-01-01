package org.fogofwarlabs.sc4j.check;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.classfile.*;
import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

/**
 * Holds what the check needs of one method or field: its name, descriptor, access and mark.
 */
public final class MemberSummary {
    private static final char CLASS_START = 'L';
    private static final char CLASS_END = ';';

    /**
     * Creates a {@link MemberSummary} instance of a method.
     *
     * @param method the parsed method
     * @return the created {@link MemberSummary} instance
     */
    static @NotNull MemberSummary of(@NotNull MethodModel method) {
        return new MemberSummary(method.methodName().stringValue(), method.methodType().stringValue(), method.flags().flagsMask(),
                                 findSignature(method), AccessMark.find(method));
    }

    /**
     * Creates a {@link MemberSummary} instance of a field.
     *
     * @param field the parsed field
     * @return the created {@link MemberSummary} instance
     */
    static @NotNull MemberSummary of(@NotNull FieldModel field) {
        return new MemberSummary(field.fieldName().stringValue(), field.fieldType().stringValue(), field.flags().flagsMask(),
                                 findSignature(field), AccessMark.find(field));
    }

    /**
     * Lists the classes a descriptor names, without arrays and primitive types.
     *
     * @param descriptor a method or field descriptor, such as {@code (Ljava/nio/file/Path;[I)V}
     * @return the internal class names, in the order of the descriptor
     * @throws IllegalArgumentException if a class name has no end
     */
    static @NotNull List<@NotNull String> findTypes(@NotNull String descriptor) {
        List<String> types = new ArrayList<>();
        int start = descriptor.indexOf(CLASS_START);

        while (start >= 0) {
            int end = descriptor.indexOf(CLASS_END, start);

            if (end < 0) {
                throw Exceptions.newIllegalArgumentException("Malformed descriptor: {0}", descriptor);
            }

            types.add(descriptor.substring(start + 1, end));
            start = descriptor.indexOf(CLASS_START, end);
        }

        return types;
    }

    private static @Nullable String findSignature(@NotNull AttributedElement member) {
        return member.findAttribute(Attributes.signature()).map(attribute -> attribute.signature().stringValue()).orElse(null);
    }


    private final @NotNull String name;
    private final @NotNull String descriptor;

    private final int flags;
    private final @Nullable String signature;
    private final @Nullable AccessMark mark;

    private MemberSummary(@NotNull String name, @NotNull String descriptor, int flags, @Nullable String signature, @Nullable AccessMark mark) {
        this.name       = name;
        this.descriptor = descriptor;

        this.flags     = flags;
        this.signature = signature;
        this.mark      = mark;
    }

    /**
     * @return the name, {@code <init>} for a constructor
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the method or field descriptor
     */
    public @NotNull String getDescriptor() {
        return this.descriptor;
    }

    /**
     * @return the name followed by the descriptor, unique within the class
     */
    public @NotNull String getKey() {
        return this.name + this.descriptor;
    }

    /**
     * @return {@code true} if it is a method or constructor, {@code false} for a field
     */
    public boolean isMethod() {
        return this.descriptor.startsWith("(");
    }

    /**
     * @return {@code true} if a class of another package can reach it, public or protected, {@code false} otherwise
     */
    public boolean isVisible() {
        return (this.flags & (ClassFile.ACC_PUBLIC | ClassFile.ACC_PROTECTED)) != 0;
    }

    /**
     * @return {@code true} if a class can override it: an instance method that is neither private nor a constructor, {@code false} otherwise
     */
    public boolean isOverridable() {
        return this.isMethod() && (this.flags & (ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC)) == 0 && !this.name.startsWith("<");
    }

    /**
     * @return {@code true} if the compiler generated it, such as a bridge to a covariant override, {@code false} otherwise
     */
    public boolean isSynthetic() {
        return (this.flags & ClassFile.ACC_SYNTHETIC) != 0;
    }

    /**
     * @return {@code true} if the method has no code of its own, {@code false} otherwise
     */
    public boolean isAbstract() {
        return (this.flags & ClassFile.ACC_ABSTRACT) != 0;
    }

    /**
     * @return the generic signature, or {@code null} if it says no more than the descriptor
     */
    public @Nullable String findSignature() {
        return this.signature;
    }

    /**
     * @return the mark on the member itself, or {@code null} if it has none
     */
    public @Nullable AccessMark findMark() {
        return this.mark;
    }

    /**
     * Describes the member as in Java source, with simple type names.
     *
     * @return the text, such as {@code readString(Path)} or {@code separator}
     */
    public @NotNull String describe() {
        if (!this.isMethod()) {
            return this.name;
        }

        StringJoiner parameters = new StringJoiner(", ", this.name + "(", ")");

        for (ClassDesc parameter : MethodTypeDesc.ofDescriptor(this.descriptor).parameterArray()) {
            parameters.add(parameter.displayName());
        }

        return parameters.toString();
    }
}
