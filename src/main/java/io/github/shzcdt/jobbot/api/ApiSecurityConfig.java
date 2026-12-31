package io.github.shzcdt.jobbot.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.introspection.OpaqueTokenIntrospector;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;

@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
class ApiSecurityConfig {

    @Bean
    OpaqueTokenIntrospector localTokenIntrospector(LocalApiCredentials properties) {
        return new LocalTokenIntrospector(properties);
    }

    @Bean
    SecurityFilterChain jobbotSecurity(HttpSecurity http, ObjectMapper mapper) throws Exception {
        var bearerEntryPoint = new BearerTokenAuthenticationEntryPoint();
        AuthenticationEntryPoint authentication = (request, response, error) -> {
            bearerEntryPoint.commence(request, response, error);
            writeProblem(response, mapper, HttpStatus.UNAUTHORIZED, "A valid bearer credential is required");
        };
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/prometheus",
                                "/v3/api-docs", "/v3/api-docs/**", "/v3/api-docs.yaml",
                                "/swagger-ui.html", "/swagger-ui/**").permitAll()
                        .requestMatchers("/api/v1/ops/**").hasRole("OPERATOR")
                        .requestMatchers("/api/v1/**").hasRole("MEMBER")
                        .anyRequest().denyAll())
                .oauth2ResourceServer(resource -> resource.opaqueToken(Customizer.withDefaults())
                        .authenticationEntryPoint(authentication))
                .exceptionHandling(errors -> errors.authenticationEntryPoint(authentication)
                        .accessDeniedHandler((request, response, error) ->
                                writeProblem(response, mapper, HttpStatus.FORBIDDEN, "This operation is forbidden")))
                .build();
    }

    private void writeProblem(HttpServletResponse response, ObjectMapper mapper, HttpStatus status,
                              String detail) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        mapper.writeValue(response.getOutputStream(), ProblemDetail.forStatusAndDetail(status, detail));
    }
}
