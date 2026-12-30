package com.example.ticket;

import java.util.*;
import io.modelcontextprotocol.common.McpTransportContext;
import org.springframework.ai.mcp.customizer.McpServerCustomizer;
import org.springframework.ai.mcp.server.webmvc.transport.WebMvcStreamableServerTransportProvider;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

@SpringBootApplication
public class TicketServer {
    public static void main(String[] args) {
        SpringApplication.run(TicketServer.class, args);
    }

    @Bean InMemoryUserDetailsManager callers() {
        // 本机教学账号分别绑定应用和员工。真实部署使用面向工单服务的短期委托凭证。
        var users = new InMemoryUserDetailsManager();
        for (String app : List.of("desk","office")) {
            for (String employee : List.of("alice","bob")) {
                String login = app + "-" + employee;
                users.createUser(User.withUsername(login).password("{noop}local-" + login)
                    .roles(app.toUpperCase(Locale.ROOT)).build());
            }
        }
        return users;
    }

    @Bean SecurityFilterChain security(HttpSecurity http) throws Exception {
        // 机器接口仅接受后端请求。浏览器通过带 CSRF 保护的 Host 提交。
        return http.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .csrf(c -> c.ignoringRequestMatchers("/mcp", "/drafts/**"))
            .authorizeHttpRequests(a -> a
                .requestMatchers(r -> r.getHeader("Origin") != null ||
                    r.getHeader("Sec-Fetch-Site") != null).denyAll()
                .requestMatchers("/mcp").authenticated()
                .requestMatchers("/drafts/**").hasRole("DESK").anyRequest().denyAll())
            .httpBasic(Customizer.withDefaults()).build();
    }

    @Bean McpServerCustomizer<WebMvcStreamableServerTransportProvider.Builder> identity() {
        // 在 HTTP 请求边界取出已认证的身份，避免依赖异步线程上的 ThreadLocal。
        return builder -> builder.contextExtractor(request -> McpTransportContext.create(
            Map.of("caller", request.principal().orElseThrow().getName())));
    }
}
