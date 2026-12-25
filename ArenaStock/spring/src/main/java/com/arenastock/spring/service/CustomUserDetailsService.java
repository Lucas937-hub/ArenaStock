package com.arenastock.spring.service;

import com.arenastock.spring.model.Usuario;
import com.arenastock.spring.repository.UsuarioRepository;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class CustomUserDetailsService implements UserDetailsService {

    private final UsuarioRepository usuarioRepository;

    public CustomUserDetailsService(UsuarioRepository usuarioRepository) {
        this.usuarioRepository = usuarioRepository;
    }

    // O Spring chama este metodo durante o login, passando o login digitado.
    @Override
    public UserDetails loadUserByUsername(String login) throws UsernameNotFoundException {
        Usuario usuario = usuarioRepository.findByLogin(login)
                .orElseThrow(() -> new UsernameNotFoundException("Login ou senha invalidos"));

        // password(): o HASH BCrypt guardado no banco (o Spring compara sozinho).
        // roles(): o cargo vira um "papel" (ADMINISTRADOR -> ROLE_ADMINISTRADOR),
        // que sera usado no Passo 5 para as permissoes.
        return User.withUsername(usuario.getLogin())
                .password(usuario.getSenha())
                .roles(usuario.getCargo())
                .build();
    }
}