package eionet.webq.web.controller.util;

import org.springframework.http.client.SimpleClientHttpRequestFactory;

import java.io.IOException;
import java.net.HttpURLConnection;

/**
 * Request factory that never follows HTTP redirects automatically.
 * <p>
 * The proxy validates every URI against an allow-list; if the HTTP client followed redirects on its own, an allowed host
 * answering with a redirect (e.g. an open redirect) would let a request escape the allow-list. Redirects are handled by the
 * caller, which validates each hop.
 */
public class NoRedirectClientHttpRequestFactory extends SimpleClientHttpRequestFactory {

    @Override
    protected void prepareConnection(HttpURLConnection connection, String httpMethod) throws IOException {
        super.prepareConnection(connection, httpMethod);
        connection.setInstanceFollowRedirects(false);
    }
}
