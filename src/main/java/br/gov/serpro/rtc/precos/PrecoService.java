package br.gov.serpro.rtc.precos;

import static br.gov.serpro.rtc.shared.util.ArredondamentoUtils.arredondarAliquota;
import static br.gov.serpro.rtc.shared.util.ArredondamentoUtils.arredondarValorFiscal;
import static br.gov.serpro.rtc.shared.util.ArredondamentoUtils.dividir;
import static br.gov.serpro.rtc.shared.util.ArredondamentoUtils.fracaoParaPercentual;
import static br.gov.serpro.rtc.shared.util.ArredondamentoUtils.percentualParaFracao;
import static br.gov.serpro.rtc.shared.util.ArredondamentoUtils.ratearValorFiscal;
import static java.math.BigDecimal.ONE;
import static java.math.BigDecimal.ZERO;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

import org.springframework.stereotype.Service;

import br.gov.serpro.rtc.precos.MotorRegular.Aliquotas;
import br.gov.serpro.rtc.precos.MotorRegular.CbsIbs;
import br.gov.serpro.rtc.precos.PrecoInput.FormacaoPreco;
import br.gov.serpro.rtc.precos.PrecoInput.TipoEmpresa;
import br.gov.serpro.rtc.precos.PrecoInput.TipoMargem;
import br.gov.serpro.rtc.precos.PrecoOutput.Forma;
import br.gov.serpro.rtc.precos.PrecoOutput.Origem;
import br.gov.serpro.rtc.precos.SimplesNacionalClient.Destaque;
import br.gov.serpro.rtc.precos.SimplesNacionalClient.Par;
import br.gov.serpro.rtc.precos.TabelaSimplesNacional.Anexo;
import br.gov.serpro.rtc.precos.TabelaSimplesNacional.Tributo;
import lombok.RequiredArgsConstructor;

/**
 * Calcula impostos e preço conforme o tipo da empresa, a partir do custo e da
 * margem ou de um preço já definido.
 *
 * <p>No regime regular, a CBS e o IBS são somados ao preço (por fora) e vêm do
 * cálculo oficial deste projeto; o ICMS e o ISS, por dentro, usam a alíquota
 * informada. No Simples Nacional, o preço já contém o DAS inteiro.
 */
@RequiredArgsConstructor
@Service
public class PrecoService {

    private static final int PRIMEIRO_ANO = 2027;
    private static final int ULTIMO_ANO = 2028;

    /**
     * Alíquota de referência de 10,5% (Resolução do Senado 61/2026) menos o 0,1
     * ponto do art. 347 da LC 214/2025. A de 2028 ainda não foi fixada.
     */
    private static final BigDecimal CBS_2027 = new BigDecimal("10.4");
    /** LC 214/2025: 0,05% estadual e 0,05% municipal em 2027 e 2028. */
    private static final BigDecimal IBS_2027_2028 = new BigDecimal("0.05");

    private static final List<String> FORA_REGULAR = List.of(
            "IRPJ e CSLL: o lucro mostrado é antes deles",
            "Imposto Seletivo e IPI",
            "ICMS por substituição tributária, diferencial de alíquota e FCP",
            "Encargos sobre a folha de salários",
            "Créditos das compras: informe o custo já sem os tributos que a empresa recupera");

    private static final List<String> FORA_SIMPLES = List.of(
            "Imposto Seletivo",
            "ICMS por substituição tributária, diferencial de alíquota e antecipação",
            "ISS retido pelo cliente e benefícios municipais ou estaduais",
            "MEI, receita acima de R$ 3,6 milhões e a opção de pagar CBS e IBS fora do DAS");

    private final MotorRegular motorRegular;
    private final SimplesNacionalClient simplesNacionalClient;

    public PrecoOutput calcular(PrecoInput input) {
        validar(input);
        return input.tipoEmpresa() == TipoEmpresa.REGULAR ? regular(input) : simples(input);
    }

    // ─── Regime regular ───────────────────────────────────────────────────────

    private PrecoOutput regular(PrecoInput input) {
        PrecoInput.Regular dados = input.regular() != null ? input.regular()
                : new PrecoInput.Regular(null, null, null, null, null);
        BigDecimal icms = ouZero(dados.aliquotaIcms());
        BigDecimal iss = ouZero(dados.aliquotaIss());
        Aliquotas aliquotas = aliquotas(input, dados);
        BigDecimal porDentro = icms.add(iss);
        if (porDentro.compareTo(new BigDecimal("100")) >= 0) {
            throw PrecoException.validacao("ICMS e ISS somados precisam ficar abaixo de 100%.");
        }

        // O ICMS e o ISS não entram na base da CBS e do IBS (LC 214/2025, art. 12, § 2º)
        UnaryOperator<BigDecimal> base = preco -> preco.subtract(parcela(preco, icms)).subtract(parcela(preco, iss));

        List<String> avisos = new ArrayList<>();
        BigDecimal preco;
        if (input.formacaoPreco() == FormacaoPreco.CUSTO_E_MARGEM) {
            preco = precoPorMargem(input, porDentro);
        } else if (Boolean.FALSE.equals(input.precoIncluiCbsIbs())) {
            preco = input.preco();
        } else {
            preco = descontarPorFora(input, aliquotas, porDentro, base);
        }

        BigDecimal baseCbsIbs = base.apply(preco);
        CbsIbs cbsIbs = motorRegular.calcular(input, aliquotas, baseCbsIbs);
        BigDecimal precoFinal = preco.add(cbsIbs.total());

        List<PrecoOutput.Tributo> tributos = new ArrayList<>();
        tributos.add(new PrecoOutput.Tributo("CBS", cbsIbs.aliquotaCbs(), baseCbsIbs, cbsIbs.cbs(), Forma.POR_FORA,
                Origem.CALCULADO));
        tributos.add(new PrecoOutput.Tributo("IBS", cbsIbs.aliquotaIbs(), baseCbsIbs, cbsIbs.ibs(), Forma.POR_FORA,
                Origem.CALCULADO));
        informado("ICMS", icms, preco, tributos);
        informado("ISS", iss, preco, tributos);

        if (porDentro.signum() == 0) {
            avisos.add("Nenhum ICMS ou ISS foi informado. Eles continuam existindo em 2027 e 2028: se a venda paga "
                    + "um deles, o lucro real será menor que o mostrado.");
        }
        if (input.formacaoPreco() == FormacaoPreco.PRECO_DEFINIDO && !Boolean.FALSE.equals(input.precoIncluiCbsIbs())
                && precoFinal.compareTo(input.preco()) != 0) {
            avisos.add("Pelo arredondamento dos centavos, o total mais próximo do preço informado é R$ "
                    + precoFinal.toPlainString().replace('.', ',') + ".");
        }
        avisarSemCodigo(input, avisos);
        return montar(input, preco, precoFinal, tributos, null, FORA_REGULAR, avisos);
    }

    private static Aliquotas aliquotas(PrecoInput input, PrecoInput.Regular dados) {
        BigDecimal cbs = dados.aliquotaCbs();
        if (cbs == null) {
            if (input.data().getYear() != PRIMEIRO_ANO) {
                throw PrecoException.validacao("A alíquota da CBS de " + input.data().getYear()
                        + " ainda não está gravada na calculadora. Informe regular.aliquotaCbs.");
            }
            cbs = CBS_2027;
        }
        return new Aliquotas(cbs,
                dados.aliquotaIbsEstadual() == null ? IBS_2027_2028 : dados.aliquotaIbsEstadual(),
                dados.aliquotaIbsMunicipal() == null ? IBS_2027_2028 : dados.aliquotaIbsMunicipal());
    }

    /** Preço sem CBS e IBS cujo total com eles mais se aproxima do preço informado. */
    private BigDecimal descontarPorFora(PrecoInput input, Aliquotas aliquotas, BigDecimal porDentro,
            UnaryOperator<BigDecimal> base) {
        BigDecimal total = input.preco();
        CbsIbs amostra = motorRegular.calcular(input, aliquotas, total);
        BigDecimal porFora = percentualParaFracao(amostra.aliquotaCbs().add(amostra.aliquotaIbs()));
        BigDecimal fatorBase = ONE.subtract(percentualParaFracao(porDentro));
        BigDecimal preco = arredondarValorFiscal(dividir(total, ONE.add(fatorBase.multiply(porFora))));

        BigDecimal melhor = preco;
        BigDecimal menorDiferenca = null;
        for (int tentativa = 0; tentativa < 3; tentativa++) {
            BigDecimal diferenca = total.subtract(preco)
                    .subtract(motorRegular.calcular(input, aliquotas, base.apply(preco)).total());
            if (menorDiferenca == null || diferenca.abs().compareTo(menorDiferenca) < 0) {
                melhor = preco;
                menorDiferenca = diferenca.abs();
            }
            if (diferenca.signum() == 0) {
                break;
            }
            preco = preco.add(diferenca);
        }
        return melhor;
    }

    private static void informado(String nome, BigDecimal aliquota, BigDecimal preco,
            List<PrecoOutput.Tributo> tributos) {
        if (aliquota.signum() > 0) {
            tributos.add(new PrecoOutput.Tributo(nome, aliquota, preco, parcela(preco, aliquota), Forma.POR_DENTRO,
                    Origem.INFORMADO));
        }
    }

    // ─── Simples Nacional ─────────────────────────────────────────────────────

    private PrecoOutput simples(PrecoInput input) {
        PrecoInput.Simples dados = input.simples();
        if (dados == null) {
            throw PrecoException.validacao("Informe os dados do Simples Nacional: receita dos últimos 12 meses e "
                    + "atividade.");
        }
        BigDecimal receita = dados.receitaBruta12Meses();
        if (receita.compareTo(TabelaSimplesNacional.LIMITE_RECEITA) > 0) {
            throw PrecoException.validacao("Receita acima de R$ 3,6 milhões em 12 meses ainda não é atendida: nela o "
                    + "ICMS, o ISS e o IBS são pagos fora do Simples.");
        }
        AtividadeSimples atividade = AtividadeSimples.doCodigo(dados.atividade());
        Anexo anexo = atividade.anexo(receita, dados.folha12Meses());
        Map<Tributo, BigDecimal> aliquotas = atividade.aliquotasDas(anexo, receita);
        BigDecimal das = aliquotas.values().stream().reduce(ZERO, BigDecimal::add);

        if (input.ncm() != null) {
            // Confere o NCM e recusa produto sujeito ao Imposto Seletivo, que a api-simples-nacional não verifica
            motorRegular.calcular(input, Aliquotas.ZERADAS, ONE);
        }

        BigDecimal preco = input.formacaoPreco() == FormacaoPreco.CUSTO_E_MARGEM ? precoPorMargem(input, das)
                : input.preco();
        Destaque destaque = simplesNacionalClient.calcular(input, atividade, anexo, par(anexo, receita, true),
                par(anexo, receita, false), preco);

        List<PrecoOutput.Tributo> tributos = new ArrayList<>();
        // Rateio dos centavos: a soma dos tributos fecha com o DAS da venda
        Iterator<BigDecimal> valores = ratearValorFiscal(aliquotas.values().stream()
                .map(aliquota -> preco.multiply(percentualParaFracao(aliquota))).toList()).iterator();
        aliquotas.forEach((tributo, aliquota) -> tributos.add(new PrecoOutput.Tributo(tributo.name(),
                publicar(aliquota), preco, valores.next(), Forma.DENTRO_DO_DAS, Origem.CALCULADO)));

        List<String> avisos = new ArrayList<>();
        if (receita.signum() == 0) {
            avisos.add("Receita dos últimos 12 meses igual a zero: foi usada a primeira faixa.");
        }
        if (anexo == Anexo.IV) {
            avisos.add("No Anexo IV, a contribuição patronal ao INSS é paga fora do DAS e não está no cálculo.");
        }
        if ("08".equals(atividade.codigo())) {
            avisos.add("O ISS em valor fixo, pago ao município, não está no cálculo.");
        }
        avisarSemCodigo(input, avisos);
        PrecoOutput.Simples enquadramento = new PrecoOutput.Simples(anexo.name(),
                TabelaSimplesNacional.faixa(receita), publicar(das), destaque.cbs(), destaque.ibs());
        return montar(input, preco, preco, tributos, enquadramento, FORA_SIMPLES, avisos);
    }

    private static Par par(Anexo anexo, BigDecimal receita, boolean redistribuirIss) {
        Map<Tributo, BigDecimal> aliquotas = TabelaSimplesNacional.aliquotasPorTributo(anexo, receita, redistribuirIss);
        return new Par(aliquotas.get(Tributo.CBS), aliquotas.get(Tributo.IBS));
    }

    // ─── Comum ────────────────────────────────────────────────────────────────

    private static void validar(PrecoInput input) {
        int ano = input.data().getYear();
        if (ano < PRIMEIRO_ANO || ano > ULTIMO_ANO) {
            throw PrecoException.validacao("O cálculo de preço cobre vendas de 2027 e 2028. Em 2026 a CBS e o IBS "
                    + "estão em teste e ainda valem PIS e Cofins, que esta calculadora não calcula.");
        }
        if (input.formacaoPreco() == FormacaoPreco.PRECO_DEFINIDO) {
            if (input.preco() == null) {
                throw PrecoException.validacao("Informe o preço.");
            }
            return;
        }
        if (input.custo() == null || input.custo().signum() == 0 || input.margem() == null) {
            throw PrecoException.validacao("Informe o custo, maior que zero, e a margem.");
        }
    }

    /** Preço que cobre o custo, os tributos por dentro e a margem pedida. */
    private static BigDecimal precoPorMargem(PrecoInput input, BigDecimal porDentro) {
        BigDecimal margem = percentualParaFracao(input.margem());
        BigDecimal sobra = ONE.subtract(percentualParaFracao(porDentro));
        BigDecimal custoComMargem = input.custo();
        if (input.tipoMargemOuPadrao() == TipoMargem.SOBRE_PRECO) {
            sobra = sobra.subtract(margem);
        } else {
            custoComMargem = custoComMargem.multiply(ONE.add(margem));
        }
        if (sobra.signum() <= 0) {
            throw PrecoException.validacao("A margem somada aos impostos chega a 100% do preço ou mais. Reduza a "
                    + "margem ou use a margem sobre o custo.");
        }
        return arredondarValorFiscal(dividir(custoComMargem, sobra));
    }

    private static PrecoOutput montar(PrecoInput input, BigDecimal preco, BigDecimal precoFinal,
            List<PrecoOutput.Tributo> tributos, PrecoOutput.Simples simples, List<String> foraDoCalculo,
            List<String> avisos) {
        BigDecimal total = tributos.stream().map(PrecoOutput.Tributo::valor).reduce(ZERO, BigDecimal::add);
        BigDecimal custo = input.custo();
        BigDecimal lucro = null;
        BigDecimal margemPreco = null;
        BigDecimal margemCusto = null;
        if (custo != null) {
            lucro = precoFinal.subtract(total).subtract(custo);
            margemPreco = percentual(lucro, preco);
            margemCusto = custo.signum() == 0 ? null : percentual(lucro, custo);
            if (lucro.signum() < 0) {
                avisos.add("Neste preço a venda dá prejuízo.");
            }
        }
        return new PrecoOutput(input.tipoEmpresa(), precoFinal, preco, total, custo, lucro, margemPreco, margemCusto,
                tributos, simples, foraDoCalculo, avisos);
    }

    private static void avisarSemCodigo(PrecoInput input, List<String> avisos) {
        if (input.ncm() == null && input.nbs() == null) {
            avisos.add("Sem o código do produto (NCM) ou do serviço (NBS), a calculadora não confere se ele combina "
                    + "com a classificação tributária nem se paga Imposto Seletivo.");
        }
    }

    private static BigDecimal parcela(BigDecimal valor, BigDecimal aliquota) {
        return arredondarValorFiscal(valor.multiply(percentualParaFracao(aliquota)));
    }

    private static BigDecimal percentual(BigDecimal parte, BigDecimal todo) {
        return arredondarAliquota(fracaoParaPercentual(dividir(parte, todo)), 2);
    }

    private static BigDecimal publicar(BigDecimal aliquota) {
        return arredondarAliquota(aliquota, 4);
    }

    private static BigDecimal ouZero(BigDecimal valor) {
        return valor == null ? ZERO : valor;
    }
}
