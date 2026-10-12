package dev.gtnh.portprobe.api.web;

/** Stable HTTP error from a common service or device provider. */
public final class WebFailure extends IllegalArgumentException {

    public final int status;

    public WebFailure(int status, String code) {
        super(code);
        this.status = status;
    }
}
