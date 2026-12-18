package eionet.webq.web.controller.util;

import eionet.webq.dao.orm.KnownHost;
import eionet.webq.dao.orm.UserFile;
import eionet.webq.service.KnownHostsService;
import org.junit.Before;
import org.junit.Test;

import java.net.URI;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class ProxyUriValidatorTest {

    private KnownHostsService knownHostsService;
    private ProxyUriValidator validator;

    @Before
    public void setUp() {
        knownHostsService = mock(KnownHostsService.class);
        when(knownHostsService.findAll()).thenReturn(Collections.<KnownHost>emptyList());
        validator = new ProxyUriValidator("cdr.eionet.europa.eu, *.eea.europa.eu, localhost:8081", knownHostsService);
    }

    private void assertForbidden(String uri) {
        assertForbidden(uri, null);
    }

    private void assertForbidden(String uri, UserFile file) {
        try {
            validator.validate(uri, file);
            org.junit.Assert.fail("Expected to be forbidden: " + uri);
        } catch (ProxyForbiddenException expected) {
            // expected
        }
    }

    @Test
    public void allowsConfiguredHosts() {
        assertEquals(URI.create("https://cdr.eionet.europa.eu/x.xml"), validator.validate("https://cdr.eionet.europa.eu/x.xml", null));
        assertEquals(URI.create("http://CDR.eionet.europa.eu/x"), validator.validate("http://CDR.eionet.europa.eu/x", null));
        validator.validate("https://sub.eea.europa.eu/api?a=b", null);
        validator.validate("http://localhost:8081/api", null);
    }

    @Test
    public void rejectsTheCertEuProofOfConcept() {
        assertForbidden("https://yourwebsite.you/hi.html");
    }

    @Test
    public void rejectsHostsThatAreNotConfigured() {
        assertForbidden("https://evil.com/");
        assertForbidden("https://cdr.eionet.europa.eu.evil.com/");
        assertForbidden("https://evilcdr.eionet.europa.eu/");
        // unlisted port and internal services
        assertForbidden("https://cdr.eionet.europa.eu:8443/");
        assertForbidden("http://localhost:3306/");
        assertForbidden("http://localhost/");
        assertForbidden("http://169.254.169.254/latest/meta-data/");
        assertForbidden("http://webqdb:3306/");
    }

    @Test
    public void wildcardMatchesSubdomainsOnly() {
        assertForbidden("https://eea.europa.eu/");
        assertForbidden("https://evil-eea.europa.eu/");
        assertForbidden("https://eea.europa.eu.evil.com/");
        validator.validate("https://a.b.eea.europa.eu/", null);
    }

    @Test
    public void rejectsUserInfoTrick() {
        assertForbidden("https://cdr.eionet.europa.eu@evil.com/");
        assertForbidden("https://evil.com@cdr.eionet.europa.eu/");
        assertForbidden("https://user:pass@cdr.eionet.europa.eu/");
    }

    @Test
    public void rejectsOtherSchemesRelativeAndMalformedUris() {
        assertForbidden("file:///etc/passwd");
        assertForbidden("ftp://cdr.eionet.europa.eu/");
        assertForbidden("jar:https://cdr.eionet.europa.eu/a.jar!/");
        assertForbidden("javascript:alert(1)");
        assertForbidden("/restProxy?uri=x");
        assertForbidden("//cdr.eionet.europa.eu/x");
        assertForbidden("https://cdr.eionet.europa.eu/a b");
        assertForbidden("https://cdr.eionet.europa.eu\\@evil.com/");
        assertForbidden("");
        assertForbidden("   ");
        assertForbidden(null);
    }

    @Test
    public void allowsKnownHostsButOnlyWithinTheirOrigin() {
        KnownHost known = new KnownHost();
        known.setHostURL("https://known.example.org/api");
        when(knownHostsService.findAll()).thenReturn(Arrays.asList(known));

        validator.validate("https://known.example.org/api/organisation?id=1", null);
        assertForbidden("https://known.example.org/other");
        assertForbidden("https://known.example.org.evil.com/api");
        assertForbidden("https://known.example.org@evil.com/api");
    }

    @Test
    public void allowsEnvelopeOfTheUsersFile() {
        UserFile file = new UserFile();
        file.setEnvelope("https://bdr.example.org/fgases/co1/envelope7");

        validator.validate("https://bdr.example.org/fgases/co1/envelope7/data.xml", file);
        assertForbidden("https://bdr.example.org/fgases/co2/envelope7/data.xml", file);
        assertForbidden("https://bdr.example.org/fgases/co1/envelope7/data.xml");
        assertForbidden("https://bdr.example.org@evil.com/fgases/co1/envelope7/data.xml", file);
    }

    @Test
    public void emptyAllowListAllowsNothingByConfiguration() {
        ProxyUriValidator strict = new ProxyUriValidator("", knownHostsService);
        try {
            strict.validate("https://cdr.eionet.europa.eu/", null);
            org.junit.Assert.fail("expected forbidden");
        } catch (ProxyForbiddenException expected) {
            // expected
        }
    }
}
