package eionet.webq.web.controller.util;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Thrown when the proxy is asked to fetch or send data to a URI that is not on the allow-list.
 * The message is intentionally generic and never echoes the requested URI.
 */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class ProxyForbiddenException extends RuntimeException {

    /**
     * Creates the exception with a fixed, non-reflective message.
     */
    public ProxyForbiddenException() {
        super("The requested resource is not allowed to be accessed through the proxy.");
    }
}
