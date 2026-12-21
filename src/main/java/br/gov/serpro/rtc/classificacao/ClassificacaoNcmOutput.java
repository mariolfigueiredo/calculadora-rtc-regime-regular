package br.gov.serpro.rtc.classificacao;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;

import io.swagger.v3.oas.annotations.media.Schema;

/** Classificações tributárias da CBS e do IBS possíveis para cada produto. */
public record ClassificacaoNcmOutput(

        LocalDate data,

        @Schema(description = "Versão da base de dados da Receita Federal usada na consulta", example = "V0074")
        String versaoBase,

        List<Produto> produtos,

        @Schema(description = "Classificação que vale quando o produto não se enquadra em nenhum tratamento próprio")
        Classificacao regraGeral,

        @Schema(description = "Classificações que dependem do produto, mas para as quais a base oficial não traz "
                + "lista de NCM (medicamentos, saúde menstrual, in natura, livros). Precisam de conferência manual")
        List<Classificacao> semListaDeNcm) {

    public enum Resultado {
        /** Uma classificação lista o NCM. */
        UMA_OPCAO,
        /** Mais de uma classificação lista o NCM; a escolha depende do produto ou da operação. */
        VARIAS_OPCOES,
        /** Nenhuma classificação lista o NCM. */
        NAO_LISTADO,
        /** O NCM não tem 8 dígitos. */
        NCM_INVALIDO,
        /** O NCM não existe ou não está vigente na data. */
        NCM_NAO_ENCONTRADO
    }

    @JsonInclude(Include.NON_NULL)
    public record Produto(
            String codigo,
            String ncm,
            @Schema(description = "Descrição do NCM na tabela oficial")
            String descricaoNcm,
            Resultado resultado,
            String mensagem,
            @Schema(description = "Classificações que listam o NCM. Cada uma só vale se o produto corresponder ao "
                    + "texto do item do anexo e a operação, à descrição da classificação")
            List<Classificacao> opcoes) {
    }

    @JsonInclude(Include.NON_NULL)
    public record Classificacao(
            @Schema(example = "200003")
            String cClassTrib,
            @Schema(example = "200")
            String cst,
            String descricao,
            @Schema(description = "Redução da alíquota da CBS, em %", example = "100")
            BigDecimal percentualReducaoCbs,
            @Schema(description = "Redução da alíquota do IBS, em %", example = "100")
            BigDecimal percentualReducaoIbs,
            @Schema(description = "Itens dos anexos da LC 214/2025 que listam o NCM")
            List<ItemAnexo> itens) {
    }

    @JsonInclude(Include.NON_NULL)
    public record ItemAnexo(
            @Schema(example = "I")
            String anexo,
            @Schema(example = "1")
            String item,
            String texto) {
    }
}
