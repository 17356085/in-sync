package com.example.demo.config;

import com.example.demo.auth.JwtTokenProvider;
import com.example.demo.auth.JwtTokenProvider.AuthenticatedSession;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;

/**
 * @author 17356
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtTokenProvider jwtTokenProvider;

    public JwtAuthenticationFilter(JwtTokenProvider jwtTokenProvider) {
        this.jwtTokenProvider = jwtTokenProvider;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (SecurityContextHolder.getContext().getAuthentication() == null) {
            String token = getTokenFromRequest(request);
            if (token != null) {
                AuthenticatedSession session = jwtTokenProvider.getAuthenticatedSessionFromToken(token);
                if (session != null) {
                    // 创建认证对象
                    // principal: userId (方便 Controller 直接获取)
                    // credentials: null
                    // authorities: 空列表 (暂时未实现角色)
                    UsernamePasswordAuthenticationToken authentication =
                            new UsernamePasswordAuthenticationToken(session.session().userId(), null,
                                    Collections.emptyList());
                    // Keep the sid and unchanged Session payload internal to the
                    // request; controllers do not need to parse the bearer token again.
                    authentication.setDetails(session);

                    // 设置到 SecurityContext
                    SecurityContextHolder.getContext().setAuthentication(authentication);
                }
            }
        }

        filterChain.doFilter(request, response);
    }

    private String getTokenFromRequest(HttpServletRequest request) {
        String bearerToken = request.getHeader("Authorization");
        if (bearerToken != null && bearerToken.regionMatches(true, 0, "Bearer ", 0, 7)) {
            String token = bearerToken.substring(7).trim();
            if (!token.isEmpty()) {
                return token;
            }
        }
        return null;
    }
}
