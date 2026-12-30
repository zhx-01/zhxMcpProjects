package com.example.desk;

import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
class DeskSecurity {
    @Bean InMemoryUserDetailsManager employees() {
        return new InMemoryUserDetailsManager(
            User.withUsername("alice").password("{noop}demo-alice").roles("STAFF").build(),
            User.withUsername("bob").password("{noop}demo-bob").roles("STAFF").build());
    }

    @Bean SecurityFilterChain web(HttpSecurity http) throws Exception {
        return http.authorizeHttpRequests(a -> a.anyRequest().authenticated())
            // 登录成功后返回原先访问的页面，直接登录则进入首页。
            .formLogin(f -> f.defaultSuccessUrl("/", false))
            .logout(l -> l.logoutSuccessUrl("/login")).build();
    }
}
