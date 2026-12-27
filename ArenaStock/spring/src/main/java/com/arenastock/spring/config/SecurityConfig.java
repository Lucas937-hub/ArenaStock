package com.arenastock.spring.config;

import com.arenastock.spring.model.Usuario;
import com.arenastock.spring.repository.UsuarioRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

// ETAPA 4.3: nega por padrao; tudo exige login.
@Configuration
@EnableWebSecurity
public class SecurityConfig {

        @Bean
        public SecurityFilterChain securityFilterChain(HttpSecurity http, UsuarioRepository usuarioRepository)
                        throws Exception {
                http
                                // NEGAR POR PADRAO: tudo exige login, exceto o que e publico de proposito.
                                .authorizeHttpRequests(auth -> auth
                                                .requestMatchers("/login", "/cadastro-usuario", "/error").permitAll()
                                                .requestMatchers("/css/**", "/js/**", "/images/**", "/favicon.ico")
                                                .permitAll()
                                                .anyRequest().authenticated())

                                // Quem nao esta logado: paginas redirecionam para /login (padrao do formLogin);
                                // rotas /api/** recebem 401, sem HTML.
                                .exceptionHandling(ex -> ex
                                                .defaultAuthenticationEntryPointFor(
                                                                new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED),
                                                                request -> request.getRequestURI().startsWith("/api/")))
                                .formLogin(form -> form
                                                .loginPage("/login") // usa a NOSSA tela de login
                                                .loginProcessingUrl("/login") // o POST /login e tratado pelo Spring
                                                                              // Security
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
                                                // TEMPORARIO (ate o 4.5): manter o logout por GET, usado pelos links
                                                // "Sair"
                                                .logoutRequestMatcher(request -> "GET".equals(request.getMethod())
                                                                && "/logout".equals(request.getRequestURI()))
                                                .logoutSuccessUrl("/login")
                                                .permitAll());

                // Em 4.4 ele passa a ser POST.

                return http.build();
        }
}