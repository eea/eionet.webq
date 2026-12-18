package eionet.webq.web.controller;

import com.sun.net.httpserver.HttpServer;
import org.junit.Test;

import javax.xml.XMLConstants;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.Assert.assertFalse;

/**
 * A stylesheet fetched through the proxy comes from a remote host. It must not be able to make WebQ read local files or call
 * internal URLs (XSLT document()). Uses the same transformer set-up as {@link WebQProxyDelegation#proxyXmlWithConversion}.
 */
public class ProxyXsltSecurityTest {

    private static String run(String xslt) throws Exception {
        return run(xslt, true);
    }

    private static String run(String xslt, boolean secureProcessing) throws Exception {
        TransformerFactory factory = TransformerFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, secureProcessing);
        Transformer transformer = factory.newTransformer(new StreamSource(new ByteArrayInputStream(xslt.getBytes(StandardCharsets.UTF_8))));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        transformer.transform(new StreamSource(new ByteArrayInputStream("<a/>".getBytes(StandardCharsets.UTF_8))), new StreamResult(out));
        return out.toString("UTF-8");
    }

    private static String stylesheetReading(String url) {
        return "<xsl:stylesheet version=\"1.0\" xmlns:xsl=\"http://www.w3.org/1999/XSL/Transform\">"
                + "<xsl:output method=\"text\"/><xsl:template match=\"/\"><xsl:value-of select=\"document('" + url + "')\"/>"
                + "</xsl:template></xsl:stylesheet>";
    }

    @Test
    public void stylesheetCannotReadLocalFiles() throws Exception {
        File secret = File.createTempFile("secret", ".xml");
        Files.write(secret.toPath(), "<s>TOP-SECRET-LOCAL-FILE</s>".getBytes(StandardCharsets.UTF_8));
        String output;
        try {
            output = run(stylesheetReading(secret.toURI().toString()));
        } catch (Exception blocked) {
            output = "";
        } finally {
            secret.delete();
        }
        assertFalse("local file content leaked: " + output, output.contains("TOP-SECRET-LOCAL-FILE"));
    }

    @Test
    public void stylesheetCannotCallInternalUrls() throws Exception {
        final AtomicBoolean called = new AtomicBoolean(false);
        HttpServer internal = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        internal.createContext("/", exchange -> {
            called.set(true);
            byte[] body = "<s>INTERNAL-SERVICE</s>".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        internal.start();
        String output;
        try {
            output = run(stylesheetReading("http://127.0.0.1:" + internal.getAddress().getPort() + "/x"));
        } catch (Exception blocked) {
            output = "";
        } finally {
            internal.stop(0);
        }
        assertFalse("stylesheet reached an internal URL", called.get());
        assertFalse("internal content leaked: " + output, output.contains("INTERNAL-SERVICE"));
    }

    /**
     * Control: proves the two tests above are meaningful. Without secure processing the very same stylesheet does read the file,
     * so it is the FEATURE_SECURE_PROCESSING switch in the controller that blocks it.
     */
    @Test
    public void controlWithoutSecureProcessingTheFileIsReadable() throws Exception {
        File secret = File.createTempFile("secret", ".xml");
        Files.write(secret.toPath(), "<s>TOP-SECRET-LOCAL-FILE</s>".getBytes(StandardCharsets.UTF_8));
        try {
            String output = run(stylesheetReading(secret.toURI().toString()), false);
            org.junit.Assert.assertTrue("control failed, the tests above prove nothing", output.contains("TOP-SECRET-LOCAL-FILE"));
        } finally {
            secret.delete();
        }
    }
}
