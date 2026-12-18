package eionet.webq.web.controller;

import eionet.webq.web.controller.util.ExceptionHandlerAdvice;
import org.apache.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.ModelAndView;

import javax.servlet.RequestDispatcher;
import javax.servlet.http.HttpServletRequest;

@Controller
@RequestMapping("/general")
public class ErrorController {

    private static final Logger LOGGER = Logger.getLogger("webq2");
    private static final String EXCEPTION_STATUS = "status";
    private static final String EXCEPTION_MESSAGE = "errorMessage";
    private static final String ERROR_VIEW = "/error";

    @Autowired
    private ExceptionHandlerAdvice exceptionHandlerAdvice;

    // Any method: the container forwards here with the method of the failed request, e.g. a POST refused with 403.
    @RequestMapping("/errors")
    public ModelAndView renderDefaultErrorPage(HttpServletRequest httpRequest) {
        MaxUploadSizeExceededException uploadTooLarge =
                findMaxUploadSizeExceeded(httpRequest.getAttribute(RequestDispatcher.ERROR_EXCEPTION));
        if (uploadTooLarge != null) {
            // Thrown by the multipartFilter (web.xml) before the request reaches the controllers, so
            // ExceptionHandlerAdvice does not see it. Show the same message as for the other upload forms.
            return exceptionHandlerAdvice.maxUploadSizeExceptionHandler(uploadTooLarge);
        }
        int errorStatus = getErrorCode(httpRequest);
        String errorMsg = getErrorMessage(errorStatus);

        LOGGER.error("An error has occurred: " + errorStatus + " " + errorMsg);
        ModelAndView modelAndView = new ModelAndView(ERROR_VIEW);
        modelAndView.setStatus(HttpStatus.valueOf(errorStatus));
        modelAndView.addObject(EXCEPTION_STATUS, errorStatus);
        modelAndView.addObject(EXCEPTION_MESSAGE, errorMsg);
        return modelAndView;
    }

    /**
     * Looks for a "file too large" error in the failure that brought the request here. The filters above the
     * multipartFilter may wrap it, so the causes are checked too.
     *
     * @param error value of the error exception request attribute, may be null
     * @return the exception or null
     */
    private MaxUploadSizeExceededException findMaxUploadSizeExceeded(Object error) {
        Throwable current = error instanceof Throwable ? (Throwable) error : null;
        for (int depth = 0; current != null && depth < 10; depth++) {
            if (current instanceof MaxUploadSizeExceededException) {
                return (MaxUploadSizeExceededException) current;
            }
            current = current.getCause();
        }
        return null;
    }

    int getErrorCode(HttpServletRequest httpRequest) {
        return (Integer) httpRequest
                .getAttribute("javax.servlet.error.status_code");
    }

    String getErrorMessage(int errorStatus) {
        String errorMsg = "";
        switch (errorStatus) {
            case 400: {
                errorMsg = "Bad Request";
                break;
            }
            case 403: {
                errorMsg = "Forbidden";
                break;
            }
            case 404: {
                errorMsg = "Not Found";
                break;
            }
            case 500: {
                errorMsg = "Internal Server Error";
                break;
            }
        }
        return errorMsg;
    }
}
