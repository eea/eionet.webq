/*
 * The contents of this file are subject to the Mozilla Public
 * License Version 1.1 (the "License"); you may not use this file
 * except in compliance with the License. You may obtain a copy of
 * the License at http://www.mozilla.org/MPL/
 *
 * Software distributed under the License is distributed on an "AS
 * IS" basis, WITHOUT WARRANTY OF ANY KIND, either express or
 * implied. See the License for the specific language governing
 * rights and limitations under the License.
 *
 * The Original Code is Web Questionnaires 2
 *
 * The Initial Owner of the Original Code is European Environment
 * Agency. Portions created by TripleDev are Copyright
 * (C) European Environment Agency.  All Rights Reserved.
 *
 * Contributor(s):
 *        TripleDev
 */
package eionet.webq.web.controller;

import eionet.webq.converter.JsonXMLBidirectionalConverter;
import eionet.webq.dao.orm.KnownHost;
import eionet.webq.dao.orm.UserFile;
import eionet.webq.dto.KnownHostAuthenticationMethod;
import eionet.webq.service.CDREnvelopeService;
import eionet.webq.service.FileNotAvailableException;
import eionet.webq.service.KnownHostsService;
import eionet.webq.service.UriMatcher;
import eionet.webq.web.controller.util.ProxyDelegationHelper;
import eionet.webq.web.controller.util.ProxyForbiddenException;
import eionet.webq.web.controller.util.ProxyUpstreamException;
import eionet.webq.web.controller.util.ProxyUriValidator;
import eionet.webq.web.controller.util.UserFileHelper;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.net.util.Base64;
import org.apache.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.xml.XMLConstants;
import javax.xml.transform.Source;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Base controller for WebQ proxy delegations.
 * <p>
 * Security notes. These endpoints fetch remote content on behalf of the browser, so they are guarded as follows:
 * <ul>
 * <li>every target URI must pass {@link ProxyUriValidator} (strict allow-list) before anything is requested;</li>
 * <li>redirects are never followed blindly: each hop is validated again and credentials are never sent to a redirect target;</li>
 * <li>proxied bodies are always returned as {@code text/plain} with {@code X-Content-Type-Options: nosniff} and a
 * {@code Content-Security-Policy} that forbids script execution, so remote content can never be rendered as a page.</li>
 * </ul>
 *
 * @author enver
 */
@Controller
@RequestMapping
public class WebQProxyDelegation {
    /**
     * Logger for this class.
     */
    private static final Logger LOGGER = Logger.getLogger(WebQProxyDelegation.class);
    /**
     * Maximum number of (validated) redirects followed when proxying a GET request.
     */
    private static final int MAX_REDIRECTS = 5;
    /**
     * CSP for proxied content: nothing may load, nothing may execute, even if the response is opened as a document.
     */
    private static final String PROXY_CONTENT_SECURITY_POLICY = "default-src 'none'; sandbox";
    /**
     * Helper web layer service to match request parameters and UserFle object in database.
     */
    @Autowired
    UserFileHelper userFileHelper;
    /**
     * Known host service.
     */
    @Autowired
    KnownHostsService knownHostsService;
    /**
     * Json to XML converter.
     */
    @Autowired
    JsonXMLBidirectionalConverter jsonXMLConverter;
    /**
     * Allow-list for URIs that can be queried through the proxy.
     */
    @Autowired
    ProxyUriValidator proxyUriValidator;
    /**
     * Cdr envelope service.
     */
    @Autowired
    private CDREnvelopeService envelopeService;

    @Autowired
    @Qualifier("restTemplate")
    private RestTemplate restTemplate;

    @Value("${cas.service}")
    String webqUrl;

    /**
     * This method delegates GET request to remote host. See:
     * http://stackoverflow.com/questions/14595245/rest-service-pass-through-via-spring This method also works when a method is not
     * defined.
     *
     * @param uri     the actual uri to make the request
     * @param fileId  optional user session file ID
     * @param request standard HttpServletRequest
     * @return result request results received from uri
     * @throws UnsupportedEncodingException unable to convert the remote file to UTF-8
     * @throws URISyntaxException           wrong uri of remote file
     * @throws FileNotAvailableException    the remote file is not available
     * @throws ProxyForbiddenException      the uri is not on the proxy allow-list
     */
    @RequestMapping(value = "/restProxy", method = RequestMethod.GET)
    public ResponseEntity<String> restProxyGet(@RequestParam("uri") String uri, @RequestParam(required = false) Integer fileId,
            HttpServletRequest request)
            throws UnsupportedEncodingException, URISyntaxException, FileNotAvailableException {

        if (fileId != null && fileId > 0) {
            return restProxyGetWithAuth(uri, fileId, request);
        }
        URI target = proxyUriValidator.validate(uri, null);
        LOGGER.info("/restProxy [GET] uri=" + forLog(uri));
        return safeResponse(fetch(target, null, null, String.class));
    } // end of method restProxyGet

    /**
     * This method delegates POST request to remote host.
     *
     * @param uri     the actual uri to make the request
     * @param body    body request body to forward to remote host
     * @param fileId  optional user session file ID
     * @param request standard HttpServletRequest
     * @return result request results received from uri
     * @throws URISyntaxException        wrong uri of remote file
     * @throws FileNotAvailableException the remote file is not available
     * @throws ProxyForbiddenException   the uri is not on the proxy allow-list
     */
    @RequestMapping(value = "/restProxy", method = RequestMethod.POST)
    public ResponseEntity<String> restProxyPost(@RequestParam("uri") String uri, @RequestBody String body,
            @RequestParam(required = false) Integer fileId, HttpServletRequest request)
            throws URISyntaxException, FileNotAvailableException {
        if (fileId != null && fileId > 0) {
            return restProxyPostWithAuth(uri, body, fileId, request);
        }
        URI target = proxyUriValidator.validate(uri, null);
        LOGGER.info("/restProxy [POST] uri=" + forLog(uri));
        return safeResponse(restTemplate.postForEntity(target, body, String.class));
    } // end of method restProxyPost

    /**
     * /**
     * This method delegates GET request to remote host using authorisation stored in UserFile.
     *
     * @param uri     the actual uri to make the request
     * @param fileId  user session file id
     * @param request standard HttpServletRequest
     * @return result request results received from uri
     * @throws URISyntaxException           wrong uri of remote file
     * @throws FileNotAvailableException    the remote file is not available
     * @throws UnsupportedEncodingException unable to convert the remote file to UTF-8
     * @throws ProxyForbiddenException      the uri is not on the proxy allow-list
     */
    @RequestMapping(value = "/restProxyWithAuth", method = RequestMethod.GET)
    public ResponseEntity<String> restProxyGetWithAuth(@RequestParam("uri") String uri, @RequestParam int fileId,
            HttpServletRequest request) throws URISyntaxException, FileNotAvailableException, UnsupportedEncodingException {
        return safeResponse(getWithAuth(uri, fileId, request));
    }

    /**
     * Does the actual work of {@link #restProxyGetWithAuth(String, int, HttpServletRequest)}, returning the raw upstream response.
     */
    private ResponseEntity<String> getWithAuth(String uri, int fileId, HttpServletRequest request)
            throws URISyntaxException, FileNotAvailableException, UnsupportedEncodingException {

        UserFile file = userFileHelper.getUserFile(fileId, request);
        URI target = proxyUriValidator.validate(uri, file);
        HttpHeaders credentials = null;

        if (file != null && ProxyDelegationHelper.isCompanyIdParameterValidForBdrEnvelope(uri, file.getEnvelope())) {
            if (UriMatcher.isUnder(uri, file.getEnvelope())) {
                ResponseEntity<byte[]> cdrResponse = envelopeService.fetchFileFromCdr(file, uri);
                return new ResponseEntity<String>(new String(cdrResponse.getBody(), "UTF-8"), cdrResponse.getHeaders(),
                        cdrResponse.getStatusCode());
            } else if (file.isAuthorized()) {
                // check if we have known host in db
                KnownHost knownHost = knownHostsService.getKnownHost(uri);
                if (knownHost != null) {
                    if (knownHost.getAuthenticationMethod() == KnownHostAuthenticationMethod.REQUEST_PARAMETER) {
                        // add ticket parameter to request URI if needed
                        LOGGER.info("Add ticket parameter from known hosts to URL: " + forLog(uri));
                        String uriWithTicket = uri + ((uri.contains("?")) ? "&" : "?")
                                + knownHost.getKey() + "=" + knownHost.getTicket();
                        target = proxyUriValidator.validate(uriWithTicket, file);
                    } else if (knownHost.getAuthenticationMethod() == KnownHostAuthenticationMethod.BASIC) {
                        // Add basic authorisation if needed
                        credentials = getHttpHeaderWithBasicAuthentication(knownHost);
                        LOGGER.info("Add basic auth from known hosts to URL: " + forLog(uri));
                    }
                }
            }
        }

        LOGGER.info("/restProxy [GET] uri=" + forLog(uri));
        return fetch(target, credentials, file, String.class);
    }

    /**
     * This method delegates multipart POST request to remote host using authorisation stored in UserFile.
     *
     * @param uri     the actual uri to make the request
     * @param body    body request body to forward to remote host
     * @param fileId  user session file id
     * @param request standard HttpServletRequest
     * @return result request results received from uri
     * @throws URISyntaxException        wrong uri of remote file
     * @throws FileNotAvailableException the remote file is not available
     * @throws ProxyForbiddenException   the uri is not on the proxy allow-list
     */
    @RequestMapping(value = "/restProxyWithAuth", method = RequestMethod.POST)
    public ResponseEntity<String> restProxyPostWithAuth(@RequestParam("uri") String uri, @RequestBody String body,
            @RequestParam int fileId, HttpServletRequest request) throws URISyntaxException, FileNotAvailableException {

        UserFile file = userFileHelper.getUserFile(fileId, request);
        URI target = proxyUriValidator.validate(uri, file);

        if (file != null && ProxyDelegationHelper.isCompanyIdParameterValidForBdrEnvelope(uri, file.getEnvelope())) {
            if (UriMatcher.isUnder(uri, file.getEnvelope())) {
                return safeResponse(envelopeService.submitRequest(file, uri, body));
            } else if (file.isAuthorized()) {
                // check if we have known host in db
                KnownHost knownHost = knownHostsService.getKnownHost(uri);
                if (knownHost != null) {
                    if (knownHost.getAuthenticationMethod() == KnownHostAuthenticationMethod.REQUEST_PARAMETER) {
                        // add ticket parameter to request URI if needed
                        LOGGER.info("Add ticket parameter from known hosts to URL: " + forLog(uri));
                        String uriWithTicket = uri + ((uri.contains("?")) ? "&" : "?")
                                + knownHost.getKey() + "=" + knownHost.getTicket();
                        target = proxyUriValidator.validate(uriWithTicket, file);
                    } else if (knownHost.getAuthenticationMethod() == KnownHostAuthenticationMethod.BASIC) {
                        // Add basic authorisation if needed
                        HttpHeaders authorization = getHttpHeaderWithBasicAuthentication(knownHost);
                        LOGGER.info("Add basic auth from known hosts to URL: " + forLog(uri));
                        HttpEntity<String> httpEntity = new HttpEntity<String>(body, authorization);
                        return safeResponse(restTemplate.postForEntity(target, httpEntity, String.class));
                    }
                }
            }
        }
        LOGGER.info("/restProxy [POST] uri=" + forLog(uri));
        return safeResponse(restTemplate.postForEntity(target, body, String.class));
    }

    /**
     * The method proxies multipart POST requests. If the request target is CDR envelope, then USerFile authorization info is used.
     *
     * @param uri              the address to forward the request
     * @param fileId           UserFile id stored in session
     * @param multipartRequest file part in multipart request
     * @return response from remote host
     * @throws URISyntaxException      provide URI is incorrect
     * @throws IOException             could not read file from request
     * @throws ProxyForbiddenException the uri is not on the proxy allow-list
     */
    @RequestMapping(value = "/restProxyFileUpload", method = RequestMethod.POST)
    public ResponseEntity<String> restProxyFileUpload(@RequestParam("uri") String uri,
            @RequestParam int fileId, MultipartHttpServletRequest multipartRequest)
            throws URISyntaxException, IOException {

        UserFile file = userFileHelper.getUserFile(fileId, multipartRequest);
        URI target = proxyUriValidator.validate(uri, file);

        if (!multipartRequest.getFileNames().hasNext()) {
            throw new IllegalArgumentException("File not found in multipart request.");
        }
        Map<String, String[]> parameters = multipartRequest.getParameterMap();
        // limit request to one file
        String fileName = multipartRequest.getFileNames().next();
        MultipartFile multipartFile = multipartRequest.getFile(fileName);

        HttpHeaders authorization = new HttpHeaders();
        if (file != null && UriMatcher.isUnder(uri, file.getEnvelope())) {
            authorization = envelopeService.getAuthorizationHeader(file);
        }

        HttpHeaders fileHeaders = new HttpHeaders();
        fileHeaders.setContentDispositionFormData("file", multipartFile.getOriginalFilename());
        fileHeaders.setContentType(MediaType.valueOf(multipartFile.getContentType()));

        MultiValueMap<String, Object> request = new LinkedMultiValueMap<String, Object>();
        byte[] content = multipartFile.getBytes();
        request.add("file", new HttpEntity<byte[]>(content, fileHeaders));
        for (Map.Entry<String, String[]> parameter : parameters.entrySet()) {
            if (!parameter.getKey().equals("uri") && !parameter.getKey().equals("fileId") && !parameter.getKey()
                    .equals("sessionid") && !parameter.getKey()
                    .equals("restricted")) {
                request.add(parameter.getKey(), new HttpEntity<String>(
                        StringUtils.defaultString(parameter.getValue()[0])));
            }
        }

        HttpEntity<MultiValueMap<String, Object>> requestEntity = new HttpEntity<MultiValueMap<String, Object>>
                (request, authorization);

        LOGGER.info("/restProxyFileUpload [POST] uri=" + forLog(uri));
        return safeResponse(restTemplate.postForEntity(target, requestEntity, String.class));
    }

    /**
     * The method proxies POST requests in order to delete uploaded file(s).
     * If the request target is a CDR envelope, then UserFile authorization info is used.
     *
     * @param uri              the address to forward the request
     * @param fileId           UserFile id stored in session
     * @param jsonBody         json request body to forward to remote host with the list of files for deletion,
     *                         should have the following format {"files": ["file_id_1", "file_id_2"]}
     * @param request          standard HttpServletRequest
     * @return response from remote host
     * @throws ProxyForbiddenException the uri is not on the proxy allow-list
     */
    @PostMapping(value = "/restProxyDeleteFileUpload",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces =  MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    public String restProxyDeleteFileUpload(@RequestParam("uri") String uri,
                                      @RequestParam int fileId,
                                      @RequestBody Map<String, List<String>> jsonBody,
                                      HttpServletRequest request) {
        List<String> files = jsonBody.get("files");
        if (files == null || files.isEmpty()) {
            throw new IllegalArgumentException("Files list cannot be null or empty.");
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        UserFile file = userFileHelper.getUserFile(fileId, request);
        URI target = proxyUriValidator.validate(uri, file);
        if (file != null && UriMatcher.isUnder(uri, file.getEnvelope())) {
            headers.addAll(envelopeService.getAuthorizationHeader(file));
        }

        HttpEntity<Map<String, List<String>>> requestEntity = new HttpEntity<>(jsonBody, headers);
        LOGGER.info("/restProxyDeleteFileUpload [POST] uri=" + forLog(uri) + ", files=" + forLog(String.valueOf(files)));
        // JSON is served with an explicit JSON content type (see "produces"); nosniff is added by the security headers filter.
        return restTemplate.postForObject(target, requestEntity, String.class);
    }

    /**
     * Fetches XML file from given xmlUri and applies XSLT conversion with xsltUri.
     * The resulting xml is converted to json, if format parameter equals 'json'.
     * Applies authorisation information to fetch XML request, if it is available through UserFile.
     *
     * @param xmlUri   remote xml file URI
     * @param fileId   WebQ session file ID to be used for applying authorisation info
     * @param xsltUri  remote xslt file URI
     * @param format   optional response format. Only json is supported, default is xml
     * @param request  standard HttpServletRequest
     * @param response standard HttpServletResponse
     * @return converted XML content
     * @throws UnsupportedEncodingException Cannot convert xml to UTF-8
     * @throws URISyntaxException           xmlUri or xsltUri is incorrect
     * @throws FileNotAvailableException    xml or xslt file is not available
     * @throws TransformerException         error when applying xslt transformation on xml
     * @throws ProxyForbiddenException      xmlUri or xsltUri is not on the proxy allow-list
     */
    @RequestMapping(value = "/proxyXmlWithConversion", method = RequestMethod.GET, produces = "text/html;charset=utf-8")
    @ResponseBody
    public byte[] proxyXmlWithConversion(@RequestParam("xmlUri") String xmlUri,
            @RequestParam(required = false) Integer fileId,
            @RequestParam("xsltUri") String xsltUri, @RequestParam(required = false) String format, HttpServletRequest request
            , HttpServletResponse response)
            throws UnsupportedEncodingException, URISyntaxException, FileNotAvailableException, TransformerException {

        byte[] xml = null;

        UserFile file = fileId == null ? null : userFileHelper.getUserFile(fileId, request);
        // validate both URIs before anything is fetched
        URI xmlTarget = proxyUriValidator.validate(xmlUri, file);
        URI xsltTarget = proxyUriValidator.validate(xsltUri, file);

        if (file != null && ProxyDelegationHelper
                .isCompanyIdParameterValidForBdrEnvelope(request.getRequestURI(), file.getEnvelope())) {
            xml = getWithAuth(xmlUri, fileId, request).getBody().getBytes("UTF-8");
        } else {
            xml = fetch(xmlTarget, null, file, byte[].class).getBody();
        }
        byte[] xslt = fetch(xsltTarget, null, file, byte[].class).getBody();
        Source xslSource = new StreamSource(new ByteArrayInputStream(xslt));
        ByteArrayOutputStream xmlResultOutputStream = new ByteArrayOutputStream();

        try {
            TransformerFactory transformerFactory = TransformerFactory.newInstance();
            transformerFactory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING,true);
               Transformer transformer = transformerFactory.newTransformer(xslSource);
            for (Map.Entry<String, String[]> parameter : request.getParameterMap().entrySet()) {
                if (!parameter.getKey().equals("xmlUri") && !parameter.getKey().equals("fileId") && !parameter.getKey()
                        .equals("xsltUri") && !parameter.getKey().equals("format")) {
                    transformer.setParameter(parameter.getKey(),
                            StringUtils.defaultString(parameter.getValue()[0]));
                }
            }
            transformer.transform(new StreamSource(new ByteArrayInputStream(xml)), new StreamResult(xmlResultOutputStream));
        } catch (TransformerException e1) {
            LOGGER.error("Unable to transform xml uri=" + forLog(xmlUri) + " with stylesheet=" + forLog(xsltUri));
            e1.printStackTrace();
            throw e1;
        }
        byte[] result;
        if (StringUtils.isNotEmpty(format) && format.equals("json")) {
            result = jsonXMLConverter.convertXmlToJson(xmlResultOutputStream.toByteArray());
            response.setContentType(String.valueOf(MediaType.APPLICATION_JSON));
        } else {
            result = xmlResultOutputStream.toByteArray();
            response.setContentType(String.valueOf(MediaType.APPLICATION_XML));
        }
        // The result is generated from remote XML/XSLT, so never let a browser execute or load anything from it.
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Content-Security-Policy", PROXY_CONTENT_SECURITY_POLICY);
        LOGGER.info("Converted xml uri=" + forLog(xmlUri) + " with stylesheet=" + forLog(xsltUri));
        response.setCharacterEncoding("utf-8");
        return result;

    } // end of method proxyXmlWithConversion

    /**
     * GETs the target and follows redirects only when every hop passes the allow-list. Credentials in {@code headers}
     * are sent to the first (already validated) target only and are never forwarded to a redirect target.
     *
     * @param target  validated target URI
     * @param headers optional request headers (e.g. authorization) for the first request
     * @param file    user file the request is made for (may be null)
     * @param type    response body type
     * @param <T>     response body type
     * @return final non-redirect response
     */
    private <T> ResponseEntity<T> fetch(URI target, HttpHeaders headers, UserFile file, Class<T> type) {
        URI current = target;
        HttpHeaders requestHeaders = headers == null ? new HttpHeaders() : headers;
        for (int hop = 0; ; hop++) {
            ResponseEntity<T> response = restTemplate.exchange(current, HttpMethod.GET,
                    new HttpEntity<Object>(requestHeaders), type);
            if (!response.getStatusCode().is3xxRedirection()) {
                return response;
            }
            URI location = response.getHeaders().getLocation();
            if (location == null || hop >= MAX_REDIRECTS) {
                throw new ProxyUpstreamException();
            }
            // throws ProxyForbiddenException if the redirect leads outside of the allow-list
            current = proxyUriValidator.validate(current.resolve(location).toString(), file);
            requestHeaders = new HttpHeaders();
        }
    }

    /**
     * Builds the response sent to the browser for proxied content. Whatever the remote host declared, the body is served as
     * {@code text/plain}, so it can never be interpreted as HTML/XML/SVG by the browser, which together with
     * {@code nosniff} and a script-blocking CSP neutralises any markup coming from the remote host.
     *
     * @param upstream response received from the remote host
     * @return safe response
     */
    private ResponseEntity<String> safeResponse(ResponseEntity<String> upstream) {
        if (!upstream.getStatusCode().is2xxSuccessful()) {
            // redirects are handled in fetch(), anything else that is not a success is not passed through
            throw new ProxyUpstreamException();
        }
        return safeResponse(upstream.getBody());
    }

    private ResponseEntity<String> safeResponse(String body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(new MediaType("text", "plain", StandardCharsets.UTF_8));
        headers.add("X-Content-Type-Options", "nosniff");
        headers.add("Content-Security-Policy", PROXY_CONTENT_SECURITY_POLICY);
        return new ResponseEntity<String>(body, headers, HttpStatus.OK);
    }

    /**
     * Removes line breaks and other control characters from user supplied values written to the log (log forging).
     *
     * @param value user supplied value
     * @return value that is safe to log
     */
    private static String forLog(String value) {
        return value == null ? null : value.replaceAll("[\\p{Cntrl}]", "_");
    }

    /**
     * Create HttpHeader with basic authentication info.
     *
     * @param knownHost KnownHost object
     * @return HttpHeader with authorization attribute
     */

    private HttpHeaders getHttpHeaderWithBasicAuthentication(KnownHost knownHost) {
        HttpHeaders authorization = new HttpHeaders();
        try {
            authorization.add("Authorization", "Basic " + Base64.encodeBase64String((knownHost.getKey() + ":"
                    + knownHost.getTicket()).getBytes("utf-8")).trim());
        } catch (UnsupportedEncodingException e) {
            LOGGER.warn("UnsupportedEncodingException: utf-8");
        }
        return authorization;
    }
} // end of class WebQProxyDelegation
