package br.gov.serpro.rtc.config.security;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON_VALUE;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Identifica quem chama pela chave no cabeçalho {@code X-API-Key} e responde
 * 401 às rotas protegidas quando ela falta ou não vale. Não é um bean, para o
 * Spring Boot não registrá-lo também fora da cadeia de segurança.
 */
@Slf4j
@RequiredArgsConstructor
class ChaveAcessoFilter extends OncePerRequestFilter implements AuthenticationEntryPoint {

    static final String CABECALHO = "X-API-Key";

    private final ChavesAcesso chaves;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String chave = request.getHeader(CABECALHO);
        if (chave != null) {
            dono(chave).ifPresent(nome -> {
                SecurityContext contexto = SecurityContextHolder.createEmptyContext();
                contexto.setAuthentication(new PreAuthenticatedAuthenticationToken(nome, null, List.of()));
                SecurityContextHolder.setContext(contexto);
            });
        }
        chain.doFilter(request, response);
    }

    /** Se o arquivo de chaves não puder ser lido, ninguém entra. */
    private Optional<String> dono(String chave) {
        try {
            return chaves.dono(chave);
        } catch (IOException | IllegalArgumentException e) {
            log.error("Arquivo de chaves de acesso ilegível: {}", e.toString());
            return Optional.empty();
        }
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException e)
            throws IOException {
        String detalhe = request.getHeader(CABECALHO) == null
                ? "Informe sua chave de acesso no cabeçalho " + CABECALHO + "."
                : "Chave de acesso inválida ou revogada.";
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setHeader("WWW-Authenticate", "ApiKey");
        response.setContentType(APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(UTF_8);
        response.getWriter().write("""
                {"title":"Acesso não autorizado","status":401,"detail":"%s"}""".formatted(detalhe));
    }
}
