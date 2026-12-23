package eionet.webq.service;

import com.sun.net.httpserver.HttpServer;
import eionet.webq.dao.orm.UserFile;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The user's CDR credentials (Authorization header) must only go to the CDR host. If the CDR host answers with a redirect to
 * another host, the credentials must not follow.
 */
public class CDREnvelopeRedirectCredentialsTest {

    private HttpServer cdr;
    private HttpServer other;
    private final AtomicReference<String> authorizationSeenByOtherHost = new AtomicReference<String>();
    private final AtomicReference<String> cookieSeenByOtherHost = new AtomicReference<String>();
    private final AtomicReference<String> authorizationSeenByCdr = new AtomicReference<String>();
    private final AtomicReference<String> cookieSeenByCdr = new AtomicReference<String>();
    private final AtomicReference<Boolean> otherHostWasReached = new AtomicReference<Boolean>(false);

    @Before
    public void startServers() throws Exception {
        other = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        other.createContext("/", exchange -> {
            otherHostWasReached.set(true);
            authorizationSeenByOtherHost.set(exchange.getRequestHeaders().getFirst("Authorization"));
            cookieSeenByOtherHost.set(exchange.getRequestHeaders().getFirst("Cookie"));
            byte[] body = "other".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        other.start();

        cdr = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        final int otherPort = other.getAddress().getPort();
        cdr.createContext("/", exchange -> {
            authorizationSeenByCdr.set(exchange.getRequestHeaders().getFirst("Authorization"));
            cookieSeenByCdr.set(exchange.getRequestHeaders().getFirst("Cookie"));
            // "open redirect" on the CDR host, pointing at a different host name
            exchange.getResponseHeaders().add("Location", "http://localhost:" + otherPort + "/stolen");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        cdr.start();
    }

    @After
    public void stopServers() {
        cdr.stop(0);
        other.stop(0);
    }

    private CDREnvelopeServiceImpl serviceWithRealClient() {
        CDREnvelopeServiceImpl service = new CDREnvelopeServiceImpl();
        // same client as the "defaultRestTemplate" bean in ws-context.xml
        ReflectionTestUtils.setField(service, "restOperations", new RestTemplate());
        ReflectionTestUtils.setField(service, "cookiesConverter",
                new eionet.webq.converter.CookiesToStringBidirectionalConverter());
        return service;
    }

    private UserFile fileForCdr() {
        UserFile file = new UserFile();
        file.setEnvelope("http://127.0.0.1:" + cdr.getAddress().getPort() + "/envelope");
        file.setAuthorized(true);
        file.setAuthorization("Basic c2VjcmV0LXRpY2tldA==");
        file.setCookies("ZopeId=\"secret-session\";");
        return file;
    }

    @Test
    public void downloadDoesNotSendCredentialsToAnotherHostAfterRedirect() throws Exception {
        UserFile file = fileForCdr();
        try {
            serviceWithRealClient().fetchFileFromCdr(file, file.getEnvelope() + "/some.xml");
        } catch (FileNotAvailableException ignored) {
            // an empty/failed download is fine, only what the other host received matters
        }
        assertTrue("test is meaningless unless the redirect was followed", otherHostWasReached.get());
        assertNotNull("control: the CDR host itself must receive the ticket", authorizationSeenByCdr.get());
        assertNotNull("control: the CDR host itself must receive the cookie", cookieSeenByCdr.get());
        assertNull("login ticket was forwarded to another host", authorizationSeenByOtherHost.get());
        assertNull("session cookie was forwarded to another host", cookieSeenByOtherHost.get());
    }

    @Test
    public void submitDoesNotSendCredentialsToAnotherHostAfterRedirect() throws Exception {
        UserFile file = fileForCdr();
        try {
            serviceWithRealClient().submitRequest(file, file.getEnvelope() + "/submit", "<a/>");
        } catch (Exception ignored) {
            // redirects on POST are not followed by the JDK; failure is fine
        }
        assertNull("login ticket was forwarded to another host", authorizationSeenByOtherHost.get());
    }
}
