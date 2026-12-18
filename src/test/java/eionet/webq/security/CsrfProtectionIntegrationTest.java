package eionet.webq.security;

import configuration.ApplicationTestContext;
import eionet.webq.dto.UserRole;
import eionet.webq.service.UserManagementService;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.ImportResource;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit4.SpringJUnit4ClassRunner;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.context.WebApplicationContext;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

/**
 * Runs requests through the real Spring Security filter chain of security-context.xml (the other controller tests
 * call the controllers without it) to check the CSRF protection of the role protected parts.
 */
@RunWith(SpringJUnit4ClassRunner.class)
@WebAppConfiguration
@ContextConfiguration(classes = {ApplicationTestContext.class, CsrfProtectionIntegrationTest.SecurityContext.class})
public class CsrfProtectionIntegrationTest {

    @Configuration
    @ImportResource("file:src/main/webapp/WEB-INF/spring/security-context.xml")
    static class SecurityContext {
    }

    private static final String NEW_USER = "csrf-test-user";

    @Autowired
    private WebApplicationContext wac;
    @Autowired
    private UserManagementService userManagementService;

    private MockMvc mvc;

    @Before
    public void setUp() {
        mvc = webAppContextSetup(wac).apply(springSecurity()).build();
    }

    @After
    public void removeTestUser() {
        if (userManagementService.userExists(NEW_USER)) {
            userManagementService.deleteUser(NEW_USER);
        }
    }

    @Test
    public void adminRequestWithoutTokenIsRefused() throws Exception {
        mvc.perform(addUserRequest().with(admin())).andExpect(status().isForbidden());

        assertFalse(userManagementService.userExists(NEW_USER));
    }

    @Test
    public void adminRequestWithWrongTokenIsRefused() throws Exception {
        mvc.perform(addUserRequest().with(admin()).with(csrf().useInvalidToken())).andExpect(status().isForbidden());

        assertFalse(userManagementService.userExists(NEW_USER));
    }

    @Test
    public void adminRequestWithTokenAddsUser() throws Exception {
        mvc.perform(addUserRequest().with(admin()).with(csrf())).andExpect(status().is3xxRedirection());

        assertTrue(userManagementService.userExists(NEW_USER));
    }

    @Test
    public void linkToAddUserDoesNothing() throws Exception {
        mvc.perform(get("/users/add").param("userName", NEW_USER).param("role", UserRole.ADMIN.name()).with(admin()))
                .andExpect(status().isMethodNotAllowed());

        assertFalse(userManagementService.userExists(NEW_USER));
    }

    @Test
    public void everyChangeInRoleProtectedPartsNeedsToken() throws Exception {
        String[] changes = {"/users/edit", "/users/delete", "/known_hosts/save", "/known_hosts/remove/1", "/projects/save",
                "/projects/remove", "/projects/project1/webform/save", "/projects/project1/webform/remove",
                "/projects/project1/import", "/merge/module/save", "/merge/modules/remove"};
        for (String change : changes) {
            mvc.perform(post(change).with(admin())).andExpect(status().isForbidden());
        }
    }

    @Test
    public void linksCannotDeleteAnything() throws Exception {
        String[] deleteLinks = {"/users/delete?userName=x", "/known_hosts/remove/1",
                "/merge/modules/remove?modulesToRemove=1", "/projects/project1/webform/remove?fileId=1"};
        for (String link : deleteLinks) {
            mvc.perform(get(link).with(admin())).andExpect(status().isMethodNotAllowed());
        }
    }

    @Test
    public void publicEndpointsStillWorkWithoutToken() throws Exception {
        // webforms, CDR and XML-RPC clients cannot send a token
        mvc.perform(post("/remove/files")).andExpect(status().isOk());
    }

    private MockHttpServletRequestBuilder addUserRequest() {
        return post("/users/add").param("userName", NEW_USER).param("role", UserRole.ADMIN.name());
    }

    private RequestPostProcessor admin() {
        return user("admin").authorities(new SimpleGrantedAuthority(UserRole.ADMIN.name()));
    }
}
