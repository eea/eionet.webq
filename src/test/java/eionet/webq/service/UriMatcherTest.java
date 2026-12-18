package eionet.webq.service;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class UriMatcherTest {

    private static final String BASE = "https://cdr.eionet.europa.eu/es/eu/envelope1";

    @Test
    public void matchesSameOriginAndPathBelowBase() {
        assertTrue(UriMatcher.isUnder("https://cdr.eionet.europa.eu/es/eu/envelope1", BASE));
        assertTrue(UriMatcher.isUnder("https://cdr.eionet.europa.eu/es/eu/envelope1/file.xml", BASE));
        assertTrue(UriMatcher.isUnder("https://CDR.EIONET.EUROPA.EU:443/es/eu/envelope1/file.xml?x=1", BASE));
        assertTrue(UriMatcher.isUnder("https://cdr.eionet.europa.eu/any/path", "https://cdr.eionet.europa.eu"));
        assertTrue(UriMatcher.isUnder("https://cdr.eionet.europa.eu/any/path", "https://cdr.eionet.europa.eu/"));
    }

    @Test
    public void doesNotMatchUserInfoTrick() {
        assertFalse(UriMatcher.isUnder("https://cdr.eionet.europa.eu@evil.com/", "https://cdr.eionet.europa.eu"));
        assertFalse(UriMatcher.isUnder("https://cdr.eionet.europa.eu:pwd@evil.com/x", "https://cdr.eionet.europa.eu"));
    }

    @Test
    public void doesNotMatchLookAlikeHostsOrOrigins() {
        assertFalse(UriMatcher.isUnder("https://cdr.eionet.europa.eu.evil.com/", "https://cdr.eionet.europa.eu"));
        assertFalse(UriMatcher.isUnder("https://evilcdr.eionet.europa.eu/", "https://cdr.eionet.europa.eu"));
        assertFalse(UriMatcher.isUnder("http://cdr.eionet.europa.eu/", "https://cdr.eionet.europa.eu"));
        assertFalse(UriMatcher.isUnder("https://cdr.eionet.europa.eu:8443/", "https://cdr.eionet.europa.eu"));
    }

    @Test
    public void matchesPathOnSegmentBoundariesOnly() {
        assertFalse(UriMatcher.isUnder("https://cdr.eionet.europa.eu/es/eu/envelope10/file.xml", BASE));
        assertFalse(UriMatcher.isUnder("https://cdr.eionet.europa.eu/es/eu/envelope1.evil", BASE));
        assertFalse(UriMatcher.isUnder("https://cdr.eionet.europa.eu/es/eu/other", BASE));
    }

    @Test
    public void doesNotAllowClimbingOutOfBasePath() {
        assertFalse(UriMatcher.isUnder("https://cdr.eionet.europa.eu/es/eu/envelope1/../other", BASE));
        assertFalse(UriMatcher.isUnder("https://cdr.eionet.europa.eu/es/eu/envelope1/%2e%2e/other", BASE));
        assertFalse(UriMatcher.isUnder("https://cdr.eionet.europa.eu/es/eu/envelope1/..%2fother", BASE));
    }

    @Test
    public void rejectsMalformedAndNonHttpInput() {
        assertFalse(UriMatcher.isUnder(null, BASE));
        assertFalse(UriMatcher.isUnder("https://cdr.eionet.europa.eu/", null));
        assertFalse(UriMatcher.isUnder("", BASE));
        assertFalse(UriMatcher.isUnder("/relative/path", BASE));
        assertFalse(UriMatcher.isUnder("javascript:alert(1)", "javascript:alert(1)"));
        assertFalse(UriMatcher.isUnder("file:///etc/passwd", "file:///etc"));
        assertFalse(UriMatcher.isUnder("https://cdr.eionet.europa.eu/a b", BASE));
        assertFalse(UriMatcher.isUnder("https://cdr.eionet.europa.eu/", "cdr.eionet.europa.eu"));
    }

    @Test
    public void hostOfReturnsLowerCasedHostOnlyForHttpUrls() {
        assertEquals("cdr.eionet.europa.eu", UriMatcher.hostOf("HTTPS://CDR.eionet.europa.eu:8443/x"));
        assertNull(UriMatcher.hostOf("ftp://cdr.eionet.europa.eu/"));
        assertNull(UriMatcher.hostOf("not a url"));
        assertNull(UriMatcher.hostOf(null));
    }
}
