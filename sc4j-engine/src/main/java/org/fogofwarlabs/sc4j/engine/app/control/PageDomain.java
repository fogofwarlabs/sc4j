package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspector;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorDomain;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorParameterException;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorRequest;
import org.jetbrains.annotations.NotNull;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Handles the domain {@code Page}: {@code Page.captureScreenshot} returns a picture of the client, and the event {@code Page.screenshotTaken}
 * sends a picture that script code captured.
 */
final class PageDomain implements ScriptInspectorDomain {
    private static final @NotNull String NAME = "Page";
    private static final @NotNull String PICTURE_FORMAT = "png";

    private static void refuseParameter(@NotNull ScriptInspectorRequest request, @NotNull String name) {
        if (request.getParameters().get(name) != null) {
            throw new ScriptInspectorParameterException(name, "absent");
        }
    }


    private final @NotNull ScriptInspector inspector;

    private final @NotNull ControlOperations operations;
    private final @NotNull ControlledGame game;
    private final @NotNull FramePictures pictures;

    /**
     * Creates a {@link PageDomain} instance.
     *
     * @param inspector  the inspector of the requests
     * @param operations the operations of the client
     * @param game       the game operations
     * @param pictures   the pictures of the client
     */
    PageDomain(@NotNull ScriptInspector inspector, @NotNull ControlOperations operations, @NotNull ControlledGame game,
               @NotNull FramePictures pictures) {
        this.inspector = inspector;

        this.operations = operations;
        this.game       = game;
        this.pictures   = pictures;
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
        if (request.getMethod().equals("captureScreenshot")) {
            this.captureScreenshot(request);
        } else {
            request.failUnknownMethod();
        }
    }

    /**
     * Creates the operation that captures a picture and sends it to the connections that have the domain enabled, as the event
     * {@code Page.screenshotTaken}.
     *
     * @param reply the reply that receives the values {@code width}, {@code height} and {@code tick}
     * @param name  the name of the picture in the event
     * @return the created {@link ControlOperation} instance
     */
    @NotNull ControlOperation createNamedPicture(@NotNull ControlReply reply, @NotNull String name) {
        return new ControlPicture(this.game, this.pictures, reply, picture -> {
            Map<String, Object> parameters = new LinkedHashMap<>();
            Map<String, Object> result = new LinkedHashMap<>(picture);

            parameters.put("name", name);
            parameters.putAll(picture);
            result.remove("data");

            this.inspector.sendEvent(this, "screenshotTaken", parameters);

            return result;
        });
    }

    private void captureScreenshot(@NotNull ScriptInspectorRequest request) {
        String format = request.findText("format");

        if (format != null && !format.equals(PICTURE_FORMAT)) {
            throw new ScriptInspectorParameterException("format", "'" + PICTURE_FORMAT + "'");
        }

        refuseParameter(request, "clip");
        refuseParameter(request, "quality");

        this.operations.start(new ControlPicture(this.game, this.pictures, new RequestReply(this.inspector, request), picture -> picture));
    }
}
