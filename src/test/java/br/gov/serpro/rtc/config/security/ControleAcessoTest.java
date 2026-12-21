package br.gov.serpro.rtc.config.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("testes")
class ControleAcessoTest {

    private static final String ROTA = "/calculadora/dados-abertos/versao";

    @TempDir
    private static Path pasta;
    private static Path arquivo;

    @Autowired
    private MockMvc mockMvc;

    private ChavesAcesso chaves;

    @DynamicPropertySource
    static void propriedades(DynamicPropertyRegistry registro) {
        arquivo = pasta.resolve("acessos.properties");
        registro.add("acesso.exigir-chave", () -> true);
        registro.add("acesso.arquivo", () -> arquivo.toString());
    }

    @BeforeEach
    void preparar() throws IOException {
        Files.deleteIfExists(arquivo);
        chaves = new ChavesAcesso(arquivo);
    }

    @Test
    void semChaveRecusa() throws Exception {
        mockMvc.perform(get(ROTA)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Informe sua chave de acesso no cabeçalho X-API-Key."));
    }

    @Test
    void rotaDesconhecidaTambemExigeChave() throws Exception {
        mockMvc.perform(get("/nao-existe")).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "rtc_errada" })
    void chaveInvalidaRecusa(String chave) throws Exception {
        chaves.criar("Loja");
        mockMvc.perform(get(ROTA).header("X-API-Key", chave)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Chave de acesso inválida ou revogada."));
    }

    @Test
    void chaveValeAteSerRevogadaSemReiniciar() throws Exception {
        String loja = chaves.criar("Loja São João");
        String contador = chaves.criar("contador");
        mockMvc.perform(get(ROTA).header("X-API-Key", loja)).andExpect(status().isOk());

        chaves.revogar("Loja São João");

        mockMvc.perform(get(ROTA).header("X-API-Key", loja)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(ROTA).header("X-API-Key", contador)).andExpect(status().isOk());
    }

    @Test
    void arquivoIlegivelNaoLiberaNinguem() throws Exception {
        String chave = chaves.criar("Loja");
        Files.writeString(arquivo, "\\uZZZZ");
        mockMvc.perform(get(ROTA).header("X-API-Key", chave)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = { "/swagger-ui/index.html", "/api-docs", "/precos.html" })
    void paginasAbremSemChave(String rota) throws Exception {
        mockMvc.perform(get(rota)).andExpect(status().isOk());
    }

    @Test
    void swaggerSabePedirAChave() throws Exception {
        mockMvc.perform(get("/api-docs")).andExpect(jsonPath("$.info.title").isNotEmpty())
                .andExpect(jsonPath("$.components.securitySchemes.ChaveDeAcesso.name").value("X-API-Key"));
    }

    @Test
    void arquivoGuardaSoOHash() throws Exception {
        assertThat(Files.readString(gravarChave())).contains("=Loja").doesNotContain("rtc_");
    }

    private Path gravarChave() throws IOException {
        chaves.criar("Loja");
        return arquivo;
    }

    @Test
    void comandosCriamListamERevogam() {
        assertThat(comando("chave", "criar", "Loja", "Centro")).startsWith("0 Chave de \"Loja Centro\": rtc_");
        assertThat(comando("chave", "criar", "Loja", "Centro")).startsWith("1 Já existe");
        assertThat(comando("chave", "listar")).isEqualTo("0 Loja Centro");
        assertThat(comando("chave", "revogar", "Loja", "Centro")).startsWith("0 ");
        assertThat(comando("chave", "revogar", "Loja", "Centro")).startsWith("1 Não existe");
        assertThat(comando("chave", "criar", "a=b")).startsWith("1 Use no nome");
        assertThat(comando("chave", "criar")).startsWith("1 Uso:");
    }

    private String comando(String... args) {
        ByteArrayOutputStream saida = new ByteArrayOutputStream();
        int codigo = ComandoChave.executar(args, chaves, new PrintStream(saida, true, StandardCharsets.UTF_8));
        return codigo + " " + saida.toString(StandardCharsets.UTF_8).strip();
    }
}
