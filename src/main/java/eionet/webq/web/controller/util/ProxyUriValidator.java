package eionet.webq.web.controller.util;

import eionet.webq.dao.orm.KnownHost;
import eionet.webq.dao.orm.UserFile;
import eionet.webq.service.KnownHostsService;
import eionet.webq.service.UriMatcher;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Allow-list for the URIs the WebQ proxy endpoints are permitted to query.
 * <p>
 * A URI is accepted only if it is an absolute http(s) URI without user-info and it points to one of:
 * <ul>
 * <li>a host configured in the {@code proxy.allowed.hosts} property (comma separated; entries are {@code host},
 * {@code host:port} or {@code *.domain}; without a port only the default port of the scheme is allowed),</li>
 * <li>a configured known host (see Known hosts administration page),</li>
 * <li>the CDR/BDR envelope of the user file the request is made for.</li>
 * </ul>
 * Everything else (other hosts, internal addresses, other schemes, relative URIs) is rejected.
 */
@Component
public class ProxyUriValidator {

    @Value("${proxy.allowed.hosts:}")
    private String allowedHosts = "";

    @Autowired
    private KnownHostsService knownHostsService;

    /**
     * Default constructor used by Spring.
     */
    public ProxyUriValidator() {
    }

    /**
     * Constructor for programmatic/test use.
     *
     * @param allowedHosts      comma separated allow-list, see class description
     * @param knownHostsService known hosts service
     */
    public ProxyUriValidator(String allowedHosts, KnownHostsService knownHostsService) {
        this.allowedHosts = allowedHosts;
        this.knownHostsService = knownHostsService;
    }

    /**
     * Validates the requested URI and returns the parsed URI to be used for the outgoing request.
     * The returned object is the one that must be requested, so what was validated is exactly what is fetched.
     *
     * @param uri  requested URI
     * @param file user file the request is made for (may be null), its envelope is implicitly allowed
     * @return parsed, validated URI
     * @throws ProxyForbiddenException if the URI is malformed or not allowed
     */
    public URI validate(String uri, UserFile file) {
        if (StringUtils.isBlank(uri)) {
            throw new ProxyForbiddenException();
        }
        URI target;
        try {
            target = new URI(uri.trim());
        } catch (URISyntaxException e) {
            throw new ProxyForbiddenException();
        }
        if (!isAllowed(target, file)) {
            throw new ProxyForbiddenException();
        }
        return target;
    }

    /**
     * Checks if the URI is allowed.
     *
     * @param target parsed URI
     * @param file   user file the request is made for (may be null)
     * @return true if the URI may be queried through the proxy
     */
    public boolean isAllowed(URI target, UserFile file) {
        if (target == null || !target.isAbsolute() || target.getHost() == null || target.getUserInfo() != null) {
            return false;
        }
        String scheme = target.getScheme().toLowerCase(Locale.ROOT);
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            return false;
        }
        String host = target.getHost().toLowerCase(Locale.ROOT);
        int port = UriMatcher.effectivePort(target);

        for (String entry : configuredEntries()) {
            if (matchesConfiguredEntry(entry, host, port, scheme)) {
                return true;
            }
        }
        String uri = target.toString();
        if (file != null && UriMatcher.isUnder(uri, file.getEnvelope())) {
            return true;
        }
        for (KnownHost knownHost : knownHostsService.findAll()) {
            if (UriMatcher.isUnder(uri, knownHost.getHostURL())) {
                return true;
            }
        }
        return false;
    }

    private List<String> configuredEntries() {
        List<String> entries = new ArrayList<String>();
        for (String entry : StringUtils.split(StringUtils.defaultString(allowedHosts), ',')) {
            String trimmed = entry.trim().toLowerCase(Locale.ROOT);
            if (!trimmed.isEmpty()) {
                entries.add(trimmed);
            }
        }
        return entries;
    }

    private boolean matchesConfiguredEntry(String entry, String host, int port, String scheme) {
        String entryHost = entry;
        int entryPort = "https".equals(scheme) ? 443 : 80;
        int colon = entry.lastIndexOf(':');
        if (colon > 0) {
            entryHost = entry.substring(0, colon);
            try {
                entryPort = Integer.parseInt(entry.substring(colon + 1));
            } catch (NumberFormatException e) {
                return false;
            }
        }
        if (entryPort != port) {
            return false;
        }
        if (entryHost.startsWith("*.")) {
            // wildcard matches sub-domains only, never the bare domain and never a different domain with the same suffix
            return host.endsWith(entryHost.substring(1)) && host.length() > entryHost.length() - 1;
        }
        return entryHost.equals(host);
    }
}
