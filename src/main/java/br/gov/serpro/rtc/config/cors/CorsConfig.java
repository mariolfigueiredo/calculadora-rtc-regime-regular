/*
 * Versão de Homologação/Testes
 */
package br.gov.serpro.rtc.config.cors;

import java.time.Duration;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Libera o cálculo de preço para telas publicadas em outro endereço, como o
 * Dashboard Gerenciador. O bean é usado pela {@code SecurityFilterChain} (via
 * {@code http.cors(...)}).
 *
 * <p>Vale só para {@value #CAMINHO}: com uma origem registrada, o Spring responde
 * 403 às demais, e isso não pode atingir quem já usa os outros endpoints. Sem
 * origem informada, nada é registrado e a aplicação responde como antes.
 */
@Configuration
public class CorsConfig {

    /** Relativo ao context path ({@code /api}). */
    static final String CAMINHO = "/calculadora/precos";

    /**
     * @param origens origens exatas permitidas, com protocolo e porta (ex.:
     *                {@code https://painel.empresa.com.br}). Não use {@code "*"}.
     */
    @Bean
    CorsConfigurationSource corsConfigurationSource(@Value("${app.cors.allowed-origins:}") List<String> origens) {
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        List<String> informadas = origens.stream().map(String::trim).filter(o -> !o.isEmpty()).toList();
        if (!informadas.isEmpty()) {
            CorsConfiguration config = new CorsConfiguration();
            config.setAllowedOrigins(informadas);
            config.setAllowedMethods(List.of("POST"));
            config.setAllowedHeaders(List.of(HttpHeaders.CONTENT_TYPE));
            config.setAllowCredentials(false);
            config.setMaxAge(Duration.ofHours(1));
            source.registerCorsConfiguration(CAMINHO, config);
        }
        return source;
    }
}
