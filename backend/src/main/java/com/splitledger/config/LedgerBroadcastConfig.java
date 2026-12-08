package com.splitledger.config;

import com.splitledger.ledger.LedgerStreamService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class LedgerBroadcastConfig implements WebMvcConfigurer {

    private static final Pattern GROUP_MUTATION = Pattern.compile("^/api/v1/groups/(\\d+)/.*$");
    private final LedgerStreamService streamService;

    public LedgerBroadcastConfig(LedgerStreamService streamService) {
        this.streamService = streamService;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public void afterCompletion(
                    HttpServletRequest request,
                    HttpServletResponse response,
                    Object handler,
                    Exception ex) {
                if (ex != null || response.getStatus() >= 400) {
                    return;
                }
                String method = request.getMethod();
                if (!"POST".equals(method) && !"DELETE".equals(method)) {
                    return;
                }
                Matcher m = GROUP_MUTATION.matcher(request.getRequestURI());
                if (m.matches()) {
                    Long groupId = Long.valueOf(m.group(1));
                    streamService.publish(groupId, method);
                }
            }
        }).addPathPatterns("/api/v1/groups/**");
    }
}
