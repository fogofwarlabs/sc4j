package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.script.ScriptCall;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.ScriptNamespace;
import org.fogofwarlabs.sc4j.engine.script.console.ScriptConsoleApi;
import org.fogofwarlabs.sc4j.engine.script.console.ScriptConsoleCall;
import org.fogofwarlabs.sc4j.engine.script.console.ScriptConsoleCondition;
import org.fogofwarlabs.sc4j.engine.script.console.ScriptConsoleDefinition;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspector;
import org.fogofwarlabs.sc4j.engine.session.SimulationAdvance;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.function.Supplier;

/**
 * Defines the namespace {@code control} of the script code, declared in {@code control.d.ts}. The functions that return a promise add
 * {@link ControlOperation} instances to the {@link ControlOperations} of the client; the other functions read the state of the game. The prelude
 * {@code control.js} replaces the functions with optional arguments.
 */
final class ControlScript implements ScriptConsoleApi {
    private static final @NotNull String PRELUDE_NAME = "control.js";

    /**
     * Creates the operation of a call from its arguments.
     */
    @FunctionalInterface
    private interface OperationFactory {
        /**
         * Reads the arguments and creates the operation.
         *
         * @param call  the call
         * @param reply the reply that receives the result
         * @return the created {@link ControlOperation} instance
         * @throws ScriptException if an argument is invalid
         */
        @NotNull ControlOperation create(@NotNull ScriptConsoleCall call, @NotNull ControlReply reply) throws ScriptException;
    }

    /**
     * Reads the arguments of an input event.
     */
    @FunctionalInterface
    private interface InputReader {
        /**
         * Reads the arguments and returns the action that passes the event to the client.
         *
         * @param arguments the arguments
         * @return the action
         * @throws ScriptException if an argument is invalid
         */
        @NotNull Runnable read(@NotNull ScriptCall arguments) throws ScriptException;
    }

    private static int readTicks(@NotNull ScriptCall arguments, int index) throws ScriptException {
        int ticks = arguments.getInt(index);

        if (ticks < 1) {
            throw ScriptException.newRangeError("'ticks' must be 1 or more.");
        }

        return ticks;
    }

    private static double readNumber(@NotNull ScriptCall arguments, int index, @NotNull String name) throws ScriptException {
        double number = arguments.getDouble(index);

        if (!Double.isFinite(number)) {
            throw ScriptException.newRangeError("'{0}' must be a finite number.", name);
        }

        return number;
    }

    private static @NotNull Key readKey(@NotNull ScriptCall arguments, int index) throws ScriptException {
        String name = arguments.getString(index);
        Key key = ControlInput.findKey(name);

        if (key == null) {
            throw ScriptException.newRangeError("Unknown key: {0}", name);
        }

        return key;
    }

    private static @NotNull PointerButton readButton(@NotNull ScriptCall arguments, int index) throws ScriptException {
        String name = arguments.getString(index);
        PointerButton button = ControlInput.findButton(name);

        if (button == null) {
            throw ScriptException.newRangeError("Unknown button: {0}", name);
        }

        return button;
    }

    private static int readModifiers(@NotNull ScriptCall arguments, int index) throws ScriptException {
        if (!(arguments.findPlainValue(index) instanceof List<?> names)) {
            throw ScriptException.newTypeError("'modifiers' must be an array.");
        }

        int modifiers = 0;

        for (Object name : names) {
            KeyModifier modifier = ControlInput.findModifier(String.valueOf(name));

            if (modifier == null) {
                throw ScriptException.newRangeError("Unknown modifier: {0}", name);
            }

            modifiers |= modifier.getMask();
        }

        return modifiers;
    }

    /**
     * Computes a state hash of the shown game. Without a shown game the script code receives an error.
     */
    private static @NotNull String computeStateHash(@NotNull Supplier<@NotNull String> hash) throws ScriptException {
        try {
            return hash.get();
        } catch (IllegalStateException exception) {
            throw new ScriptException(String.valueOf(exception.getMessage()));
        }
    }


    private final @NotNull ScriptInspector inspector;
    private final @NotNull PageDomain page;

    private final @NotNull ControlOperations operations;
    private final @NotNull ControlledGame game;
    private final @NotNull ControlInput input;

    /**
     * Creates a {@link ControlScript} instance.
     *
     * @param inspector  the inspector whose connections run the script code
     * @param page       the domain that sends the pictures
     * @param operations the operations of the client
     * @param game       the game operations
     * @param input      the input operations
     */
    ControlScript(@NotNull ScriptInspector inspector, @NotNull PageDomain page,
                  @NotNull ControlOperations operations, @NotNull ControlledGame game, @NotNull ControlInput input) {
        this.inspector = inspector;
        this.page      = page;

        this.operations = operations;
        this.game       = game;
        this.input      = input;
    }


    /**
     * Adds the namespaces, functions and preludes of the API to the definition of a console.
     *
     * @param definition the definition of the console
     */
    @Override
    public void define(@NotNull ScriptConsoleDefinition definition) {
        ScriptNamespace control = definition.createNamespace("control");

        control.defineFunction("getState", 0, arguments -> this.game.describeState())
               .defineFunction("getTick", 0, arguments -> this.game.getTick())
               .defineFunction("getStateHash", 0, arguments -> computeStateHash(this.game::computeStateHash))
               .defineFunction("getSharedStateHash", 0, arguments -> computeStateHash(this.game::computeSharedStateHash));

        this.defineOperation(definition, control, "hold", 0, (call, reply) -> this.game.createHold(reply));
        this.defineOperation(definition, control, "resume", 0, (call, reply) -> this.game.createResume(reply));
        this.defineOperation(definition, control, "advance", 4, this::createAdvance);
        this.defineOperation(definition, control, "saveState", 0, (call, reply) -> this.game.createStateSave(reply));
        this.defineOperation(definition, control, "loadState", 1,
                             (call, reply) -> this.game.createStateLoad(reply, call.getArguments().getInt(0)));
        this.defineOperation(definition, control, "freeState", 1,
                             (call, reply) -> this.game.createStateFree(reply, call.getArguments().getInt(0)));
        this.defineOperation(definition, control, "quit", 0, (call, reply) -> this.game.createQuit(reply));

        this.defineInput(definition, control, "movePointer", 2, this::readPointerMove);
        this.defineInput(definition, control, "pressButton", 4, this::readButtonPress);
        this.defineInput(definition, control, "releaseButton", 4, this::readButtonRelease);
        this.defineInput(definition, control, "scroll", 4, this::readScroll);
        this.defineInput(definition, control, "pressKey", 2, this::readKeyPress);
        this.defineInput(definition, control, "releaseKey", 2, this::readKeyRelease);
        this.defineInput(definition, control, "typeText", 1, this::readText);

        this.defineOperation(definition, control, "press", 3, this::createKeyPress);
        this.defineOperation(definition, control, "click", 5, this::createClick);

        this.defineOperation(definition, control, "screenshot", 1,
                             (call, reply) -> this.page.createNamedPicture(reply, call.getArguments().getString(0)));

        definition.addPrelude(PRELUDE_NAME, ControlScript.class, PRELUDE_NAME);
    }

    private void defineOperation(@NotNull ScriptConsoleDefinition definition, @NotNull ScriptNamespace namespace,
                                 @NotNull String name, int argumentCount, @NotNull OperationFactory factory) {
        definition.definePromiseFunction(namespace, name, argumentCount,
                                         (call, promise) -> this.operations.add(factory.create(call, new PromiseReply(this.inspector, promise))));
    }

    private void defineInput(@NotNull ScriptConsoleDefinition definition, @NotNull ScriptNamespace namespace,
                             @NotNull String name, int argumentCount, @NotNull InputReader reader) {
        this.defineOperation(definition, namespace, name, argumentCount, (call, reply) -> ControlAction.of(reply, reader.read(call.getArguments())));
    }

    /**
     * Creates an advance. The arguments are the ticks, the id of the condition or {@code null}, the time limit in milliseconds or {@code null} for
     * none, and the time limit of a tick in milliseconds, {@code 0} for none or {@code null} for the default.
     */
    private @NotNull ControlOperation createAdvance(@NotNull ScriptConsoleCall call, @NotNull ControlReply reply) throws ScriptException {
        ScriptCall arguments = call.getArguments();
        int ticks = readTicks(arguments, 0);
        double timeLimit = arguments.isNull(2) ? SimulationAdvance.NO_TIME_LIMIT : readNumber(arguments, 2, "timeLimit");
        double tickTimeLimit = arguments.isNull(3) ? SimulationAdvance.DEFAULT_TICK_TIME_LIMIT : readNumber(arguments, 3, "tickTimeLimit");
        ScriptConsoleCondition condition = call.findCondition(1);

        return new ControlAdvance(this.game, reply, ticks, condition, timeLimit, tickTimeLimit);
    }

    /**
     * Creates a key press with its release. The arguments are the key, the names of the modifiers and the ticks.
     */
    private @NotNull ControlOperation createKeyPress(@NotNull ScriptConsoleCall call, @NotNull ControlReply reply) throws ScriptException {
        ScriptCall arguments = call.getArguments();
        Key key = readKey(arguments, 0);
        int modifiers = readModifiers(arguments, 1);
        int ticks = readTicks(arguments, 2);

        return new ControlPress(this.game, reply, ticks, () -> this.input.typeKey(key, modifiers), () -> this.input.releaseHeldKey(key, modifiers));
    }

    /**
     * Creates a click. The arguments are the column and the row in framebuffer pixels, the name of the button, the names of the modifiers and the
     * ticks.
     */
    private @NotNull ControlOperation createClick(@NotNull ScriptConsoleCall call, @NotNull ControlReply reply) throws ScriptException {
        ScriptCall arguments = call.getArguments();
        PointerButton button = readButton(arguments, 2);
        int modifiers = readModifiers(arguments, 3);
        int ticks = readTicks(arguments, 4);

        return new ControlPress(this.game, reply, ticks, this.readButtonPress(arguments), () -> this.input.releaseHeldButton(button, modifiers));
    }

    private @NotNull Runnable readPointerMove(@NotNull ScriptCall arguments) throws ScriptException {
        float x = (float) readNumber(arguments, 0, "x");
        float y = (float) readNumber(arguments, 1, "y");

        return () -> this.input.movePointer(x, y);
    }

    private @NotNull Runnable readButtonPress(@NotNull ScriptCall arguments) throws ScriptException {
        float x = (float) readNumber(arguments, 0, "x");
        float y = (float) readNumber(arguments, 1, "y");
        PointerButton button = readButton(arguments, 2);
        int modifiers = readModifiers(arguments, 3);

        return () -> this.input.pressButton(x, y, button, modifiers);
    }

    private @NotNull Runnable readButtonRelease(@NotNull ScriptCall arguments) throws ScriptException {
        float x = (float) readNumber(arguments, 0, "x");
        float y = (float) readNumber(arguments, 1, "y");
        PointerButton button = readButton(arguments, 2);
        int modifiers = readModifiers(arguments, 3);

        return () -> this.input.releaseButton(x, y, button, modifiers);
    }

    private @NotNull Runnable readScroll(@NotNull ScriptCall arguments) throws ScriptException {
        float x = (float) readNumber(arguments, 0, "x");
        float y = (float) readNumber(arguments, 1, "y");
        double deltaX = readNumber(arguments, 2, "deltaX");
        double deltaY = readNumber(arguments, 3, "deltaY");

        return () -> this.input.scroll(x, y, deltaX, deltaY);
    }

    private @NotNull Runnable readKeyPress(@NotNull ScriptCall arguments) throws ScriptException {
        Key key = readKey(arguments, 0);
        int modifiers = readModifiers(arguments, 1);

        return () -> this.input.typeKey(key, modifiers);
    }

    private @NotNull Runnable readKeyRelease(@NotNull ScriptCall arguments) throws ScriptException {
        Key key = readKey(arguments, 0);
        int modifiers = readModifiers(arguments, 1);

        return () -> this.input.releaseKey(key, modifiers);
    }

    private @NotNull Runnable readText(@NotNull ScriptCall arguments) throws ScriptException {
        String text = arguments.getString(0);

        return () -> this.input.typeText(text);
    }
}
