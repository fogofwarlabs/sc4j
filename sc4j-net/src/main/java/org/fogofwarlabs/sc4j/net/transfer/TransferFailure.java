package org.fogofwarlabs.sc4j.net.transfer;

/**
 * Lists why a download failed ({@link TransferState#FAILED}).
 */
public enum TransferFailure {
    /**
     * The peer offers no payload of the key, or serves no more downloads.
     */
    REFUSED,
    /**
     * The announced payload is larger than the sink takes ({@link TransferSink#getMaximumLength()}).
     */
    TOO_LARGE,
    /**
     * Nothing of the download arrived from the peer for the idle time.
     */
    TIMED_OUT,
    /**
     * The received bytes do not have the announced digest; the sink's bytes were dropped.
     */
    VERIFICATION_FAILED,
    /**
     * The sink could not be read or written.
     */
    STORAGE_FAILED,
    /**
     * The peer cancelled the upload, or withdrew the payload.
     */
    CANCELLED_BY_PEER,
    /**
     * The service was closed.
     */
    CLOSED
}
