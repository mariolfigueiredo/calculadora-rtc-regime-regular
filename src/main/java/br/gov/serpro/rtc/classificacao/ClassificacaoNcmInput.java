package br.gov.serpro.rtc.classificacao;

import java.time.LocalDate;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Produtos a classificar pelo NCM. */
public record ClassificacaoNcmInput(

        @NotNull
        @Schema(description = "Data da operação, no padrão ISO 8601", example = "2027-01-15")
        LocalDate data,

        @NotEmpty
        @Size(max = LIMITE_PRODUTOS)
        List<@NotNull @Valid Produto> produtos) {

    static final int LIMITE_PRODUTOS = 1000;

    public record Produto(

            @Size(max = 60)
            @Schema(description = "Código do produto no sistema de quem chama. Opcional; volta igual na resposta",
                    example = "SKU-1")
            String codigo,

            @Schema(description = "NCM com 8 dígitos, com ou sem pontos", example = "10063021")
            String ncm) {
    }
}
