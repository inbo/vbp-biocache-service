package au.org.ala.biocache.web;

import org.junit.jupiter.api.Test;
import org.springframework.http.converter.HttpMessageNotWritableException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.ModelAndView;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

class CustomExceptionResolverTest {

    /** Same simple name as Tomcat's org.apache.catalina.connector.ClientAbortException */
    static class ClientAbortException extends IOException {
        ClientAbortException(Throwable cause) {
            super(cause);
        }
    }

    private CustomExceptionResolver resolver() {
        CustomExceptionResolver resolver = new CustomExceptionResolver();
        resolver.setDefaultErrorView("error/general");
        resolver.setDefaultStatusCode(500);
        return resolver;
    }

    @Test
    void detectsClientAborts() {
        assertTrue(CustomExceptionResolver.isClientAbort(new IOException("Broken pipe")));
        assertTrue(CustomExceptionResolver.isClientAbort(new IOException("Connection reset by peer")));
        assertTrue(CustomExceptionResolver.isClientAbort(new ClientAbortException(new IOException("Broken pipe"))));
        assertTrue(CustomExceptionResolver.isClientAbort(
                new HttpMessageNotWritableException("wrapped", new IOException("Broken pipe"))));

        assertFalse(CustomExceptionResolver.isClientAbort(new IOException("disk full")));
        assertFalse(CustomExceptionResolver.isClientAbort(new IOException((String) null)));
        assertFalse(CustomExceptionResolver.isClientAbort(new RuntimeException("Broken pipe")));
    }

    @Test
    void clientAbortIsHandledWithoutErrorView() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/occurrences/search");
        MockHttpServletResponse response = new MockHttpServletResponse();

        ModelAndView mv = resolver().resolveException(request, response, null,
                new ClientAbortException(new IOException("Broken pipe")));

        assertNotNull(mv);
        assertTrue(mv.isEmpty(), "no error view must be rendered for a client abort");
    }

    @Test
    void otherExceptionsStillRenderErrorView() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/occurrences/search");
        MockHttpServletResponse response = new MockHttpServletResponse();

        ModelAndView mv = resolver().resolveException(request, response, null, new IllegalStateException("boom"));

        assertNotNull(mv);
        assertEquals("error/general", mv.getViewName());
        assertEquals(500, response.getStatus());
    }
}
