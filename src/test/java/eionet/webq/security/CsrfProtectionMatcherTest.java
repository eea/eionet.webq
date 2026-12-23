package eionet.webq.security;

import org.junit.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class CsrfProtectionMatcherTest {

    private final CsrfProtectionMatcher matcher = new CsrfProtectionMatcher();

    @Test
    public void stateChangingRequestsToRoleProtectedPartsNeedToken() {
        assertTrue(needsToken("POST", "/users/add"));
        assertTrue(needsToken("POST", "/users/edit"));
        assertTrue(needsToken("POST", "/users/delete"));
        assertTrue(needsToken("POST", "/known_hosts/save"));
        assertTrue(needsToken("POST", "/known_hosts/remove/1"));
        assertTrue(needsToken("POST", "/projects/save"));
        assertTrue(needsToken("POST", "/projects/remove"));
        assertTrue(needsToken("POST", "/projects/project1/webform/save"));
        assertTrue(needsToken("POST", "/projects/project1/webform/remove/"));
        assertTrue(needsToken("POST", "/projects/project1/import"));
        assertTrue(needsToken("POST", "/merge/module/save"));
        assertTrue(needsToken("POST", "/merge/modules/remove"));
        assertTrue(needsToken("POST", "/webform/test/run"));
    }

    @Test
    public void anyMethodButTheSafeOnesNeedsToken() {
        assertTrue(needsToken("PUT", "/users/add"));
        assertTrue(needsToken("DELETE", "/users/delete"));
        assertTrue(needsToken("PATCH", "/known_hosts/1"));
    }

    @Test
    public void safeMethodsNeedNoToken() {
        assertFalse(needsToken("GET", "/users/view"));
        assertFalse(needsToken("GET", "/projects/"));
        assertFalse(needsToken("HEAD", "/known_hosts/"));
        assertFalse(needsToken("OPTIONS", "/merge/modules"));
        assertFalse(needsToken("TRACE", "/users/view"));
    }

    @Test
    public void publicEndpointsNeedNoToken() {
        // called by webforms, CDR, XML-RPC clients and the CAS server, none of them can send a token
        assertFalse(needsToken("POST", "/saveXml"));
        assertFalse(needsToken("POST", "/uploadXml"));
        assertFalse(needsToken("POST", "/remove/files"));
        assertFalse(needsToken("POST", "/restProxy"));
        assertFalse(needsToken("POST", "/restProxyWithAuth"));
        assertFalse(needsToken("POST", "/restProxyFileUpload"));
        assertFalse(needsToken("POST", "/download/merge/files"));
        assertFalse(needsToken("POST", "/RpcRouter"));
        assertFalse(needsToken("POST", "/WebQMenu"));
        assertFalse(needsToken("POST", "/cdr/edit/file"));
        assertFalse(needsToken("POST", "/login/cas"));
        assertFalse(needsToken("POST", "/webform/project/project1/file/form.html"));
    }

    private boolean needsToken(String method, String path) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setServletPath(path);
        return matcher.matches(request);
    }
}
