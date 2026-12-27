package com.kairos.share.ratelimit;

import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

import java.io.IOException;
import java.time.Duration;
import java.util.List;

/** Limits how often each user, or each IP address in the public routes, can call the API. */
@Slf4j
public class RateLimitFilter extends OncePerRequestFilter {

    private final List<Rule> rules;
    private final RateLimiter rateLimiter;
    private final MeterRegistry meterRegistry;
    private final HandlerExceptionResolver exceptionResolver;

    public RateLimitFilter(RateLimitProperties properties, RateLimiter rateLimiter, MeterRegistry meterRegistry,
                           HandlerExceptionResolver exceptionResolver) {
        this.rules = List.of(
                Rule.of("auth", null, "/auth/**", properties.auth(), true),
                Rule.of("search", HttpMethod.POST, "/sources/search", properties.search(), false),
                Rule.of("upload", HttpMethod.POST, "/sources", properties.upload(), false),
                Rule.of("upload", HttpMethod.POST, "/sources/*/retry", properties.upload(), false),
                Rule.of("read", null, "/**", properties.read(), false)
        );
        this.rateLimiter = rateLimiter;
        this.meterRegistry = meterRegistry;
        this.exceptionResolver = exceptionResolver;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Rule rule = rules.stream().filter(candidate -> candidate.matches(request)).findFirst().orElseThrow();
        String caller = rule.byAddress() ? request.getRemoteAddr() : authenticatedUser();
        if (caller == null) {
            chain.doFilter(request, response);
            return;
        }

        Duration wait = rateLimiter.tryAcquire(rule.policyName() + ":" + caller, rule.policy());
        if (wait.isZero()) {
            chain.doFilter(request, response);
            return;
        }

        meterRegistry.counter("kairos.rate.limit.rejected", "policy", rule.policyName(), "endpoint", rule.pattern())
                .increment();
        log.warn("Rate limit exceeded. policy={} endpoint={}", rule.policyName(), rule.pattern());
        exceptionResolver.resolveException(request, response, null, new RateLimitExceededException(wait));
    }

    private static String authenticatedUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        boolean authenticated = authentication != null && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken);
        return authenticated ? authentication.getName() : null;
    }

    private record Rule(String policyName, RequestMatcher matcher, String pattern, RateLimitPolicy policy,
                        boolean byAddress) {

        /** @param method null for every method */
        static Rule of(String policyName, HttpMethod method, String pattern, RateLimitPolicy policy, boolean byAddress) {
            return new Rule(policyName, PathPatternRequestMatcher.withDefaults().matcher(method, pattern), pattern,
                    policy, byAddress);
        }

        boolean matches(HttpServletRequest request) {
            return matcher.matches(request);
        }
    }
}
