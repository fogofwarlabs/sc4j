package org.fogofwarlabs.sc4j.engine.pack;

import org.fogofwarlabs.sc4j.engine.animation.AnimationInstruction;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Reads one kind of instruction of the JSON animations of an engine standard data pack, named by its keyword, such as {@code "wait"} in
 * {@code {"wait": 4}}. A mod adds types for its own instructions when it reads the content of a pack
 * ({@link PackContentReader#read(org.fogofwarlabs.sc4j.engine.resource.pack.PackAssets, org.fogofwarlabs.sc4j.engine.content.registry.ContentSchema,
 * java.util.List)}).
 */
public interface PackInstructionType {
    /**
     * @return the keyword, unique among the types of a pack
     */
    @NotNull String getKeyword();

    /**
     * Creates the instruction of one instruction object.
     *
     * @param reader the reader of the instruction object
     * @return the created instruction
     * @throws IOException if the object is not a valid instruction of this type
     */
    @NotNull AnimationInstruction read(@NotNull PackInstructionReader reader) throws IOException;
}
