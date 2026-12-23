package eionet.webq.web.controller;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import eionet.webq.dao.orm.KnownHost;
import eionet.webq.service.CDREnvelopeService;
import eionet.webq.service.KnownHostsService;
import eionet.webq.web.controller.util.NoRedirectClientHttpRequestFactory;
import eionet.webq.web.controller.util.ProxyUriValidator;
import eionet.webq.web.controller.util.UserFileHelper;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestTemplate;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;

import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.CoreMatchers.startsWith;
import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end test of the proxy against a real local HTTP server that plays the role of the attacker's website
 * (the CERT-EU proof of concept: a remote hi.html containing a script).
 */
public class WebQProxyDelegationSecurityTest {

    private static final String XSS_PAYLOAD = "<html><script>alert(123)</script><body><p>hello world!</p></body></html>";

    private HttpServer remote;
    private final AtomicInteger remoteHits = new AtomicInteger();
    private String remoteBase;
    private MockMvc mockMvc;

    @Before
    public void setUp() throws Exception {
        remote = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        remote.createContext("/hi.html", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                remoteHits.incrementAndGet();
                respond(exchange, 200, "text/html", XSS_PAYLOAD, null);
            }
        });
        remote.createContext("/redirect-inside", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                remoteHits.incrementAndGet();
                respond(exchange, 302, "text/html", "", "/hi.html");
            }
        });
        remote.createContext("/redirect-outside", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                remoteHits.incrementAndGet();
                respond(exchange, 302, "text/html", "", "http://evil.invalid/hi.html");
            }
        });
        remote.start();
        int port = remote.getAddress().getPort();
        remoteBase = "http://127.0.0.1:" + port;

        KnownHostsService knownHostsService = mock(KnownHostsService.class);
        when(knownHostsService.findAll()).thenReturn(Collections.<KnownHost>emptyList());

        WebQProxyDelegation controller = new WebQProxyDelegation();
        ReflectionTestUtils.setField(controller, "restTemplate", new RestTemplate(new NoRedirectClientHttpRequestFactory()));
        ReflectionTestUtils.setField(controller, "proxyUriValidator",
                new ProxyUriValidator("127.0.0.1:" + port, knownHostsService));
        ReflectionTestUtils.setField(controller, "userFileHelper", mock(UserFileHelper.class));
        ReflectionTestUtils.setField(controller, "knownHostsService", knownHostsService);
        ReflectionTestUtils.setField(controller, "envelopeService", mock(CDREnvelopeService.class));
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @After
    public void tearDown() {
        remote.stop(0);
    }

    @Test
    public void uriOutsideTheAllowListIsRejectedAndNeverFetched() throws Exception {
        // same payload host, but not on the allow-list (localhost != 127.0.0.1 entry)
        String uri = remoteBase.replace("127.0.0.1", "localhost") + "/hi.html";

        mockMvc.perform(get("/restProxy").param("uri", uri))
                .andExpect(status().isForbidden());

        assertEquals("the remote host must not be contacted", 0, remoteHits.get());
    }

    @Test
    public void rejectsUserInfoAndOtherSchemes() throws Exception {
        mockMvc.perform(get("/restProxy").param("uri", "http://127.0.0.1:" + remote.getAddress().getPort() + "@evil.invalid/"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/restProxy").param("uri", "file:///etc/passwd"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/restProxy").param("uri", "/relative"))
                .andExpect(status().isForbidden());
        assertEquals(0, remoteHits.get());
    }

    @Test
    public void allowedContentIsNeverServedAsHtml() throws Exception {
        mockMvc.perform(get("/restProxy").param("uri", remoteBase + "/hi.html"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", startsWith("text/plain")))
                .andExpect(header().string("Content-Type", containsString("charset=UTF-8")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Security-Policy", containsString("default-src 'none'")))
                .andExpect(header().string("Content-Security-Policy", containsString("sandbox")))
                .andExpect(content().string(XSS_PAYLOAD));
    }

    @Test
    public void acceptHeaderCannotForceHtmlBack() throws Exception {
        mockMvc.perform(get("/restProxy").param("uri", remoteBase + "/hi.html").accept("text/html"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", startsWith("text/plain")));
    }

    @Test
    public void redirectsAreFollowedOnlyWhenTheTargetIsAllowed() throws Exception {
        mockMvc.perform(get("/restProxy").param("uri", remoteBase + "/redirect-inside"))
                .andExpect(status().isOk())
                .andExpect(content().string(XSS_PAYLOAD));

        int hitsBefore = remoteHits.get();
        mockMvc.perform(get("/restProxy").param("uri", remoteBase + "/redirect-outside"))
                .andExpect(status().isForbidden());
        // only the redirecting request itself reached the remote host, the redirect target was never requested
        assertEquals(hitsBefore + 1, remoteHits.get());
    }

    @Test
    public void postToDisallowedHostIsRejected() throws Exception {
        mockMvc.perform(post("/restProxy").param("uri", "https://yourwebsite.you/hi.html").content("<x/>"))
                .andExpect(status().isForbidden());
    }

    @Test
    public void fileUploadAndWithAuthEndpointsAreGuardedToo() throws Exception {
        mockMvc.perform(get("/restProxyWithAuth").param("uri", "https://yourwebsite.you/hi.html").param("fileId", "1"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/proxyXmlWithConversion")
                .param("xmlUri", remoteBase + "/hi.html")
                .param("xsltUri", "https://yourwebsite.you/evil.xslt"))
                .andExpect(status().isForbidden());
        assertEquals("allowed xml must not even be fetched when the xslt is rejected", 0, remoteHits.get());
    }

    @Test
    public void encodedUriParameterIsDecodedBeforeValidation() throws Exception {
        String encoded = URLEncoder.encode("https://yourwebsite.you/hi.html", StandardCharsets.UTF_8.name());
        mockMvc.perform(get("/restProxy?uri=" + encoded)).andExpect(status().isForbidden());
    }

    private static void respond(HttpExchange exchange, int code, String contentType, String body, String location)
            throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", contentType);
        if (location != null) {
            exchange.getResponseHeaders().add("Location", location);
        }
        exchange.sendResponseHeaders(code, bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length > 0) {
            OutputStream out = exchange.getResponseBody();
            out.write(bytes);
            out.close();
        }
        exchange.close();
    }
}
