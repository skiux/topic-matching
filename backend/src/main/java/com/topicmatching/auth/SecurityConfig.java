package com.topicmatching.auth;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.CsrfConfigurer;
import org.springframework.security.config.annotation.web.configurers.RequestCacheConfigurer;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;

import com.topicmatching.user.Role;

import jakarta.servlet.DispatcherType;

/** Session login with CSRF protection (ADR 0002). Every response is JSON; nothing redirects to a login page. */
@Configuration(proxyBeanMethods = false)
class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, SecurityResponses responses) {
        return http
                .authorizeHttpRequests(requests -> requests
                        // The original request has been authorized already; otherwise its error would turn into a 401
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/actuator/health").permitAll()
                        .requestMatchers("/api/admin/**").hasRole(Role.ADMIN.name())
                        .requestMatchers("/api/teacher/**").hasRole(Role.TEACHER.name())
                        .requestMatchers("/api/student/**").hasRole(Role.STUDENT.name())
                        .anyRequest().authenticated())
                .formLogin(form -> form
                        .loginProcessingUrl("/api/auth/login")
                        .successHandler(responses::loginSucceeded)
                        .failureHandler(responses::loginFailed))
                .logout(logout -> logout
                        .logoutUrl("/api/auth/logout")
                        .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)))
                .csrf(CsrfConfigurer::spa)
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(responses::notLoggedIn)
                        .accessDeniedHandler(responses::accessDenied))
                // Saving the rejected request for a later redirect would open a session for every anonymous request
                .requestCache(RequestCacheConfigurer::disable)
                .build();
    }

    /** Stored hashes name their algorithm, currently {bcrypt}, so it can be changed later (ADR 0002, item 5). */
    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }
}
