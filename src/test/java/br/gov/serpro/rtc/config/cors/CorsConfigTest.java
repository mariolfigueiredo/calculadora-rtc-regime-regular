package br.gov.serpro.rtc.config.cors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN;
import static org.springframework.http.HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS;
import static org.springframework.http.HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD;
import static org.springframework.http.HttpHeaders.ORIGIN;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@SpringBootTest(properties = "app.cors.allowed-origins=https://painel.exemplo.com.br, http://localhost:5500")
@AutoConfigureMockMvc
@ActiveProfiles("testes")
class CorsConfigTest {

    private static final String PERMITIDA = "https://painel.exemplo.com.br";
    private static final String OUTRA = "https://outro.exemplo.com.br";
    private static final String VERSAO = "/calculadora/dados-abertos/versao";

    @Autowired
    private MockMvc mockMvc;

    private ResultActions consultaPrevia(String origem) throws Exception {
        return mockMvc.perform(options(CorsConfig.CAMINHO).header(ORIGIN, origem)
                .header(ACCESS_CONTROL_REQUEST_METHOD, "POST")
                .header(ACCESS_CONTROL_REQUEST_HEADERS, "content-type"));
    }

    @Test
    void aceitaAConsultaPreviaDasOrigensInformadas() throws Exception {
        for (String origem : List.of(PERMITIDA, "http://localhost:5500")) {
            consultaPrevia(origem).andExpect(status().isOk())
                    .andExpect(header().string(ACCESS_CONTROL_ALLOW_ORIGIN, origem));
        }
    }

    @Test
    void recusaOrigemNaoInformada() throws Exception {
        consultaPrevia(OUTRA).andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    /** O painel precisa ler também a mensagem de erro do cálculo. */
    @Test
    void respostasDoCalculoPodemSerLidasPelaOrigemInformada() throws Exception {
        String campos = "\"tipoEmpresa\":\"REGULAR\",\"formacaoPreco\":\"PRECO_DEFINIDO\",\"preco\":1000";
        mockMvc.perform(post(CorsConfig.CAMINHO).header(ORIGIN, PERMITIDA).contentType(MediaType.APPLICATION_JSON)
                .content("{\"data\":\"2027-03-10\"," + campos + "}")).andExpect(status().isOk())
                .andExpect(header().string(ACCESS_CONTROL_ALLOW_ORIGIN, PERMITIDA));
        mockMvc.perform(post(CorsConfig.CAMINHO).header(ORIGIN, PERMITIDA).contentType(MediaType.APPLICATION_JSON)
                .content("{\"data\":\"2026-03-10\"," + campos + "}")).andExpect(status().isUnprocessableContent())
                .andExpect(header().string(ACCESS_CONTROL_ALLOW_ORIGIN, PERMITIDA));
    }

    @Test
    void naoMudaOsOutrosEndpoints() throws Exception {
        mockMvc.perform(get(VERSAO).header(ORIGIN, OUTRA)).andExpect(status().isOk())
                .andExpect(header().doesNotExist(ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    @Test
    void semOrigemInformadaNadaEhRegistrado() {
        for (List<String> vazia : List.of(List.<String>of(), List.of(" "))) {
            var source = (UrlBasedCorsConfigurationSource) new CorsConfig().corsConfigurationSource(vazia);
            assertThat(source.getCorsConfigurations()).isEmpty();
        }
    }
}
