package com.arenastock.spring.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;

// Configuração do Spring Security.
// ETAPA 4.1: so instala a biblioteca; o comportamento do sistema não muda.
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    // SecurityFilterChain = a "fila de seguranças" que cada pedido atravessa.
    // antes de chegar aos controllers.
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception{
        http
            // Libera TODAS as rotas (temporario). Em 4.3 isto passa a exigir login.
            .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
            // CSRF desligado TEMPORARIAMENTE para o sistema continuar igual.
            // Sera religado em 4.4, quando os fetch() passarem a enviar o token.
            .csrf(csrf -> csrf.disable());
        
        return http.build();
    }
}