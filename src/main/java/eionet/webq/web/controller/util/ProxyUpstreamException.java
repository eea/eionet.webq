package eionet.webq.web.controller.util;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Thrown when the remote host answered the proxy with something that cannot be passed on safely, e.g. a redirect without
 * location, too many redirects, or a redirect for a request that does not support following redirects.
 */
@ResponseStatus(HttpStatus.BAD_GATEWAY)
public class ProxyUpstreamException extends RuntimeException {

    /**
     * Creates the exception with a fixed, non-reflective message.
     */
    public ProxyUpstreamException() {
        super("The remote host returned a response that cannot be proxied.");
    }
}
