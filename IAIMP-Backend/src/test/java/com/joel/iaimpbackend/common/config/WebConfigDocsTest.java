package com.joel.iaimpbackend.common.config;

import com.joel.iaimpbackend.common.security.AuthInterceptor;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;

class WebConfigDocsTest {

    @Test
    void docsDisabledInterceptorReturns404() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/doc.html");
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean proceed = new WebConfig.DocsDisabledInterceptor().preHandle(request, response, new Object());

        assertFalse(proceed, "命中后应中断请求");
        assertEquals(404, response.getStatus());
    }

    @Test
    void anySwitchOffRegistersDocsInterceptor() {
        assertEquals(2, registrationCount(false, false));
        assertEquals(2, registrationCount(false, true));
        assertEquals(2, registrationCount(true, false));
        assertEquals(1, registrationCount(true, true));
    }

    private int registrationCount(boolean apiDocsEnabled, boolean knife4jEnabled) {
        ExposedRegistry registry = new ExposedRegistry();
        new WebConfig(mock(AuthInterceptor.class), "", apiDocsEnabled, knife4jEnabled).addInterceptors(registry);
        return registry.size();
    }

    /** InterceptorRegistry#getInterceptors 是 protected，测试用子类暴露数量。 */
    private static class ExposedRegistry extends InterceptorRegistry {
        int size() {
            return getInterceptors().size();
        }
    }
}
