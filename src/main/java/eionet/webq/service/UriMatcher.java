package eionet.webq.service;

import org.apache.commons.lang3.StringUtils;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

/**
 * Strict URI comparison helpers. They compare parsed URI components (scheme, host, port, path segments) instead of raw
 * string prefixes, so that URIs such as {@code https://cdr.example.org@evil.com/} or {@code https://cdr.example.org.evil.com/}
 * are never considered to be "under" {@code https://cdr.example.org}.
 * <p>
 * Use it whenever a decision (sending credentials, allowing a request) depends on where a URI points to.
 */
public final class UriMatcher {

    private UriMatcher() {
    }

    /**
     * Checks that {@code uri} points to the same origin (scheme, host, port) as {@code base} and that its path is equal to
     * or below the path of {@code base} (compared on path segment boundaries).
     *
     * @param uri  candidate URI
     * @param base base URI, e.g. a known host URL or a CDR envelope URL
     * @return true if uri is located under base, false otherwise (also for any malformed input)
     */
    public static boolean isUnder(String uri, String base) {
        if (StringUtils.isBlank(uri) || StringUtils.isBlank(base)) {
            return false;
        }
        try {
            URI candidate = new URI(uri.trim());
            URI baseUri = new URI(base.trim());
            if (!isHttp(candidate) || !isHttp(baseUri) || candidate.getUserInfo() != null) {
                return false;
            }
            if (!candidate.getScheme().equalsIgnoreCase(baseUri.getScheme())
                    || !candidate.getHost().equalsIgnoreCase(baseUri.getHost())
                    || effectivePort(candidate) != effectivePort(baseUri)) {
                return false;
            }
            return isPathUnder(candidate, baseUri);
        } catch (URISyntaxException e) {
            return false;
        }
    }

    /**
     * Extracts the lower-cased host name of an http(s) URL.
     *
     * @param url url
     * @return host or null if the url is not a valid absolute http(s) URL
     */
    public static String hostOf(String url) {
        if (StringUtils.isBlank(url)) {
            return null;
        }
        try {
            URI uri = new URI(url.trim());
            return isHttp(uri) ? uri.getHost().toLowerCase(Locale.ROOT) : null;
        } catch (URISyntaxException e) {
            return null;
        }
    }

    /**
     * Returns the port of the URI, or the default port of its scheme when none is specified.
     *
     * @param uri http or https URI
     * @return effective port
     */
    public static int effectivePort(URI uri) {
        if (uri.getPort() != -1) {
            return uri.getPort();
        }
        return "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80;
    }

    private static boolean isHttp(URI uri) {
        return uri.isAbsolute() && uri.getHost() != null
                && ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()));
    }

    private static boolean isPathUnder(URI candidate, URI base) {
        String candidatePath = candidate.normalize().getRawPath();
        String basePath = base.normalize().getRawPath();
        if (candidatePath == null) {
            candidatePath = "";
        }
        if (basePath == null) {
            basePath = "";
        }
        // Encoded dots, slashes and backslashes could be used to climb out of the base path once decoded by the remote server.
        String lower = candidatePath.toLowerCase(Locale.ROOT);
        if (lower.contains("%2e") || lower.contains("%2f") || lower.contains("%5c") || candidatePath.contains("\\")) {
            return false;
        }
        if (basePath.isEmpty() || "/".equals(basePath)) {
            return true;
        }
        String prefix = basePath.endsWith("/") ? basePath : basePath + "/";
        return candidatePath.equals(basePath) || candidatePath.startsWith(prefix);
    }
}
