package br.gov.serpro.rtc.precos;

import static br.gov.serpro.rtc.shared.util.ArredondamentoUtils.arredondarAliquota;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.fasterxml.jackson.annotation.JsonProperty;

import lombok.extern.slf4j.Slf4j;

/**
 * Consulta o cálculo oficial da CBS e do IBS do Simples Nacional na
 * api-simples-nacional (projeto calculadora-rtc-simples-nacional), que roda à
 * parte.
 */
@Slf4j
@Component
public class SimplesNacionalClient {

    private static final String CAMINHO = "/calculadora/observabilidade/simples-nacional/nao-assistido";
    private static final int RECEITA_INTERNA = 1;
    /** A api-simples-nacional aceita até 34 casas. */
    private static final int CASAS_ALIQUOTA = 20;

    private final RestClient restClient;

    public SimplesNacionalClient(
            @Value("${precos.simples-nacional.url:http://localhost:8082/api}") String url,
            @Value("${precos.simples-nacional.timeout:10s}") Duration timeout,
            @Value("${precos.simples-nacional.chave:}") String chave) {
        SimpleClientHttpRequestFactory fabrica = new SimpleClientHttpRequestFactory();
        fabrica.setConnectTimeout(timeout);
        fabrica.setReadTimeout(timeout);
        RestClient.Builder construtor = RestClient.builder().baseUrl(url).requestFactory(fabrica);
        if (!chave.isBlank()) {
            construtor.defaultHeader("X-API-Key", chave);
        }
        this.restClient = construtor.build();
    }

    /** CBS e IBS a destacar no documento fiscal. */
    public record Destaque(BigDecimal cbs, BigDecimal ibs) {
    }

    /** Par de alíquotas efetivas, em pontos percentuais. */
    public record Par(BigDecimal cbs, BigDecimal ibs) {
        private Map<String, Object> json() {
            Map<String, Object> json = new HashMap<>();
            json.put("pCBSSN", arredondarAliquota(cbs, CASAS_ALIQUOTA).toPlainString());
            json.put("pIBSSN", arredondarAliquota(ibs, CASAS_ALIQUOTA).toPlainString());
            return json;
        }
    }

    /**
     * @param comRedistribuicao par usado quando o ISS está no DAS
     * @param semRedistribuicao par usado quando o ISS está fora do DAS
     */
    Destaque calcular(PrecoInput input, AtividadeSimples atividade, TabelaSimplesNacional.Anexo anexo,
            Par comRedistribuicao, Par semRedistribuicao, BigDecimal receita) {
        Resposta resposta = enviar(corpo(input, atividade, anexo, comRedistribuicao, semRedistribuicao, receita));
        if (resposta == null || resposta.objetos() == null || resposta.objetos().size() != 1) {
            throw indisponivel("respondeu em formato inesperado");
        }
        Objeto objeto = resposta.objetos().getFirst();
        if (!"CALCULADO".equals(objeto.estadoItem())) {
            throw PrecoException.validacao("A calculadora do Simples Nacional não calculou o item: " + objeto.motivo());
        }
        if (!Integer.valueOf(RECEITA_INTERNA).equals(objeto.tribCalc().tpRBSN())) {
            throw PrecoException.validacao("A classificação tributária " + input.cClassTribOuPadrao()
                    + " tem tratamento próprio no Simples Nacional (" + objeto.tribCalc().tpRBSNDescricao()
                    + "), ainda não atendido pelo cálculo de preço.");
        }
        return new Destaque(objeto.tribCalc().vCBSSN(), objeto.tribCalc().vIBSSN());
    }

    private Resposta enviar(Map<String, Object> corpo) {
        try {
            return restClient.post().uri(CAMINHO).contentType(MediaType.APPLICATION_JSON).body(corpo).retrieve()
                    .body(Resposta.class);
        } catch (ResourceAccessException e) {
            log.warn("api-simples-nacional inacessível: {}", e.getMessage());
            throw indisponivel("não está respondendo");
        } catch (HttpClientErrorException.Unauthorized e) {
            log.warn("api-simples-nacional recusou a chave de acesso (precos.simples-nacional.chave)");
            throw new PrecoException(HttpStatus.BAD_GATEWAY, "A calculadora do Simples Nacional recusou a chave de "
                    + "acesso desta aplicação. Confira a configuração PRECOS_SIMPLES_NACIONAL_CHAVE.");
        } catch (RestClientResponseException e) {
            log.warn("api-simples-nacional recusou o cálculo [{}]: {}", e.getStatusCode(), e.getResponseBodyAsString());
            throw indisponivel("recusou o cálculo (HTTP " + e.getStatusCode().value() + ")");
        } catch (RestClientException e) {
            log.warn("Resposta da api-simples-nacional ilegível: {}", e.getMessage());
            throw indisponivel("respondeu em formato inesperado");
        }
    }

    private static PrecoException indisponivel(String motivo) {
        return new PrecoException(HttpStatus.BAD_GATEWAY, "A calculadora do Simples Nacional " + motivo
                + ". Verifique se a api-simples-nacional está em execução.");
    }

    private static Map<String, Object> corpo(PrecoInput input, AtividadeSimples atividade,
            TabelaSimplesNacional.Anexo anexo, Par comRedistribuicao, Par semRedistribuicao, BigDecimal receita) {
        boolean nfse = "91".equals(atividade.tipoDocumento());

        Map<String, Object> aliquotas = new HashMap<>();
        Map<String, Object> doAnexo = comRedistribuicao.json();
        if (anexo.ordinal() >= TabelaSimplesNacional.Anexo.III.ordinal()) {
            doAnexo.put("semRedistribuicaoISS", semRedistribuicao.json());
        }
        aliquotas.put("anexo" + anexo.name(), doAnexo);
        if (atividade.usaFatorR()) {
            aliquotas.put("fatorR", anexo == TabelaSimplesNacional.Anexo.III);
        }

        Map<String, Object> item = new HashMap<>();
        item.put("numero", 1);
        item.put("cAtivSN", atividade.codigo());
        item.put("cClassTrib", input.cClassTribOuPadrao());
        item.put("baseCalculo", receita.toPlainString());
        item.put("valorImpostoSeletivo", "0.00");
        if (input.ncm() != null) {
            item.put("ncm", input.ncm());
        }
        if (input.nbs() != null) {
            item.put("nbs", input.nbs());
        }

        Map<String, Object> corpo = new HashMap<>();
        corpo.put("id", "preco");
        corpo.put("versao", "3.0.0");
        corpo.put("data", input.data().toString());
        corpo.put("tpDoc", atividade.tipoDocumento());
        if (nfse) {
            corpo.put("opSimpNac", "3");
            corpo.put("regApIBSCBSSN", "1");
            corpo.put("regApTribSN", "1");
            item.put("tribISSQN", "1");
            item.put("tpRetISSQN", "1");
        } else {
            corpo.put("CRT", "1");
        }
        corpo.put("aliquotasEfetivas", aliquotas);
        corpo.put("itens", List.of(item));
        return corpo;
    }

    record Resposta(List<Objeto> objetos) {
    }

    record Objeto(String estadoItem, Motivo motivoEstado, TribCalc tribCalc, List<Erro> erros) {
        String motivo() {
            if (erros != null && !erros.isEmpty()) {
                return String.join("; ", erros.stream().map(Erro::detail).toList());
            }
            return motivoEstado != null ? motivoEstado.descricao() : estadoItem;
        }
    }

    record Motivo(String descricao) {
    }

    record Erro(String detail) {
    }

    record TribCalc(@JsonProperty("tpRBSN") Integer tpRBSN, @JsonProperty("tpRBSNDescricao") String tpRBSNDescricao,
            @JsonProperty("vCBSSN") BigDecimal vCBSSN, @JsonProperty("vIBSSN") BigDecimal vIBSSN) {
    }
}
