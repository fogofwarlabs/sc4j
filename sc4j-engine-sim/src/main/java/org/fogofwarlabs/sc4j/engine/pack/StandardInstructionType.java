package org.fogofwarlabs.sc4j.engine.pack;

import org.fogofwarlabs.sc4j.engine.animation.AnimationInstruction;
import org.fogofwarlabs.sc4j.engine.animation.instruction.*;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Reads the engine instructions of the pack animations; the package description lists their JSON form.
 */
enum StandardInstructionType implements PackInstructionType {
    /**
     * {@code {"frame": n}}: {@link ShowFrame} of frame number {@code n}, below the sheet's frame limit.
     */
    FRAME("frame") {
        /**
         * Creates the instruction of one instruction object.
         *
         * @param reader the instruction object, its keyword value, arguments and the names the pack resolves
         * @return the created instruction
         * @throws IOException if the object is not a valid instruction of this type
         */
        @Override
        public @NotNull AnimationInstruction read(@NotNull PackInstructionReader reader) throws IOException {
            int frame = reader.getIntValue();

            if (frame < 0 || frame >= reader.getFrameLimit()) {
                throw reader.createException("frame {0} is outside the sheet's 0..{1}", frame, reader.getFrameLimit() - 1);
            }

            return new ShowFrame(frame);
        }
    },
    /**
     * {@code {"wait": t}}: {@link Wait} of {@code t} ticks.
     */
    WAIT("wait") {
        /**
         * Creates the instruction of one instruction object.
         *
         * @param reader the instruction object, its keyword value, arguments and the names the pack resolves
         * @return the created instruction
         * @throws IOException if the object is not a valid instruction of this type
         */
        @Override
        public @NotNull AnimationInstruction read(@NotNull PackInstructionReader reader) throws IOException {
            int ticks = reader.getIntValue();

            if (ticks < 1) {
                throw reader.createException("a wait lasts at least 1 tick: {0}", ticks);
            }

            return new Wait(ticks);
        }
    },
    /**
     * {@code {"waitRandom": [a, b]}}: {@link WaitRandom} of {@code a} up to {@code b} ticks.
     */
    WAIT_RANDOM("waitRandom") {
        /**
         * Creates the instruction of one instruction object.
         *
         * @param reader the instruction object, its keyword value, arguments and the names the pack resolves
         * @return the created instruction
         * @throws IOException if the object is not a valid instruction of this type
         */
        @Override
        public @NotNull AnimationInstruction read(@NotNull PackInstructionReader reader) throws IOException {
            int[] range = reader.getIntValues(RANGE_LENGTH);

            if (range[0] < 1 || range[1] < range[0]) {
                throw reader.createException("a random wait lasts 1 tick or more, minimum first: {0}..{1}", range[0], range[1]);
            }

            return new WaitRandom(range[0], range[1]);
        }
    },
    /**
     * {@code {"jump": label}}: {@link Jump} to a label of the program.
     */
    JUMP("jump") {
        /**
         * Creates the instruction of one instruction object.
         *
         * @param reader the instruction object, its keyword value, arguments and the names the pack resolves
         * @return the created instruction
         * @throws IOException if the object is not a valid instruction of this type
         */
        @Override
        public @NotNull AnimationInstruction read(@NotNull PackInstructionReader reader) throws IOException {
            return new Jump(reader.resolveLabel(reader.getTextValue()));
        }
    },
    /**
     * {@code {"randomJump": label, "chance": c}}: {@link RandomJump} to a label with a chance of {@code c} in {@value RandomJump#CHANCE_RANGE}.
     */
    RANDOM_JUMP("randomJump") {
        /**
         * Creates the instruction of one instruction object.
         *
         * @param reader the instruction object, its keyword value, arguments and the names the pack resolves
         * @return the created instruction
         * @throws IOException if the object is not a valid instruction of this type
         */
        @Override
        public @NotNull AnimationInstruction read(@NotNull PackInstructionReader reader) throws IOException {
            int target = reader.resolveLabel(reader.getTextValue());
            int chance = reader.getInt(CHANCE_FIELD);

            if (chance < 0 || chance > RandomJump.CHANCE_RANGE) {
                throw reader.createException("the chance must be 0..{0}: {1}", RandomJump.CHANCE_RANGE, chance);
            }

            return new RandomJump(chance, target);
        }
    },
    /**
     * {@code {"call": label}}: {@link Call} of the block at a label.
     */
    CALL("call") {
        /**
         * Creates the instruction of one instruction object.
         *
         * @param reader the instruction object, its keyword value, arguments and the names the pack resolves
         * @return the created instruction
         * @throws IOException if the object is not a valid instruction of this type
         */
        @Override
        public @NotNull AnimationInstruction read(@NotNull PackInstructionReader reader) throws IOException {
            return new Call(reader.resolveLabel(reader.getTextValue()));
        }
    },
    /**
     * {@code {"return": true}}: {@link Return}.
     */
    RETURN("return") {
        /**
         * Creates the instruction of one instruction object.
         *
         * @param reader the instruction object, its keyword value, arguments and the names the pack resolves
         * @return the created instruction
         * @throws IOException if the object is not a valid instruction of this type
         */
        @Override
        public @NotNull AnimationInstruction read(@NotNull PackInstructionReader reader) throws IOException {
            reader.requireTrueValue();

            return Return.INSTANCE;
        }
    },
    /**
     * {@code {"end": true}}: {@link End}.
     */
    END("end") {
        /**
         * Creates the instruction of one instruction object.
         *
         * @param reader the instruction object, its keyword value, arguments and the names the pack resolves
         * @return the created instruction
         * @throws IOException if the object is not a valid instruction of this type
         */
        @Override
        public @NotNull AnimationInstruction read(@NotNull PackInstructionReader reader) throws IOException {
            reader.requireTrueValue();

            return End.INSTANCE;
        }
    },
    /**
     * {@code {"sound": id}}: {@link PlaySound} of a sound type by content id.
     */
    SOUND("sound") {
        /**
         * Creates the instruction of one instruction object.
         *
         * @param reader the instruction object, its keyword value, arguments and the names the pack resolves
         * @return the created instruction
         * @throws IOException if the object is not a valid instruction of this type
         */
        @Override
        public @NotNull AnimationInstruction read(@NotNull PackInstructionReader reader) throws IOException {
            return new PlaySound(reader.resolveSound(reader.getTextValue()));
        }
    },
    /**
     * {@code {"attack": mount}}: {@link FireWeapon} of the weapon mount of an index among the unit's mounts.
     */
    ATTACK("attack") {
        /**
         * Creates the instruction of one instruction object.
         *
         * @param reader the instruction object, its keyword value, arguments and the names the pack resolves
         * @return the created instruction
         * @throws IOException if the object is not a valid instruction of this type
         */
        @Override
        public @NotNull AnimationInstruction read(@NotNull PackInstructionReader reader) throws IOException {
            int mountIndex = reader.getIntValue();

            if (mountIndex < 0) {
                throw reader.createException("the weapon mount index must not be negative: {0}", mountIndex);
            }

            return new FireWeapon(mountIndex);
        }
    },
    /**
     * {@code {"move": d}}: {@link Move} of {@code d} world units.
     */
    MOVE("move") {
        /**
         * Creates the instruction of one instruction object.
         *
         * @param reader the instruction object, its keyword value, arguments and the names the pack resolves
         * @return the created instruction
         * @throws IOException if the object is not a valid instruction of this type
         */
        @Override
        public @NotNull AnimationInstruction read(@NotNull PackInstructionReader reader) throws IOException {
            return new Move(reader.getIntValue());
        }
    };

    /**
     * The number of values of a range, minimum and maximum.
     */
    private static final int RANGE_LENGTH = 2;
    /**
     * The field of the chance of a random jump.
     */
    private static final @NotNull String CHANCE_FIELD = "chance";

    private final @NotNull String keyword;

    StandardInstructionType(@NotNull String keyword) {
        this.keyword = keyword;
    }

    /**
     * @return the keyword, unique among the types of a pack
     */
    @Override
    public @NotNull String getKeyword() {
        return this.keyword;
    }
}
