package br.gov.serpro.rtc.classificacao;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import br.gov.serpro.rtc.classificacao.ClassificacaoNcmOutput.Classificacao;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("testes")
class ClassificacaoNcmControllerTest {

    private static final String URL = "/calculadora/ncm/classificacoes";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ClassificacaoNcmService service;

    private ResultActions consultar(String ncm) throws Exception {
        return mockMvc.perform(get(URL).param("ncm", ncm).param("data", "2027-01-15"));
    }

    private ResultActions enviar(String corpo) throws Exception {
        return mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(corpo));
    }

    @Test
    void umaOpcaoTrazAnexoEReducao() throws Exception {
        consultar("02011000")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.produtos[0].resultado").value("UMA_OPCAO"))
                .andExpect(jsonPath("$.produtos[0].opcoes", hasSize(1)))
                .andExpect(jsonPath("$.produtos[0].opcoes[0].cClassTrib").value("200003"))
                .andExpect(jsonPath("$.produtos[0].opcoes[0].cst").value("200"))
                .andExpect(jsonPath("$.produtos[0].opcoes[0].percentualReducaoCbs").value(100.0))
                .andExpect(jsonPath("$.produtos[0].opcoes[0].percentualReducaoIbs").value(100.0))
                .andExpect(jsonPath("$.produtos[0].opcoes[0].itens[0].anexo").value("I"))
                .andExpect(jsonPath("$.produtos[0].opcoes[0].itens[0].item").value("19"))
                .andExpect(jsonPath("$.regraGeral.cClassTrib").value("000001"));
    }

    @Test
    void variasOpcoesSaoTodasDevolvidasSemRepetirItens() throws Exception {
        // bengalas: Anexo V na venda comum e na venda a órgão público
        consultar("66020000")
                .andExpect(jsonPath("$.produtos[0].resultado").value("VARIAS_OPCOES"))
                .andExpect(jsonPath("$.produtos[0].opcoes[*].cClassTrib", contains("200008", "200031")));
        // há uma linha por exceção na base; o item aparece uma vez só
        consultar("03028990")
                .andExpect(jsonPath("$.produtos[0].opcoes[0].itens", hasSize(1)));
    }

    @ParameterizedTest
    @CsvSource({
            "03021100, NAO_LISTADO",      // salmonídeo: exceção do item 20 do Anexo I
            "22030000, NAO_LISTADO",      // cerveja: só tem vínculos do Imposto Seletivo
            "99999999, NCM_NAO_ENCONTRADO",
            "1006, NCM_INVALIDO",
            "abc, NCM_INVALIDO"})
    void ncmSemOpcoes(String ncm, String resultado) throws Exception {
        consultar(ncm)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.produtos[0].resultado").value(resultado))
                .andExpect(jsonPath("$.produtos[0].opcoes", hasSize(0)));
    }

    @Test
    void codigoListadoSemExcecaoValeMesmoComOCapituloExcepcionado() throws Exception {
        consultar("07108000")
                .andExpect(jsonPath("$.produtos[0].opcoes[*].cClassTrib", hasItems("200034")))
                .andExpect(jsonPath("$.produtos[0].opcoes[?(@.cClassTrib=='200034')].itens[0].item").value("14"));
    }

    @Test
    void avisaDasClassificacoesSemListaDeNcm() throws Exception {
        consultar("96190000")
                .andExpect(jsonPath("$.produtos[0].opcoes[0].cClassTrib").value("200035"))
                .andExpect(jsonPath("$.produtos[0].mensagem", containsString("semListaDeNcm")))
                .andExpect(jsonPath("$.semListaDeNcm[*].cClassTrib", contains(
                        "200009", "200010", "200013", "200032", "200036", "200053", "410008")));
    }

    @Test
    void variosProdutosNaOrdemEComErroIsolado() throws Exception {
        enviar("""
                {"data":"2027-01-15","produtos":[
                  {"codigo":"A","ncm":"0201.10.00"},{"codigo":"B","ncm":"123"},
                  {"codigo":"C"},{"codigo":"D","ncm":"02011000"}]}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.versaoBase").isNotEmpty())
                .andExpect(jsonPath("$.produtos[*].codigo", contains("A", "B", "C", "D")))
                .andExpect(jsonPath("$.produtos[*].resultado",
                        contains("UMA_OPCAO", "NCM_INVALIDO", "NCM_INVALIDO", "UMA_OPCAO")))
                .andExpect(jsonPath("$.produtos[0].ncm").value("02011000"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"produtos\":[{\"ncm\":\"02011000\"}]}",
            "{\"data\":\"2027-01-15\",\"produtos\":[]}",
            "{\"data\":\"2027-01-15\",\"produtos\":[null]}",
            "{\"data\":\"2027-01-15\"}"})
    void corpoInvalido(String corpo) throws Exception {
        enviar(corpo).andExpect(status().isBadRequest());
    }

    @Test
    void limiteDeProdutos() throws Exception {
        final String itens = IntStream.rangeClosed(0, ClassificacaoNcmInput.LIMITE_PRODUTOS)
                .mapToObj(i -> "{\"ncm\":\"02011000\"}").collect(Collectors.joining(","));
        enviar("{\"data\":\"2027-01-15\",\"produtos\":[" + itens + "]}").andExpect(status().isBadRequest());
    }

    /** Mesma resposta que a validação NCM x cClassTrib já existente na calculadora. */
    @ParameterizedTest
    @CsvSource({"02011000", "10063021", "03021100", "30049099", "90219019", "07095100", "96190000"})
    void coincideComAValidacaoDaCalculadora(String ncm) throws Exception {
        final var opcoes = service.classificar(new ClassificacaoNcmInput(java.time.LocalDate.of(2027, 1, 15),
                java.util.List.of(new ClassificacaoNcmInput.Produto(null, ncm)))).produtos().getFirst().opcoes()
                .stream().map(Classificacao::cClassTrib).toList();
        for (String classificacao : new String[] {"200003", "200004", "200005", "200007", "200014", "200030",
                "200034", "200035", "200038", "515001"}) {
            final String corpo = mockMvc.perform(get("/calculadora/dados-abertos/classificacoes-tributarias/ncm-aplicavel")
                    .param("cClassTrib", classificacao).param("ncm", ncm)
                    .param("dataOcorrenciaFatoGerador", "2027-01-15")).andReturn().getResponse().getContentAsString();
            assertEquals(corpo.contains("\"valido\":true"), opcoes.contains(classificacao), ncm + " x " + classificacao);
        }
    }
}
