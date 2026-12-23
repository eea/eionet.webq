package eionet.webq.web;

import org.junit.After;
import org.junit.Test;

import javax.servlet.ServletContext;
import javax.servlet.ServletContextEvent;
import javax.servlet.SessionCookieConfig;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class SessionCookieConfigListenerTest {

    @After
    public void clearProperty() {
        System.clearProperty(SessionCookieConfigListener.SECURE_PROPERTY);
    }

    private SessionCookieConfig initialize() {
        SessionCookieConfig config = mock(SessionCookieConfig.class);
        ServletContext context = mock(ServletContext.class);
        when(context.getSessionCookieConfig()).thenReturn(config);
        new SessionCookieConfigListener().contextInitialized(new ServletContextEvent(context));
        return config;
    }

    @Test
    public void sessionCookieIsHttpOnlyAndSecureByDefault() {
        SessionCookieConfig config = initialize();

        verify(config).setHttpOnly(true);
        verify(config).setSecure(true);
    }

    @Test
    public void secureFlagCanBeDisabledForLocalDevelopmentButHttpOnlyStays() {
        System.setProperty(SessionCookieConfigListener.SECURE_PROPERTY, "false");

        SessionCookieConfig config = initialize();

        verify(config).setHttpOnly(true);
        verify(config).setSecure(false);
    }
}
