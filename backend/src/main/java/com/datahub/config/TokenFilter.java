package com.datahub.config;

import com.datahub.common.ApiResponse;
import com.datahub.common.ErrorCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Component
public class TokenFilter extends OncePerRequestFilter {

    private final DataHubProperties properties;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public TokenFilter(DataHubProperties properties) {
        this.properties = properties;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI();
        if (!path.startsWith("/api/") || path.equals("/api/system/health")) {
            chain.doFilter(request, response);
            return;
        }
        String token = request.getHeader("X-Auth-Token");
        if (token == null && "GET".equalsIgnoreCase(request.getMethod())) {
            token = request.getParameter("X-Auth-Token");
        }
        byte[] expected = properties.getToken().getBytes(StandardCharsets.UTF_8);
        byte[] actual = token == null ? new byte[0] : token.getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(expected, actual)) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write(objectMapper.writeValueAsString(
                    ApiResponse.fail(ErrorCode.UNAUTHORIZED, "访问令牌缺失或错误")));
            return;
        }
        chain.doFilter(request, response);
    }
}