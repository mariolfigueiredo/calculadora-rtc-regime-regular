package br.gov.serpro.rtc.precos;

import org.springframework.http.HttpStatus;

import lombok.Getter;

/** Falha do cálculo de preço, com mensagem pronta para quem chamou a API. */
@Getter
public class PrecoException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final HttpStatus status;

    public PrecoException(HttpStatus status, String mensagem) {
        super(mensagem);
        this.status = status;
    }

    static PrecoException validacao(String mensagem) {
        return new PrecoException(HttpStatus.UNPROCESSABLE_ENTITY, mensagem);
    }
}
