package eionet.webq.web;

import javax.servlet.ServletContextEvent;
import javax.servlet.ServletContextListener;
import javax.servlet.SessionCookieConfig;

/**
 * Hardens the HTTP session cookie (JSESSIONID): HttpOnly always, Secure unless explicitly disabled.
 * <p>
 * Secure can be switched off for local development over plain http with {@code -Dsession.cookie.secure=false}, otherwise
 * browsers would not send the cookie back and login would not work. Registered in web.xml.
 */
public class SessionCookieConfigListener implements ServletContextListener {

    /**
     * System property that can disable the Secure flag (development only).
     */
    public static final String SECURE_PROPERTY = "session.cookie.secure";

    @Override
    public void contextInitialized(ServletContextEvent event) {
        SessionCookieConfig config = event.getServletContext().getSessionCookieConfig();
        config.setHttpOnly(true);
        config.setSecure(Boolean.parseBoolean(System.getProperty(SECURE_PROPERTY, "true")));
    }

    @Override
    public void contextDestroyed(ServletContextEvent event) {
        // nothing to clean up
    }
}
