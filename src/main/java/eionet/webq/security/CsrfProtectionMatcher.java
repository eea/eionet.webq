package eionet.webq.security;

import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.stereotype.Component;

import javax.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Tells Spring Security which requests must carry a valid CSRF token (referenced by security:csrf in security-context.xml).
 * <p>
 * A token is required for every state changing request (anything but GET, HEAD, TRACE, OPTIONS) to the parts of the
 * application that need a role: user management, known hosts, projects, merge modules and webform test runs. A page on
 * another site cannot read the token, so it cannot make the browser of a logged in administrator or developer change
 * anything there. The handlers that change data in these parts accept POST only, so a plain link (GET) cannot do it either.
 * <p>
 * The public endpoints are left out on purpose. They are called by clients that cannot send a token: webforms
 * (saveXml, restProxy...), CDR, XML-RPC clients and the CAS server (single logout callback). They need no role and work
 * on the caller's own session files.
 * <p>
 * Keep {@link #PROTECTED_PATHS} in line with the role protected security:intercept-url patterns in security-context.xml.
 */
@Component("csrfProtectionMatcher")
public class CsrfProtectionMatcher implements RequestMatcher {

    /**
     * Ant patterns of the role protected parts of the application.
     */
    static final List<String> PROTECTED_PATHS =
            List.of("/users/**", "/known_hosts/**", "/projects/**", "/merge/**", "/webform/test/**");

    /**
     * Methods that must not change state, no token needed.
     */
    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "TRACE", "OPTIONS");

    private final RequestMatcher protectedPaths = new OrRequestMatcher(
            PROTECTED_PATHS.stream().map(AntPathRequestMatcher::new).collect(Collectors.toList()));

    @Override
    public boolean matches(HttpServletRequest request) {
        return !SAFE_METHODS.contains(request.getMethod()) && protectedPaths.matches(request);
    }
}
