package br.gov.serpro.rtc.precos;

import java.math.BigDecimal;
import java.util.List;

import br.gov.serpro.rtc.precos.PrecoInput.TipoEmpresa;
import io.swagger.v3.oas.annotations.media.Schema;

/** Resultado do cálculo de impostos e preço. Valores em reais; percentuais em pontos percentuais. */
public record PrecoOutput(

        TipoEmpresa tipoEmpresa,

        @Schema(description = "Total que o cliente paga")
        BigDecimal precoFinal,

        @Schema(description = "Preço sem a CBS e o IBS cobrados por fora. No Simples Nacional é igual ao precoFinal")
        BigDecimal precoSemTributosPorFora,

        BigDecimal totalTributos,

        BigDecimal custo,

        @Schema(description = "O que sobra depois do custo e dos tributos calculados. No regime regular, antes do IRPJ "
                + "e da CSLL. Ausente quando o custo não é informado")
        BigDecimal lucro,

        @Schema(description = "Lucro sobre o precoSemTributosPorFora")
        BigDecimal margemSobrePreco,

        BigDecimal margemSobreCusto,

        List<Tributo> tributos,

        Simples simples,

        @Schema(description = "Tributos e situações que este cálculo não considera")
        List<String> foraDoCalculo,

        List<String> avisos) {

    public enum Forma { POR_FORA, POR_DENTRO, DENTRO_DO_DAS }

    public enum Origem { CALCULADO, INFORMADO }

    /** Um tributo do preço. A alíquota efetiva incide sobre a base. */
    public record Tributo(String nome, BigDecimal aliquota, BigDecimal base, BigDecimal valor, Forma forma,
            Origem origem) {
    }

    /** Enquadramento no Simples Nacional e valores a destacar no documento fiscal. */
    public record Simples(String anexo, int faixa, BigDecimal aliquotaEfetivaDas, BigDecimal cbsDocumentoFiscal,
            BigDecimal ibsDocumentoFiscal) {
    }
}
