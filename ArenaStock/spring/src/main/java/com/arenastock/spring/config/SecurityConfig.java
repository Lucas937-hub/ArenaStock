package com.arenastock.spring.config;

import com.arenastock.spring.model.Usuario;
import com.arenastock.spring.repository.UsuarioRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpMethod;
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
                                                // PUBLICO
                                                .requestMatchers("/login", "/cadastro-usuario", "/error").permitAll()
                                                .requestMatchers("/css/**", "/js/**", "/images/**", "/favicon.ico")
                                                .permitAll()

                                                // PERMISSOES POR CARGO (matriz do Passo 5)
                                                // Somente ADMINISTRADOR: auditoria
                                                .requestMatchers("/auditoria", "/api/auditoria/**")
                                                .hasRole("ADMINISTRADOR")
                                                // GERENTE e ADMINISTRADOR: excluir produto, criar e excluir categoria
                                                .requestMatchers(HttpMethod.DELETE, "/api/produtos/**")
                                                .hasAnyRole("GERENTE", "ADMINISTRADOR")
                                                .requestMatchers(HttpMethod.POST, "/api/categorias/**")
                                                .hasAnyRole("GERENTE", "ADMINISTRADOR")
                                                .requestMatchers(HttpMethod.DELETE, "/api/categorias/**")
                                                .hasAnyRole("GERENTE", "ADMINISTRADOR")

                                                // TODO O RESTO: qualquer usuario logado
                                                // (ver tudo, registrar movimentacao, criar e editar produto)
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
                                                // POST /logout: com o CSRF ligado, o Spring exige o token neste pedido.
                                                .logoutUrl("/logout")
                                                .logoutSuccessUrl("/login")
                                                .permitAll());

                // Em 4.4 ele passa a ser POST.

                return http.build();
        }
}