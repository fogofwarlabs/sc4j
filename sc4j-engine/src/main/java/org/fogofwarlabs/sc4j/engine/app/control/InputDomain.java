package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspector;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorDomain;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorParameterException;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorRequest;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Handles the domain {@code Input}, which passes mouse and key events to the client ({@link ControlInput}), with the method and parameter names
 * of the Chrome DevTools Protocol. Positions are framebuffer pixels.
 */
final class InputDomain implements ScriptInspectorDomain {
    private static final @NotNull String NAME = "Input";

    private static final int ALT_BIT = 1;
    private static final int CONTROL_BIT = 2;
    private static final int META_BIT = 4;
    private static final int SHIFT_BIT = 8;

    /**
     * Maps the modifiers of the protocol to the modifier mask of the engine.
     */
    private static int readModifiers(@NotNull ScriptInspectorRequest request) {
        int bits = request.getInt("modifiers", 0);
        int modifiers = 0;

        if ((bits & ALT_BIT) != 0) {
            modifiers |= KeyModifier.ALT.getMask();
        }

        if ((bits & CONTROL_BIT) != 0) {
            modifiers |= KeyModifier.CONTROL.getMask();
        }

        if ((bits & META_BIT) != 0) {
            modifiers |= KeyModifier.SUPER.getMask();
        }

        if ((bits & SHIFT_BIT) != 0) {
            modifiers |= KeyModifier.SHIFT.getMask();
        }

        return modifiers;
    }

    private static float readPosition(@NotNull ScriptInspectorRequest request, @NotNull String name) {
        return (float) request.getDouble(name);
    }

    private static @NotNull PointerButton readButton(@NotNull ScriptInspectorRequest request) {
        String name = request.findText("button");
        PointerButton button = name != null ? ControlInput.findButton(name) : null;

        if (button == null) {
            throw new ScriptInspectorParameterException("button", "'left', 'middle', 'right', 'back' or 'forward'");
        }

        return button;
    }

    /**
     * Reads the key of a request from the parameter {@code code}, or from {@code key} if {@code code} is absent or names no key.
     */
    private static @NotNull Key readKey(@NotNull ScriptInspectorRequest request) {
        String code = request.findText("code");
        String name = request.findText("key");
        Key key = code != null ? ControlInput.findKey(code) : null;

        if (key == null && name != null) {
            key = ControlInput.findKey(name);
        }

        if (key == null) {
            throw new ScriptInspectorParameterException("code", "the code of a key, such as 'KeyQ', if 'key' is not the name of a key");
        }

        return key;
    }


    private final @NotNull ScriptInspector inspector;
    private final @NotNull ControlOperations operations;
    private final @NotNull ControlInput input;

    /**
     * Creates an {@link InputDomain} instance.
     *
     * @param inspector  the inspector of the requests
     * @param operations the operations of the client
     * @param input      the input operations
     */
    InputDomain(@NotNull ScriptInspector inspector, @NotNull ControlOperations operations, @NotNull ControlInput input) {
        this.inspector  = inspector;
        this.operations = operations;
        this.input      = input;
    }

    /**
     * @return the name of the domain, the text before the dot of its methods and events
     */
    @Override
    public @NotNull String getName() {
        return NAME;
    }


    /**
     * Handles a request on the thread that calls {@link ScriptInspector#runRequests()}, never within a pause of the debugger. The requests of
     * a connection are handled in the order in which they were sent. The request may be answered later and from any thread.
     * A {@link RuntimeException} other than {@link ScriptInspectorParameterException} is logged and answered with an error that has its message.
     *
     * @param request the request
     * @throws ScriptInspectorParameterException if a parameter of the request is missing or has a wrong type or value
     */
    @Override
    public void handleRequest(@NotNull ScriptInspectorRequest request) {
        switch (request.getMethod()) {
            case "dispatchMouseEvent" -> this.start(request, this.readMouseEvent(request));
            case "dispatchKeyEvent" -> this.start(request, this.readKeyEvent(request));
            case "insertText" -> {
                String text = request.getText("text");

                this.start(request, () -> this.input.typeText(text));
            }
            default -> request.failUnknownMethod();
        }
    }

    private void start(@NotNull ScriptInspectorRequest request, @NotNull Runnable action) {
        this.operations.start(ControlAction.of(new RequestReply(this.inspector, request), action));
    }

    private @NotNull Runnable readMouseEvent(@NotNull ScriptInspectorRequest request) {
        String type = request.getText("type");
        float x = readPosition(request, "x");
        float y = readPosition(request, "y");
        int modifiers = readModifiers(request);

        return switch (type) {
            case "mousePressed" -> {
                PointerButton button = readButton(request);

                yield () -> this.input.pressButton(x, y, button, modifiers);
            }
            case "mouseReleased" -> {
                PointerButton button = readButton(request);

                yield () -> this.input.releaseButton(x, y, button, modifiers);
            }
            case "mouseMoved" -> () -> this.input.movePointer(x, y);
            case "mouseWheel" -> {
                double deltaX = request.getDouble("deltaX", 0);
                double deltaY = request.getDouble("deltaY", 0);

                yield () -> this.input.scroll(x, y, deltaX, deltaY);
            }
            default -> throw new ScriptInspectorParameterException("type", "'mousePressed', 'mouseReleased', 'mouseMoved' or 'mouseWheel'");
        };
    }

    private @NotNull Runnable readKeyEvent(@NotNull ScriptInspectorRequest request) {
        String type = request.getText("type");

        return switch (type) {
            case "keyDown", "rawKeyDown" -> this.readKeyPress(request, type.equals("keyDown") ? request.findText("text") : null);
            case "keyUp" -> {
                Key key = readKey(request);
                int modifiers = readModifiers(request);

                yield () -> this.input.releaseKey(key, modifiers);
            }
            case "char" -> {
                String text = request.getText("text");

                yield () -> this.input.typeText(text);
            }
            default -> throw new ScriptInspectorParameterException("type", "'keyDown', 'rawKeyDown', 'keyUp' or 'char'");
        };
    }

    private @NotNull Runnable readKeyPress(@NotNull ScriptInspectorRequest request, @Nullable String text) {
        Key key = readKey(request);
        int modifiers = readModifiers(request);
        boolean repeated = request.getBoolean("autoRepeat", false);

        return () -> {
            if (repeated) {
                this.input.repeatKey(key, modifiers);
            } else {
                this.input.pressKey(key, modifiers);
            }

            if (text != null) {
                this.input.typeText(text);
            }
        };
    }
}
