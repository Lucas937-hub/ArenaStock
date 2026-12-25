package com.arenastock.spring.config;

import com.arenastock.spring.model.Usuario;
import com.arenastock.spring.repository.UsuarioRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;

// ETAPA 4.2: o login passa a ser feito pelo Spring Security.
// As rotas continuam liberadas; iso muda na etapa 4.3.
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, UsuarioRepository usuarioRepository)
            throws Exception {
        http
                // Libera TODAS as rotas (temporario). Em 4.3 isto passa a exigir login.
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                // CSRF desligado TEMPORARIAMENTE. Sera religado em 4.4.
                .csrf(csrf -> csrf.disable())
                .formLogin(form -> form
                        .loginPage("/login") // usa a NOSSA tela de login
                        .loginProcessingUrl("/login") // o POST /login e tratado pelo Spring Security
                        .usernameParameter("login") // nome do campo no formulario
                        .passwordParameter("senha") // nome do campo no formulario
                        .successHandler((request, response, authentication) -> {
                            // Mantem a sessao que os controllers atuais esperam.
                            Usuario usuario = usuarioRepository
                                    .findByLogin(authentication.getName())
                                    .orElseThrow();
                            request.getSession().setAttribute("usuarioLogado", usuario);
                            response.sendRedirect(request.getContextPath() + "/dashboard");
                        })
                        .failureUrl("/login?erro") // login.html ja mostra a mensagem com ?erro
                        .permitAll())
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .logoutSuccessUrl("/login")
                        .permitAll());
        // Obs.: o logout por GET so funciona porque o CSRF esta desligado.
        // Em 4.4 ele passa a ser POST.

        return http.build();
    }
}