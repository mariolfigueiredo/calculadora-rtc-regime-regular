package br.gov.serpro.rtc.precos;

import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;

import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** API de impostos e preços para empresas do regime regular e do Simples Nacional. */
@Tag(name = "Impostos e preços", description = "Preço e impostos conforme o tipo da empresa")
@RequiredArgsConstructor
@RestController
@RequestMapping("calculadora/precos")
public class PrecoController {

    private final PrecoService precoService;

    @Operation(summary = "Calcula impostos e preço",
            description = "Parte do custo e da margem ou de um preço já definido. O Simples Nacional depende da "
                    + "api-simples-nacional em execução")
    @PostMapping(consumes = APPLICATION_JSON_VALUE, produces = APPLICATION_JSON_VALUE)
    public PrecoOutput calcular(@RequestBody @Valid PrecoInput input) {
        return precoService.calcular(input);
    }

    @ExceptionHandler(PrecoException.class)
    ResponseEntity<ProblemDetail> tratar(PrecoException e) {
        ProblemDetail problema = ProblemDetail.forStatusAndDetail(e.getStatus(), e.getMessage());
        problema.setTitle("Não foi possível calcular o preço");
        return ResponseEntity.status(e.getStatus()).body(problema);
    }
}
