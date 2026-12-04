package com.joel.iaimpbackend.common.config;

import com.joel.iaimpbackend.common.security.AuthInterceptor;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/**
 * Web 配置：CORS（显式来源）+ 鉴权拦截器注册 + 文档开关的静态资源拦截。
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final AuthInterceptor authInterceptor;
    private final List<String> allowedOrigins;
    private final boolean apiDocsEnabled;
    private final boolean knife4jEnabled;

    public WebConfig(AuthInterceptor authInterceptor,
                     @Value("${app.cors.allowed-origins:}") String allowedOrigins,
                     @Value("${API_DOCS_ENABLED:true}") boolean apiDocsEnabled,
                     @Value("${KNIFE4J_ENABLED:true}") boolean knife4jEnabled) {
        this.authInterceptor = authInterceptor;
        this.allowedOrigins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
        this.apiDocsEnabled = apiDocsEnabled;
        this.knife4jEnabled = knife4jEnabled;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // 鉴权拦截器内部已放行非 /api/v1/** 路径，因此无需额外 exclude 文档/H2 等路径
        registry.addInterceptor(authInterceptor).addPathPatterns("/**");
        if (!apiDocsEnabled || !knife4jEnabled) {
            // 文档关闭时兜底：Knife4j 的 doc.html 与 webjars 是 jar 内静态资源，
            // 不受 knife4j.enable / springdoc 开关约束，需显式拦成 404
            registry.addInterceptor(new DocsDisabledInterceptor())
                    .addPathPatterns("/doc.html", "/webjars/**");
        }
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        if (allowedOrigins.isEmpty()) {
            return;
        }
        registry.addMapping("/**")
                .allowedOrigins(allowedOrigins.toArray(String[]::new))
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .allowCredentials(true)
                .maxAge(3600);
    }

    /** 文档开关关闭时把 Knife4j 静态资源统一返回 404，避免留下可访问的空壳页面。 */
    public static class DocsDisabledInterceptor implements HandlerInterceptor {

        @Override
        public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
                throws IOException {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return false;
        }
    }
}
