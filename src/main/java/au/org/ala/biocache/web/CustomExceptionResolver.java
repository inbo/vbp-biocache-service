/**************************************************************************
 *  Copyright (C) 2021 Atlas of Living Australia
 *  All Rights Reserved.
 *
 *  The contents of this file are subject to the Mozilla Public
 *  License Version 1.1 (the "License"); you may not use this file
 *  except in compliance with the License. You may obtain a copy of
 *  the License at http://www.mozilla.org/MPL/
 *
 *  Software distributed under the License is distributed on an "AS
 *  IS" basis, WITHOUT WARRANTY OF ANY KIND, either express or
 *  implied. See the License for the specific language governing
 *  rights and limitations under the License.
 ***************************************************************************/
package au.org.ala.biocache.web;

import au.org.ala.biocache.util.QidMissingException;
import org.apache.solr.common.SolrException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.handler.SimpleMappingExceptionResolver;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;

/**
 * Biocache-service Customised exception resolver.
 *
 * This exception resolver is customised to guarantee that the model can be successfully serialized to
 * a JSON.
 * @author "xuanyu huang <hua091@csiro.au>"
 */
public class CustomExceptionResolver extends SimpleMappingExceptionResolver {

    private static final Logger log = LoggerFactory.getLogger(CustomExceptionResolver.class);

    /**
     * Customised exception resolver by using our own version of determineStatusCode.
     */
    @Override
    protected ModelAndView doResolveException(
            HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {

        // The client went away (timeout, cancelled request, ...). Nothing can be sent back anymore, and
        // rendering the error JSP on a response whose output stream is already in use only produces
        // "getOutputStream() has already been called" errors. Log a single warning and stop here.
        if (isClientAbort(ex)) {
            String query = request.getQueryString();
            log.warn("Client aborted request {} {}{}: {}", request.getMethod(), request.getRequestURI(),
                    query != null ? "?" + query : "", rootMessage(ex));
            // empty ModelAndView = handled, no view is rendered
            return new ModelAndView();
        }

        // Expose ModelAndView for chosen error view.
        String viewName = determineViewName(ex, request);
        if (viewName != null) {
            // Apply HTTP status code for error views, if specified.
            // Only apply it if we're processing a top-level request.
            Integer statusCode = determineStatusCode(request, viewName, ex);
            if (statusCode != null) {
                applyStatusCodeIfPossible(request, response, statusCode);
            }
            return getModelAndView(viewName, ex, request);
        }
        else {
            return null;
        }
    }

    /**
     * Whether the exception (or one of its causes) indicates that the client closed the connection
     * before the response was fully written.
     */
    public static boolean isClientAbort(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            // org.apache.catalina.connector.ClientAbortException, matched by name to avoid a compile dependency on Tomcat
            if ("ClientAbortException".equals(t.getClass().getSimpleName())) {
                return true;
            }
            if (t instanceof IOException && t.getMessage() != null) {
                String msg = t.getMessage().toLowerCase();
                if (msg.contains("broken pipe") || msg.contains("connection reset by peer")) {
                    return true;
                }
            }
            if (t.getCause() == t) {
                break;
            }
        }
        return false;
    }

    private static String rootMessage(Throwable ex) {
        Throwable root = ex;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return root.getClass().getSimpleName() + ": " + root.getMessage();
    }

    /**
     * Determine the HTTP status code to apply for the given error view.
     * <p>
     * If the exception is a solr exception, it uses the exception code as HTTP status code.<br/>
     * If the exception is a QidMissingException, HTTP status code is 400.<br/>
     * Otherwise it uses default implementation to get the HTTP status code. </p>
     * @param request current HTTP request
     * @param viewName the name of the error view
     * @param ex the exception that got thrown during handler execution
     * @return the HTTP status code to use
     */
    protected Integer determineStatusCode(HttpServletRequest request, String viewName, Exception ex) {
        if (ex instanceof SolrException) {
            return ((SolrException) ex).code();
        } else if (ex instanceof QidMissingException) {
            // same as in error/general.jsp
            return 400;
        } else {
            return determineStatusCode(request, viewName);
        }
    }

    /**
     * Return a ModelAndView for the given view name and exception.
     * <p>It overwrites the default implementation by setting a 'message' and 'errorType'
     * fields into mv.
     * @param viewName the name of the error view
     * @param ex the exception that got thrown during handler execution
     * @return the ModelAndView instance
     */
    @Override
    protected ModelAndView getModelAndView(String viewName, Exception ex) {
        ModelAndView mv = new ModelAndView(viewName);

        // if user specified 'accept: application/json' in header, ContentNegotiatingViewResolver
        // will try to convert the model into json which could crash (exception can't  be mapped to a json value)
        // so we construct a proper model here
        //
        // if no 'application/json' specified, view resolver will resolve to jsp pages in which
        // request.getAttribute("javax.servlet.error.exception") is used to get the exception and show details to user
        // this function won't be affected by this custom class so jsp pages will work as before
        mv.addObject("message", ex.getMessage());
        String errorType = "Server error";
        if (ex instanceof SolrException) {
            errorType = "Solr error";
        } else if (ex instanceof QidMissingException) {
            errorType = "Qid not found";
        }
        mv.addObject("errorType", errorType);
        return mv;
    }
}
