/*
 * Versão de Homologação/Testes
 */
package br.gov.serpro.rtc.config.security;

import static org.springframework.security.config.Customizer.withDefaults;
import static org.springframework.security.config.http.SessionCreationPolicy.STATELESS;

import java.io.IOException;
import java.nio.file.Path;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer.FrameOptionsConfig;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeIn;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import jakarta.servlet.DispatcherType;
import lombok.extern.slf4j.Slf4j;

/**
 * Configura a cadeia de segurança HTTP da aplicação com sessão stateless. Toda
 * rota exige chave de acesso, exceto as listadas em {@link #ROTAS_LIVRES}. A
 * exigência só é desligada por {@code acesso.exigir-chave=false}, para uso no
 * próprio computador.
 */
@Slf4j
@Configuration
@EnableWebSecurity
@SecurityScheme(name = WebSecurityConfig.ESQUEMA, type = SecuritySchemeType.APIKEY, in = SecuritySchemeIn.HEADER,
        paramName = ChaveAcessoFilter.CABECALHO)
@OpenAPIDefinition(info = @Info(title = "Calculadora de Tributos", version = "v0"),
        security = @SecurityRequirement(name = WebSecurityConfig.ESQUEMA))
public class WebSecurityConfig {

    static final String ESQUEMA = "ChaveDeAcesso";

    /** Páginas e documentação, que não calculam nada, e o teste de funcionamento usado pela hospedagem. */
    private static final String[] ROTAS_LIVRES = { "/", "/precos.html", "/swagger-ui.html", "/swagger-ui/**",
            "/api-docs/**", "/health" };

    private final boolean exigirChave;
    private final ChavesAcesso chaves;

    WebSecurityConfig(@Value("${acesso.exigir-chave:true}") boolean exigirChave,
            @Value("${acesso.arquivo:" + ChavesAcesso.ARQUIVO_PADRAO + "}") Path arquivo) throws IOException {
        this.exigirChave = exigirChave;
        this.chaves = new ChavesAcesso(arquivo);
        if (!exigirChave) {
            log.warn("Acesso liberado sem chave (acesso.exigir-chave=false). Não publique a aplicação assim.");
        } else if (chaves.nomes().isEmpty()) {
            log.warn("Nenhuma chave de acesso em {}: os cálculos responderão 401. Crie uma com o comando "
                    + "\"chave criar NOME\" (ver docs/acesso.md).", arquivo);
        }
    }

    @Bean
    SecurityFilterChain localFilterChain(HttpSecurity http) throws Exception {
        ChaveAcessoFilter filtro = new ChaveAcessoFilter(chaves);
        return http
            .securityMatcher("/**")
            // necessario para colocar o Swagger dentro de um frame no frontend do portal da RTC
            .headers(headers -> headers.frameOptions(FrameOptionsConfig::sameOrigin))
            .cors(withDefaults())
            .formLogin(AbstractHttpConfigurer::disable)
            .logout(AbstractHttpConfigurer::disable)
            .csrf(AbstractHttpConfigurer::disable)
            .httpBasic(AbstractHttpConfigurer::disable)
            .anonymous(AbstractHttpConfigurer::disable)
            .sessionManagement(configurer -> configurer.sessionCreationPolicy(STATELESS))
            .addFilterBefore(filtro, AuthorizationFilter.class)
            .exceptionHandling(configurer -> configurer.authenticationEntryPoint(filtro))
            .authorizeHttpRequests(configurer -> {
                if (exigirChave) {
                    // O despacho de erro vem depois da autorização: sem liberá-lo, todo erro viraria 401.
                    configurer.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                            .requestMatchers(ROTAS_LIVRES).permitAll()
                            .anyRequest().authenticated();
                } else {
                    configurer.anyRequest().permitAll();
                }
            })
            .build();
    }

}