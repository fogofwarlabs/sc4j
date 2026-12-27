package org.fogofwarlabs.sc4j.engine.client.render.upload;

/**
 * Orders the uploads of an {@link UploadService}: needed uploads are prepared and committed before preloads, each kind in the order it was
 * submitted.
 */
public enum UploadPriority {
    /**
     * A drawing waits for the upload.
     */
    NEEDED,
    /**
     * The upload is loaded ahead of its use.
     */
    PRELOAD
}
