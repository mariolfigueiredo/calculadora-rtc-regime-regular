package br.gov.serpro.rtc.precos;

import static java.math.BigDecimal.ZERO;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import org.springframework.stereotype.Component;

import br.gov.serpro.rtc.api.model.input.AliquotasNominaisInput;
import br.gov.serpro.rtc.api.model.input.ItemOperacaoInput;
import br.gov.serpro.rtc.api.model.input.OperacaoInput;
import br.gov.serpro.rtc.api.model.roc.ObjetoDomain;
import br.gov.serpro.rtc.api.model.roc.ReducaoAliquotaDomain;
import br.gov.serpro.rtc.domain.service.CalculadoraService;
import br.gov.serpro.rtc.domain.service.exception.ImpostoSeletivoNaoInformadoException;
import lombok.RequiredArgsConstructor;

/** Usa o cálculo oficial do regime regular ({@link CalculadoraService}) para a CBS e o IBS de um item. */
@RequiredArgsConstructor
@Component
public class MotorRegular {

    /**
     * Brasília. O cálculo oficial exige um município, mas as alíquotas vão
     * informadas e, em 2027 e 2028, a do IBS é a mesma em todo o país.
     */
    private static final long MUNICIPIO = 5300108L;

    private final CalculadoraService calculadoraService;

    /** Alíquotas nominais, em pontos percentuais. */
    record Aliquotas(BigDecimal cbs, BigDecimal ibsEstadual, BigDecimal ibsMunicipal) {
        static final Aliquotas ZERADAS = new Aliquotas(ZERO, ZERO, ZERO);
    }

    /** Tributos do item, com as alíquotas já reduzidas quando a classificação prevê redução. */
    record CbsIbs(BigDecimal aliquotaCbs, BigDecimal cbs, BigDecimal aliquotaIbs, BigDecimal ibs) {
        BigDecimal total() {
            return cbs.add(ibs);
        }
    }

    CbsIbs calcular(PrecoInput input, Aliquotas aliquotas, BigDecimal base) {
        ObjetoDomain objeto;
        try {
            objeto = calculadoraService.calcularTributos(operacao(input, aliquotas, base)).getObjetos().getFirst();
        } catch (ImpostoSeletivoNaoInformadoException e) {
            throw PrecoException.validacao("Este produto está sujeito ao Imposto Seletivo, que o cálculo de preço "
                    + "ainda não atende. Use o cálculo de tributos do regime geral.");
        }
        if (objeto.possuiMonofasia()) {
            throw PrecoException.validacao("A classificação tributária " + input.cClassTribOuPadrao()
                    + " é monofásica, ainda não atendida pelo cálculo de preço.");
        }
        BigDecimal aliquotaCbs = ZERO;
        BigDecimal cbs = ZERO;
        BigDecimal aliquotaIbs = ZERO;
        BigDecimal ibs = ZERO;
        if (objeto.possuiCbs()) {
            aliquotaCbs = efetiva(objeto.getGCBS().getPCBS(), objeto.getGCBS().getGRed());
            cbs = objeto.getGCBS().getVCBS();
        }
        if (objeto.possuiIBSUF()) {
            aliquotaIbs = efetiva(objeto.getGIBSUF().getPIBSUF(), objeto.getGIBSUF().getGRed());
            ibs = objeto.getGIBSUF().getVIBSUF();
        }
        if (objeto.possuiIBSMun()) {
            aliquotaIbs = aliquotaIbs.add(efetiva(objeto.getGIBSMun().getPIBSMun(), objeto.getGIBSMun().getGRed()));
            ibs = ibs.add(objeto.getGIBSMun().getVIBSMun());
        }
        return new CbsIbs(aliquotaCbs, cbs, aliquotaIbs, ibs);
    }

    private static BigDecimal efetiva(BigDecimal nominal, ReducaoAliquotaDomain reducao) {
        return reducao == null || reducao.getPAliqEfet() == null ? nominal : reducao.getPAliqEfet();
    }

    private static OperacaoInput operacao(PrecoInput input, Aliquotas aliquotas, BigDecimal base) {
        AliquotasNominaisInput nominais = new AliquotasNominaisInput();
        nominais.setCbs(aliquotas.cbs());
        nominais.setIbsEstadual(aliquotas.ibsEstadual());
        nominais.setIbsMunicipal(aliquotas.ibsMunicipal());

        String classificacao = input.cClassTribOuPadrao();
        ItemOperacaoInput item = new ItemOperacaoInput();
        item.setNumero(1);
        item.setNcm(input.ncm());
        item.setNbs(input.nbs());
        item.setCst(classificacao.substring(0, 3));
        item.setCClassTrib(classificacao);
        item.setBaseCalculo(base);
        item.setAliquotasNominais(nominais);

        LocalDate data = input.data();
        OperacaoInput operacao = new OperacaoInput();
        operacao.setId("preco");
        operacao.setVersao("1.0.0");
        operacao.setDhFatoGerador(data.atTime(12, 0).atOffset(ZoneOffset.ofHours(-3)));
        operacao.setMunicipio(MUNICIPIO);
        operacao.setUf("DF");
        operacao.setItens(List.of(item));
        return operacao;
    }
}
