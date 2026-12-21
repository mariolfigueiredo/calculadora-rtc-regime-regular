package br.gov.serpro.rtc.classificacao;

import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;

import java.time.LocalDate;
import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** API que informa o NCM e recebe os cClassTrib possíveis, para um ou vários produtos. */
@Tag(name = "Classificação por NCM", description = "cClassTrib da CBS e do IBS possíveis para o NCM do produto")
@RequiredArgsConstructor
@RestController
@RequestMapping(value = "calculadora/ncm/classificacoes", produces = APPLICATION_JSON_VALUE)
public class ClassificacaoNcmController {

    private final ClassificacaoNcmService service;

    @Operation(summary = "Classificações possíveis para um NCM",
            description = "Devolve todas as opções da base oficial, com o texto do anexo. Não escolhe entre elas")
    @GetMapping
    public ClassificacaoNcmOutput consultar(
            @Parameter(description = "NCM com 8 dígitos, com ou sem pontos", example = "10063021")
            @RequestParam String ncm,
            @Parameter(description = "Data da operação, no padrão ISO 8601", example = "2027-01-15")
            @RequestParam LocalDate data) {
        return service.classificar(
                new ClassificacaoNcmInput(data, List.of(new ClassificacaoNcmInput.Produto(null, ncm))));
    }

    @Operation(summary = "Classificações possíveis para vários produtos",
            description = "Até 1.000 produtos por chamada. Um NCM com problema não interrompe os demais: o motivo vem "
                    + "no campo resultado do produto")
    @PostMapping(consumes = APPLICATION_JSON_VALUE)
    public ClassificacaoNcmOutput consultarVarios(@RequestBody @Valid ClassificacaoNcmInput input) {
        return service.classificar(input);
    }
}
