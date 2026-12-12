package com.mlops.modellifecycle.handler;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** No Spring context: the filter is plain servlet code. */
class CorrelationFilterTest {

    private final CorrelationFilter filter = new CorrelationFilter();

    private String idSeenInsideTheChain(MockHttpServletRequest request, MockHttpServletResponse response)
            throws Exception {
        AtomicReference<String> inside = new AtomicReference<>();
        FilterChain chain = (req, res) -> inside.set(MDC.get("correlationId"));
        filter.doFilter(request, response, chain);
        return inside.get();
    }

    @Test
    void aCleanIdFromTheCallerIsKeptEchoedAndPutInTheLogContext() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Correlation-Id", "mlops-4421");
        MockHttpServletResponse response = new MockHttpServletResponse();

        String inside = idSeenInsideTheChain(request, response);

        assertEquals("mlops-4421", inside);
        assertEquals("mlops-4421", response.getHeader("X-Correlation-Id"));
        assertNull(MDC.get("correlationId"), "the log context is cleared after the request");
    }

    @Test
    void withoutAnIdOneUuidIsMadeAndEchoed() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        String inside = idSeenInsideTheChain(new MockHttpServletRequest(), response);

        assertTrue(inside.matches("[0-9a-f-]{36}"));
        assertEquals(inside, response.getHeader("X-Correlation-Id"));
    }

    @Test
    void anUnsafeIdIsReplaced() {
        assertNotEquals("bad id", CorrelationFilter.clean("bad id"));
        assertNotEquals("a\nb", CorrelationFilter.clean("a\nb"));
        assertNotEquals("x".repeat(65), CorrelationFilter.clean("x".repeat(65)));
        assertNotEquals("<script>", CorrelationFilter.clean("<script>"));
    }

    @Test
    void itRunsBeforeSpringSecurity() {
        Order order = CorrelationFilter.class.getAnnotation(Order.class);
        assertEquals(Ordered.HIGHEST_PRECEDENCE, order.value());
    }
}
