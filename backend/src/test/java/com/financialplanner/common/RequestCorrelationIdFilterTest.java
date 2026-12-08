package com.financialplanner.common;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockFilterChain;

class RequestCorrelationIdFilterTest {

    private final RequestCorrelationIdFilter filter = new RequestCorrelationIdFilter();

    @Test
    void acceptsValidIdAndCleansMdcAfterRequest() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(RequestCorrelationIdFilter.HEADER_NAME, "client-trace_42");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertThat(response.getHeader(RequestCorrelationIdFilter.HEADER_NAME)).isEqualTo("client-trace_42");
        assertThat(MDC.get(RequestCorrelationIdFilter.MDC_KEY)).isNull();
    }

    @Test
    void replacesInvalidIdAndCleansMdcAfterRequest() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(RequestCorrelationIdFilter.HEADER_NAME, "bad\r\nX-Injected: yes");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertThat(response.getHeader(RequestCorrelationIdFilter.HEADER_NAME))
                .matches("[0-9a-f-]{36}");
        assertThat(MDC.get(RequestCorrelationIdFilter.MDC_KEY)).isNull();
    }
}
