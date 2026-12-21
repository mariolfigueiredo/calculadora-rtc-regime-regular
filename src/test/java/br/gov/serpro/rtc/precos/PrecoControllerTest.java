package br.gov.serpro.rtc.precos;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.sun.net.httpserver.HttpServer;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("testes")
class PrecoControllerTest {

    private static final String CALCULADO = """
            {"objetos":[{"nObj":1,"estadoItem":"CALCULADO","tribCalc":
            {"tpRBSN":%d,"tpRBSNDescricao":"Receita bruta","vCBSSN":"1.41","vIBSSN":"0.02"}}]}""";

    /** Faz as vezes da api-simples-nacional. */
    private static HttpServer simples;
    private static volatile String respostaSimples;
    private static volatile int statusSimples;
    private static volatile String pedidoSimples;
    private static volatile String chaveRecebida;

    @Autowired
    private MockMvc mockMvc;

    @DynamicPropertySource
    static void propriedades(DynamicPropertyRegistry registro) throws IOException {
        simples = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        simples.createContext("/", troca -> {
            pedidoSimples = new String(troca.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            chaveRecebida = troca.getRequestHeaders().getFirst("X-API-Key");
            byte[] corpo = respostaSimples.getBytes(StandardCharsets.UTF_8);
            troca.getResponseHeaders().add("Content-Type", "application/json");
            troca.sendResponseHeaders(statusSimples, corpo.length);
            troca.getResponseBody().write(corpo);
            troca.close();
        });
        simples.start();
        registro.add("precos.simples-nacional.url", () -> "http://localhost:" + simples.getAddress().getPort());
        registro.add("precos.simples-nacional.chave", () -> "rtc_teste");
    }

    @AfterAll
    static void parar() {
        simples.stop(0);
    }

    @BeforeEach
    void preparar() {
        respostaSimples = CALCULADO.formatted(1);
        statusSimples = 200;
        pedidoSimples = null;
    }

    private ResultActions calcular(String campos) throws Exception {
        String data = campos.contains("\"data\"") ? "" : "\"data\":\"2027-03-10\",";
        return mockMvc.perform(post("/calculadora/precos").contentType(MediaType.APPLICATION_JSON)
                .content("{" + data + campos + "}"));
    }

    // ─── Regular ──────────────────────────────────────────────────────────────

    @Test
    void regularPorCustoEMargemComIcms() throws Exception {
        calcular("""
                "tipoEmpresa":"REGULAR","formacaoPreco":"CUSTO_E_MARGEM","custo":100,"margem":20,
                "regular":{"aliquotaIcms":18}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.precoSemTributosPorFora").value(161.29)) // 100 / (1 - 18% - 20%)
                .andExpect(jsonPath("$.tributos[?(@.nome=='ICMS')].valor").value(29.03))
                .andExpect(jsonPath("$.tributos[?(@.nome=='CBS')].base").value(132.26))
                .andExpect(jsonPath("$.tributos[?(@.nome=='CBS')].valor").value(13.76))
                .andExpect(jsonPath("$.tributos[?(@.nome=='IBS')].valor").value(0.14))
                .andExpect(jsonPath("$.precoFinal").value(175.19))
                .andExpect(jsonPath("$.lucro").value(32.26))
                .andExpect(jsonPath("$.margemSobrePreco").value(20.0));
    }

    @Test
    void regularComMargemSobreOCusto() throws Exception {
        calcular("""
                "tipoEmpresa":"REGULAR","formacaoPreco":"CUSTO_E_MARGEM","custo":100,"margem":150,
                "tipoMargem":"SOBRE_CUSTO" """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.precoSemTributosPorFora").value(250.0))
                .andExpect(jsonPath("$.precoFinal").value(276.24)) // CBS 26,00 + IBS 0,12 + 0,12 (0,125 ao par)
                .andExpect(jsonPath("$.margemSobreCusto").value(150.0))
                .andExpect(jsonPath("$.avisos", hasItem(containsString("Nenhum ICMS ou ISS"))));
    }

    @Test
    void regularTiraCbsEIbsDoPrecoDefinido() throws Exception {
        calcular("""
                "tipoEmpresa":"REGULAR","formacaoPreco":"PRECO_DEFINIDO","preco":1105,"custo":600""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.precoFinal").value(1105.0))
                .andExpect(jsonPath("$.precoSemTributosPorFora").value(1000.0))
                .andExpect(jsonPath("$.totalTributos").value(105.0))
                .andExpect(jsonPath("$.lucro").value(400.0));
    }

    @ParameterizedTest
    @CsvSource({ "0.05,0", "9.99,18", "99.90,18", "1234.57,5", "19999.99,20.5" })
    void regularFechaComOPrecoDefinidoNoMaximoPorUmCentavo(String preco, String icms) throws Exception {
        calcular("""
                "tipoEmpresa":"REGULAR","formacaoPreco":"PRECO_DEFINIDO","preco":%s,
                "regular":{"aliquotaIcms":%s}""".formatted(preco, icms))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.precoFinal").value(
                        org.hamcrest.Matchers.closeTo(Double.parseDouble(preco), 0.0101)))
                .andExpect(jsonPath("$.lucro").doesNotExist());
    }

    @Test
    void regularSomaCbsEIbsQuandoOPrecoNaoInclui() throws Exception {
        calcular("""
                "tipoEmpresa":"REGULAR","formacaoPreco":"PRECO_DEFINIDO","preco":1000,"precoIncluiCbsIbs":false""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.precoFinal").value(1105.0));
    }

    @Test
    void regularAplicaAReducaoDaClassificacao() throws Exception {
        calcular("""
                "tipoEmpresa":"REGULAR","formacaoPreco":"PRECO_DEFINIDO","preco":1200,"precoIncluiCbsIbs":false,
                "nbs":"122011200","cClassTrib":"200028" """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tributos[?(@.nome=='CBS')].aliquota").value(4.16)) // 10,4% com redução de 60%
                .andExpect(jsonPath("$.tributos[?(@.nome=='CBS')].valor").value(49.92));
    }

    @ParameterizedTest
    @CsvSource({ "REGULAR", "SIMPLES_NACIONAL" })
    void recusaProdutoComImpostoSeletivo(String tipo) throws Exception {
        calcular("""
                "tipoEmpresa":"%s","formacaoPreco":"PRECO_DEFINIDO","preco":10,"ncm":"22030000",
                "simples":{"receitaBruta12Meses":500000,"atividade":"01"}""".formatted(tipo))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail", containsString("Imposto Seletivo")));
    }

    @Test
    void exigeAAliquotaDaCbsEm2028() throws Exception {
        String campos = """
                "data":"2028-03-10","tipoEmpresa":"REGULAR","formacaoPreco":"PRECO_DEFINIDO","preco":1000""";
        calcular(campos).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail", containsString("regular.aliquotaCbs")));
        calcular(campos + ",\"regular\":{\"aliquotaCbs\":10}").andExpect(status().isOk());
    }

    // ─── Simples Nacional ─────────────────────────────────────────────────────

    @Test
    void simplesPorCustoEMargem() throws Exception {
        calcular("""
                "tipoEmpresa":"SIMPLES_NACIONAL","formacaoPreco":"CUSTO_E_MARGEM","custo":100,"margem":20,
                "simples":{"receitaBruta12Meses":500000,"atividade":"01"}""")
                .andExpect(status().isOk())
                // DAS (500.000 × 9,5% - 13.860) / 500.000 = 6,728%; 100 / (1 - 6,728% - 20%)
                .andExpect(jsonPath("$.simples.aliquotaEfetivaDas").value(6.728))
                .andExpect(jsonPath("$.precoFinal").value(136.48))
                .andExpect(jsonPath("$.precoSemTributosPorFora").value(136.48))
                .andExpect(jsonPath("$.margemSobrePreco").value(20.0))
                .andExpect(jsonPath("$.tributos[?(@.nome=='CBS')].valor").value(1.41))
                .andExpect(jsonPath("$.simples.cbsDocumentoFiscal").value(1.41));
        org.assertj.core.api.Assertions.assertThat(pedidoSimples)
                .contains("\"tpDoc\":\"55\"", "\"baseCalculo\":\"136.48\"", "\"pCBSSN\":\"1.0314024");
    }

    @ParameterizedTest
    @CsvSource({ "139999.99,V", "140000,III" })
    void fatorRDecideOAnexoDaAtividade09(String folha, String anexo) throws Exception {
        calcular("""
                "tipoEmpresa":"SIMPLES_NACIONAL","formacaoPreco":"PRECO_DEFINIDO","preco":1000,
                "simples":{"receitaBruta12Meses":500000,"atividade":"09","folha12Meses":%s}""".formatted(folha))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.simples.anexo").value(anexo));
    }

    @Test
    void atividadeComIcmsNoLugarDoIss() throws Exception {
        calcular("""
                "tipoEmpresa":"SIMPLES_NACIONAL","formacaoPreco":"PRECO_DEFINIDO","preco":1000,
                "simples":{"receitaBruta12Meses":100000,"atividade":"05"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tributos[?(@.nome=='ISS')]").isEmpty())
                .andExpect(jsonPath("$.tributos[?(@.nome=='ICMS')].aliquota").value(1.36)) // 4% × 34%
                .andExpect(jsonPath("$.simples.aliquotaEfetivaDas").value(5.35)); // 6% × 66,5% + 1,36%
    }

    @Test
    void recusaClassificacaoComTratamentoProprioNoSimples() throws Exception {
        respostaSimples = CALCULADO.formatted(3);
        calcularSimples().andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail", containsString("tratamento próprio")));
    }

    @Test
    void mostraOErroDaCalculadoraDoSimples() throws Exception {
        respostaSimples = """
                {"objetos":[{"nObj":1,"estadoItem":"INCONSISTENCIA_ENTRADA","erros":[{"detail":"NCM inexistente"}]}]}""";
        calcularSimples().andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail", containsString("NCM inexistente")));
    }

    @Test
    void avisaQuandoACalculadoraDoSimplesFalha() throws Exception {
        statusSimples = 500;
        calcularSimples().andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.detail", containsString("api-simples-nacional")));
    }

    @Test
    void enviaAChaveDeAcessoAoSimplesEAvisaSeForRecusada() throws Exception {
        calcularSimples().andExpect(status().isOk());
        org.assertj.core.api.Assertions.assertThat(chaveRecebida).isEqualTo("rtc_teste");
        statusSimples = 401;
        calcularSimples().andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.detail", containsString("PRECOS_SIMPLES_NACIONAL_CHAVE")));
    }

    private ResultActions calcularSimples() throws Exception {
        return calcular("""
                "tipoEmpresa":"SIMPLES_NACIONAL","formacaoPreco":"PRECO_DEFINIDO","preco":1000,
                "simples":{"receitaBruta12Meses":500000,"atividade":"01"}""");
    }

    // ─── Validação ────────────────────────────────────────────────────────────

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "\"data\":\"2026-12-21\",\"tipoEmpresa\":\"REGULAR\",\"formacaoPreco\":\"PRECO_DEFINIDO\",\"preco\":10|2027 e 2028",
            "\"tipoEmpresa\":\"REGULAR\",\"formacaoPreco\":\"PRECO_DEFINIDO\"|Informe o preço",
            "\"tipoEmpresa\":\"REGULAR\",\"formacaoPreco\":\"CUSTO_E_MARGEM\",\"custo\":10|a margem",
            "\"tipoEmpresa\":\"REGULAR\",\"formacaoPreco\":\"CUSTO_E_MARGEM\",\"custo\":10,\"margem\":100|100% do preço",
            "\"tipoEmpresa\":\"SIMPLES_NACIONAL\",\"formacaoPreco\":\"PRECO_DEFINIDO\",\"preco\":10|dados do Simples",
            "\"tipoEmpresa\":\"SIMPLES_NACIONAL\",\"formacaoPreco\":\"PRECO_DEFINIDO\",\"preco\":10,\"simples\":{\"receitaBruta12Meses\":3600000.01,\"atividade\":\"01\"}|3,6 milhões",
            "\"tipoEmpresa\":\"SIMPLES_NACIONAL\",\"formacaoPreco\":\"PRECO_DEFINIDO\",\"preco\":10,\"simples\":{\"receitaBruta12Meses\":10,\"atividade\":\"90\"}|Atividade 90",
            "\"tipoEmpresa\":\"SIMPLES_NACIONAL\",\"formacaoPreco\":\"PRECO_DEFINIDO\",\"preco\":10,\"simples\":{\"receitaBruta12Meses\":10,\"atividade\":\"09\"}|folha de salários" })
    void explicaOQueFalta(String campos, String mensagem) throws Exception {
        calcular(campos).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail", containsString(mensagem)));
    }
}
