package eionet.webq.service;

import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class CookieValueManagerImpl implements CookieValueManager {

    /**
     * Whether the user id cookie gets the Secure flag. Only set to false for local development over plain http.
     */
    @Value("${session.cookie.secure:true}")
    private boolean secureCookies = true;

    @Override
    public String getUserId(HttpServletRequest request) {
        Cookie userIdCookie = this.getCookieByName(request, COOKIE_NAME_USER_ID);
        
        return this.getCookieValue(userIdCookie);
    }

    @Override
    public void setUserId(HttpServletResponse response, String userId) {
        Cookie userIdCookie = new Cookie(COOKIE_NAME_USER_ID, userId);
        userIdCookie.setPath("/");
        // The user id identifies the anonymous user's files: it must not be readable by scripts or sent over plain http.
        userIdCookie.setHttpOnly(true);
        userIdCookie.setSecure(secureCookies);
        int durationSeconds = 60 * 60 * 80; // 80 hours
        userIdCookie.setMaxAge(durationSeconds);
        response.addCookie(userIdCookie);
    }
    
    protected Cookie getCookieByName(HttpServletRequest request, String cookieName) {
        if (request.getCookies() == null) {
            return null;
        }
        
        Cookie result = null;
        
        for (Cookie cookie : request.getCookies()) {
            if (StringUtils.equals(cookie.getName(), cookieName)) {
                result = cookie;
                // Do not break in case of multple paths for the same name.
            }
        }
        
        return result;
    }
    
    protected String getCookieValue(Cookie cookie) {
        return cookie == null ? null : cookie.getValue();
    }
    
}
