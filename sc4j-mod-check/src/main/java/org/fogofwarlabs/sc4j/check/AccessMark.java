package org.fogofwarlabs.sc4j.check;

import org.fogofwarlabs.sc4j.base.permission.ClosedToMods;
import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.classfile.*;
import java.lang.classfile.attribute.RuntimeInvisibleAnnotationsAttribute;
import java.util.List;

/**
 * Holds a {@link ClosedToMods} or {@link OpenToMods} mark read from a class file.
 */
public final class AccessMark {
    private static final @NotNull String CLOSED_DESCRIPTOR = ClosedToMods.class.descriptorString();
    private static final @NotNull String OPEN_DESCRIPTOR = OpenToMods.class.descriptorString();

    /**
     * Finds the mark of an element.
     *
     * @param element the class, method or field
     * @return the mark, or {@code null} if the element has none
     */
    static @Nullable AccessMark find(@NotNull AttributedElement element) {
        List<Annotation> annotations = element.findAttribute(Attributes.runtimeInvisibleAnnotations())
                                              .map(RuntimeInvisibleAnnotationsAttribute::annotations).orElse(List.of());

        for (Annotation annotation : annotations) {
            String descriptor = annotation.className().stringValue();

            if (descriptor.equals(CLOSED_DESCRIPTOR) || descriptor.equals(OPEN_DESCRIPTOR)) {
                return new AccessMark(descriptor.equals(OPEN_DESCRIPTOR), readReason(annotation));
            }
        }

        return null;
    }

    private static @NotNull String readReason(@NotNull Annotation annotation) {
        for (AnnotationElement element : annotation.elements()) {
            if (element.value() instanceof AnnotationValue.OfString text) {
                return text.stringValue();
            }
        }

        return "";
    }


    private final boolean open;
    private final @NotNull String reason;

    private AccessMark(boolean open, @NotNull String reason) {
        this.open   = open;
        this.reason = reason;
    }

    /**
     * @return {@code true} for {@link OpenToMods}, {@code false} for {@link ClosedToMods}
     */
    public boolean isOpen() {
        return this.open;
    }

    /**
     * @return the text of the mark
     */
    public @NotNull String getReason() {
        return this.reason;
    }
}
