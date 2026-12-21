package br.gov.serpro.rtc.precos;

import static br.gov.serpro.rtc.shared.util.ArredondamentoUtils.dividir;
import static br.gov.serpro.rtc.shared.util.ArredondamentoUtils.percentualParaFracao;
import static java.math.BigDecimal.ZERO;

import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Anexos I a V do Simples Nacional vigentes em 2027 e 2028 (LC 123/2006, na
 * redação da LC 214/2025, anexos XVIII a XXII; Resolução CGSN 190/2026, alterada
 * pela 196/2026), até a 5ª faixa. A 6ª faixa fica fora porque nela o ICMS, o ISS
 * e o IBS são recolhidos fora do Simples.
 *
 * <p>Onde a lei e a resolução divergem em 0,01 ponto (CBS das faixas 3 e 4 do
 * Anexo III), vale a resolução, cuja repartição soma 100%.
 */
final class TabelaSimplesNacional {

    static final BigDecimal LIMITE_RECEITA = new BigDecimal("3600000");

    /** O ISS dentro do Simples não passa de 5% da receita; o excedente vai para os demais tributos. */
    private static final BigDecimal TETO_ISS = new BigDecimal("5");

    private static final List<BigDecimal> LIMITES = numeros("180000 360000 720000 1800000 3600000");

    enum Tributo { IRPJ, CSLL, CBS, IBS, CPP, IPI, ICMS, ISS }

    enum Anexo {
        I("4.00 7.30 9.50 10.70 14.30", "0 5940 13860 22500 87300", Map.of(
                Tributo.IRPJ, "5.50 5.50 5.50 5.50 5.50",
                Tributo.CSLL, "3.50 3.50 3.50 3.50 3.50",
                Tributo.CBS, "15.33 15.33 15.33 15.33 15.33",
                Tributo.IBS, "0.17 0.17 0.17 0.17 0.17",
                Tributo.CPP, "41.50 41.50 42.00 42.00 42.00",
                Tributo.ICMS, "34.00 34.00 33.50 33.50 33.50")),
        II("4.50 7.80 10.00 11.20 14.70", "0 5940 13860 22500 85500", Map.of(
                Tributo.IRPJ, "5.50 5.50 5.50 5.50 5.50",
                Tributo.CSLL, "3.50 3.50 3.50 3.50 3.50",
                Tributo.CBS, "13.85 13.85 13.85 13.85 13.85",
                Tributo.IBS, "0.15 0.15 0.15 0.15 0.15",
                Tributo.CPP, "37.50 37.50 37.50 37.50 37.50",
                Tributo.IPI, "7.50 7.50 7.50 7.50 7.50",
                Tributo.ICMS, "32.00 32.00 32.00 32.00 32.00")),
        III("6.00 11.20 13.50 16.00 21.00", "0 9360 17640 35640 125640", Map.of(
                Tributo.IRPJ, "4.00 4.00 4.00 4.00 4.00",
                Tributo.CSLL, "3.50 3.50 3.50 3.50 3.50",
                Tributo.CBS, "15.43 16.91 16.41 16.41 15.43",
                Tributo.IBS, "0.17 0.19 0.19 0.19 0.17",
                Tributo.CPP, "43.40 43.40 43.40 43.40 43.40",
                Tributo.ISS, "33.50 32.00 32.50 32.50 33.50")),
        IV("4.50 9.00 10.20 14.00 22.00", "0 8100 12420 39780 183780", Map.of(
                Tributo.IRPJ, "18.80 19.80 20.80 17.80 18.80",
                Tributo.CSLL, "15.20 15.20 15.20 19.20 19.20",
                Tributo.CBS, "21.26 24.73 23.74 22.75 21.76",
                Tributo.IBS, "0.24 0.27 0.26 0.25 0.24",
                Tributo.ISS, "44.50 40.00 40.00 40.00 40.00")),
        V("15.50 18.00 19.50 20.50 23.00", "0 4500 9900 17100 62100", Map.of(
                Tributo.IRPJ, "25.00 23.00 24.00 21.00 23.00",
                Tributo.CSLL, "15.00 15.00 15.00 15.00 12.50",
                Tributo.CBS, "16.96 16.96 17.95 18.94 16.96",
                Tributo.IBS, "0.19 0.19 0.20 0.21 0.19",
                Tributo.CPP, "28.85 27.85 23.85 23.85 23.85",
                Tributo.ISS, "14.00 17.00 19.00 21.00 23.50"));

        private final List<BigDecimal> nominais;
        private final List<BigDecimal> deducoes;
        private final Map<Tributo, List<BigDecimal>> reparticao = new EnumMap<>(Tributo.class);

        Anexo(String nominais, String deducoes, Map<Tributo, String> reparticao) {
            this.nominais = numeros(nominais);
            this.deducoes = numeros(deducoes);
            reparticao.forEach((tributo, percentuais) -> this.reparticao.put(tributo, numeros(percentuais)));
        }

        BigDecimal somaReparticao(int faixa) {
            return reparticao.values().stream().map(p -> p.get(faixa - 1)).reduce(ZERO, BigDecimal::add);
        }
    }

    private TabelaSimplesNacional() {
    }

    /** Faixa (1 a 5) da receita bruta dos 12 meses anteriores. */
    static int faixa(BigDecimal receita12Meses) {
        for (int i = 0; i < LIMITES.size(); i++) {
            if (receita12Meses.compareTo(LIMITES.get(i)) <= 0) {
                return i + 1;
            }
        }
        throw new IllegalArgumentException("Receita acima da 5ª faixa: " + receita12Meses);
    }

    /** (RBT12 × alíquota nominal − parcela a deduzir) ÷ RBT12, em pontos percentuais. */
    static BigDecimal aliquotaEfetiva(Anexo anexo, BigDecimal receita12Meses) {
        int i = faixa(receita12Meses) - 1;
        BigDecimal nominal = anexo.nominais.get(i);
        if (receita12Meses.signum() == 0) {
            return nominal;
        }
        BigDecimal deducao = dividir(anexo.deducoes.get(i).multiply(new BigDecimal("100")), receita12Meses);
        return nominal.subtract(deducao);
    }

    /**
     * Alíquota efetiva de cada tributo do anexo, em pontos percentuais.
     *
     * @param redistribuirIss leva aos demais tributos o ISS que passa do teto de 5%
     */
    static Map<Tributo, BigDecimal> aliquotasPorTributo(Anexo anexo, BigDecimal receita12Meses,
            boolean redistribuirIss) {
        int i = faixa(receita12Meses) - 1;
        BigDecimal efetiva = aliquotaEfetiva(anexo, receita12Meses);
        Map<Tributo, BigDecimal> aliquotas = new EnumMap<>(Tributo.class);
        anexo.reparticao.forEach((tributo, percentuais) -> aliquotas.put(tributo,
                efetiva.multiply(percentualParaFracao(percentuais.get(i)))));

        BigDecimal iss = aliquotas.get(Tributo.ISS);
        if (redistribuirIss && iss != null && iss.compareTo(TETO_ISS) > 0) {
            BigDecimal fator = dividir(efetiva.subtract(TETO_ISS), efetiva.subtract(iss));
            aliquotas.replaceAll((tributo, aliquota) -> tributo == Tributo.ISS ? TETO_ISS : aliquota.multiply(fator));
        }
        return aliquotas;
    }

    private static List<BigDecimal> numeros(String texto) {
        return List.of(texto.split(" ")).stream().map(BigDecimal::new).toList();
    }
}
