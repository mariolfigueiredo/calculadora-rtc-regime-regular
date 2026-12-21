package br.gov.serpro.rtc.precos;

import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.Map;
import java.util.stream.Stream;

import br.gov.serpro.rtc.precos.TabelaSimplesNacional.Anexo;
import br.gov.serpro.rtc.precos.TabelaSimplesNacional.Tributo;

/**
 * Atividades tributáveis do catálogo oficial (ATIVIDADE_SIMPLES_NACIONAL), com o
 * que muda no DAS de cada uma e o documento fiscal usado na consulta à
 * api-simples-nacional.
 */
enum AtividadeSimples {

    MERCADORIAS("01", Anexo.I, "55", Ajuste.NENHUM),
    BENS_SEM_ICMS("02", Anexo.I, "55", Ajuste.SEM_ICMS),
    INDUSTRIA_ZFM("03", Anexo.II, "55", Ajuste.NENHUM),
    INDUSTRIA_ZFM_SEM_ICMS("04", Anexo.II, "55", Ajuste.SEM_ICMS),
    TRANSPORTE_INTERMUNICIPAL("05", Anexo.III, "57", Ajuste.ICMS_NO_LUGAR_DO_ISS),
    COMUNICACAO("06", Anexo.III, "62", Ajuste.ICMS_NO_LUGAR_DO_ISS),
    SERVICOS_ANEXO_III("07", Anexo.III, "91", Ajuste.NENHUM),
    CONTABEIS_ISS_FIXO("08", Anexo.III, "91", Ajuste.SEM_ISS),
    SERVICOS_FATOR_R("09", null, "91", Ajuste.NENHUM),
    TRANSPORTE_MUNICIPAL("10", Anexo.III, "91", Ajuste.NENHUM),
    LOCACAO_SEM_ISS("11", Anexo.III, "91", Ajuste.SEM_ISS),
    CONSTRUCAO_ANEXO_III("12", Anexo.III, "91", Ajuste.NENHUM),
    CONSTRUCAO_ANEXO_IV("13", Anexo.IV, "91", Ajuste.NENHUM),
    SERVICOS_ANEXO_IV("14", Anexo.IV, "91", Ajuste.NENHUM);

    private enum Ajuste { NENHUM, SEM_ICMS, SEM_ISS, ICMS_NO_LUGAR_DO_ISS }

    private static final BigDecimal FATOR_R_MINIMO = new BigDecimal("0.28");

    private final String codigo;
    private final Anexo anexoFixo;
    private final String tipoDocumento;
    private final Ajuste ajuste;

    AtividadeSimples(String codigo, Anexo anexoFixo, String tipoDocumento, Ajuste ajuste) {
        this.codigo = codigo;
        this.anexoFixo = anexoFixo;
        this.tipoDocumento = tipoDocumento;
        this.ajuste = ajuste;
    }

    static AtividadeSimples doCodigo(String codigo) {
        return Stream.of(values()).filter(a -> a.codigo.equals(codigo)).findFirst()
                .orElseThrow(() -> PrecoException.validacao(
                        "Atividade " + codigo + " não atendida. Informe um código de 01 a 14."));
    }

    String codigo() {
        return codigo;
    }

    String tipoDocumento() {
        return tipoDocumento;
    }

    boolean usaFatorR() {
        return anexoFixo == null;
    }

    Anexo anexo(BigDecimal receita12Meses, BigDecimal folha12Meses) {
        if (!usaFatorR()) {
            return anexoFixo;
        }
        if (folha12Meses == null) {
            throw PrecoException.validacao(
                    "Informe a folha de salários dos últimos 12 meses (simples.folha12Meses): na atividade 09 ela "
                            + "decide entre o Anexo III e o Anexo V.");
        }
        if (receita12Meses.signum() == 0) {
            throw PrecoException.validacao("Na atividade 09, informe uma receita dos últimos 12 meses maior que zero.");
        }
        return folha12Meses.compareTo(receita12Meses.multiply(FATOR_R_MINIMO)) >= 0 ? Anexo.III : Anexo.V;
    }

    /** Alíquotas efetivas, por tributo, do que a atividade recolhe no DAS. */
    Map<Tributo, BigDecimal> aliquotasDas(Anexo anexo, BigDecimal receita12Meses) {
        Map<Tributo, BigDecimal> aliquotas = new EnumMap<>(
                TabelaSimplesNacional.aliquotasPorTributo(anexo, receita12Meses, ajuste == Ajuste.NENHUM));
        switch (ajuste) {
            case SEM_ICMS -> aliquotas.remove(Tributo.ICMS);
            case SEM_ISS -> aliquotas.remove(Tributo.ISS);
            case ICMS_NO_LUGAR_DO_ISS -> {
                aliquotas.remove(Tributo.ISS);
                aliquotas.put(Tributo.ICMS, TabelaSimplesNacional
                        .aliquotasPorTributo(Anexo.I, receita12Meses, false).get(Tributo.ICMS));
            }
            case NENHUM -> { /* anexo inteiro */ }
        }
        return aliquotas;
    }
}
