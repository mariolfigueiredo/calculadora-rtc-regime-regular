package br.gov.serpro.rtc.precos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import br.gov.serpro.rtc.precos.TabelaSimplesNacional.Anexo;
import br.gov.serpro.rtc.precos.TabelaSimplesNacional.Tributo;

class TabelaSimplesNacionalTest {

    @ParameterizedTest
    @EnumSource(Anexo.class)
    void reparticaoDeCadaFaixaSoma100(Anexo anexo) {
        for (int faixa = 1; faixa <= 5; faixa++) {
            assertThat(anexo.somaReparticao(faixa)).as("%s faixa %d", anexo, faixa).isEqualByComparingTo("100");
        }
    }

    @ParameterizedTest
    @CsvSource({ "0,1", "180000,1", "180000.01,2", "360000,2", "360000.01,3", "720000.01,4", "1800000.01,5",
            "3600000,5" })
    void faixaPelaReceita(BigDecimal receita, int faixa) {
        assertThat(TabelaSimplesNacional.faixa(receita)).isEqualTo(faixa);
    }

    /** As parcelas a deduzir existem para a alíquota efetiva não saltar na troca de faixa. */
    @ParameterizedTest
    @EnumSource(Anexo.class)
    void aliquotaEfetivaContinuaNaTrocaDeFaixa(Anexo anexo) {
        for (String limite : new String[] { "180000", "360000", "720000", "1800000" }) {
            BigDecimal antes = TabelaSimplesNacional.aliquotaEfetiva(anexo, new BigDecimal(limite));
            BigDecimal depois = TabelaSimplesNacional.aliquotaEfetiva(anexo, new BigDecimal(limite + ".01"));
            assertThat(depois).as("%s em %s", anexo, limite).isCloseTo(antes, within(new BigDecimal("0.0001")));
        }
    }

    @Test
    void issAcimaDe5PorCentoVaiParaOsDemaisTributos() {
        BigDecimal receita = new BigDecimal("3000000");
        var aliquotas = TabelaSimplesNacional.aliquotasPorTributo(Anexo.III, receita, true);
        // efetiva 16,812%; coeficientes da nota do Anexo III: CBS 23,20% e CPP 65,26% de (efetiva - 5%)
        assertThat(aliquotas.get(Tributo.ISS)).isEqualByComparingTo("5");
        assertThat(aliquotas.get(Tributo.CBS)).isCloseTo(new BigDecimal("2.7404"), within(new BigDecimal("0.001")));
        assertThat(aliquotas.get(Tributo.CPP)).isCloseTo(new BigDecimal("7.7085"), within(new BigDecimal("0.001")));
        assertThat(aliquotas.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add))
                .isCloseTo(new BigDecimal("16.812"), within(new BigDecimal("0.0000001")));
    }
}
