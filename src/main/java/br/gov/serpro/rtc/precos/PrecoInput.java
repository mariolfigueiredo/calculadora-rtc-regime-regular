package br.gov.serpro.rtc.precos;

import java.math.BigDecimal;
import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * Entrada do cálculo de impostos e preço de um produto ou serviço, para empresa
 * do regime regular ou do Simples Nacional. Alíquotas e margens em pontos
 * percentuais (18 = 18%).
 */
public record PrecoInput(

        @NotNull
        TipoEmpresa tipoEmpresa,

        @NotNull
        FormacaoPreco formacaoPreco,

        @NotNull
        @Schema(description = "Data da venda. O módulo cobre 2027 e 2028", example = "2027-03-10")
        LocalDate data,

        @PositiveOrZero
        @Digits(integer = 13, fraction = 2)
        @Schema(description = "Custo e despesas do item, já sem os créditos de tributos que a empresa recupera. "
                + "Obrigatório em CUSTO_E_MARGEM; opcional em PRECO_DEFINIDO, em que serve para mostrar o lucro",
                example = "100.00")
        BigDecimal custo,

        @PositiveOrZero
        @Digits(integer = 5, fraction = 4)
        @Schema(description = "Margem desejada, em %. Obrigatória em CUSTO_E_MARGEM", example = "20")
        BigDecimal margem,

        @Schema(description = "Base da margem. Padrão SOBRE_PRECO: preço de venda sem a CBS e o IBS cobrados por fora")
        TipoMargem tipoMargem,

        @Positive
        @Digits(integer = 13, fraction = 2)
        @Schema(description = "Preço já definido. Obrigatório em PRECO_DEFINIDO", example = "200.00")
        BigDecimal preco,

        @Schema(description = "Só para REGULAR em PRECO_DEFINIDO: true (padrão) = o preço informado é o total que o "
                + "cliente paga; false = a CBS e o IBS ainda serão somados")
        Boolean precoIncluiCbsIbs,

        @Pattern(regexp = "\\d{6}")
        @Schema(description = "Classificação tributária da CBS e do IBS. Padrão 000001 (tributação integral)",
                example = "000001")
        String cClassTrib,

        @Pattern(regexp = "\\d{8}")
        @Schema(description = "NCM, para mercadorias", example = "94036000")
        String ncm,

        @Pattern(regexp = "\\d{9}")
        @Schema(description = "NBS, para serviços", example = "115022000")
        String nbs,

        @Valid
        @Schema(description = "Dados da empresa do regime regular. Opcional")
        Regular regular,

        @Valid
        @Schema(description = "Dados da empresa do Simples Nacional. Obrigatório para SIMPLES_NACIONAL")
        Simples simples) {

    public enum TipoEmpresa { REGULAR, SIMPLES_NACIONAL }

    public enum FormacaoPreco { CUSTO_E_MARGEM, PRECO_DEFINIDO }

    public enum TipoMargem { SOBRE_PRECO, SOBRE_CUSTO }

    public record Regular(

            @PositiveOrZero @DecimalMax("100") @Digits(integer = 3, fraction = 4)
            @Schema(description = "ICMS da operação, em %, por dentro do preço. Informado por quem usa", example = "18")
            BigDecimal aliquotaIcms,

            @PositiveOrZero @DecimalMax("100") @Digits(integer = 3, fraction = 4)
            @Schema(description = "ISS da operação, em %, por dentro do preço. Informado por quem usa", example = "5")
            BigDecimal aliquotaIss,

            @PositiveOrZero @DecimalMax("100") @Digits(integer = 3, fraction = 4)
            @Schema(description = "CBS, em %. Padrão em 2027: 10,4. Obrigatória em 2028", example = "10.4")
            BigDecimal aliquotaCbs,

            @PositiveOrZero @DecimalMax("100") @Digits(integer = 3, fraction = 4)
            @Schema(description = "IBS estadual, em %. Padrão 0,05", example = "0.05")
            BigDecimal aliquotaIbsEstadual,

            @PositiveOrZero @DecimalMax("100") @Digits(integer = 3, fraction = 4)
            @Schema(description = "IBS municipal, em %. Padrão 0,05", example = "0.05")
            BigDecimal aliquotaIbsMunicipal) {
    }

    public record Simples(

            @NotNull @PositiveOrZero @Digits(integer = 13, fraction = 2)
            @Schema(description = "Receita bruta dos 12 meses anteriores (RBT12). Até R$ 3.600.000,00", example = "500000")
            BigDecimal receitaBruta12Meses,

            @NotNull @Pattern(regexp = "\\d{2}")
            @Schema(description = "Código da atividade no Simples (cAtivSN), de 01 a 14", example = "01")
            String atividade,

            @PositiveOrZero @Digits(integer = 13, fraction = 2)
            @Schema(description = "Folha de salários dos 12 meses anteriores. Obrigatória na atividade 09, em que "
                    + "decide entre o Anexo III (28% ou mais da receita) e o V", example = "150000")
            BigDecimal folha12Meses) {
    }

    TipoMargem tipoMargemOuPadrao() {
        return tipoMargem == null ? TipoMargem.SOBRE_PRECO : tipoMargem;
    }

    String cClassTribOuPadrao() {
        return cClassTrib == null ? "000001" : cClassTrib;
    }
}
