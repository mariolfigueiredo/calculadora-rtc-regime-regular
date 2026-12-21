package br.gov.serpro.rtc.classificacao;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.toList;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import br.gov.serpro.rtc.classificacao.ClassificacaoNcmOutput.Classificacao;
import br.gov.serpro.rtc.classificacao.ClassificacaoNcmOutput.ItemAnexo;
import br.gov.serpro.rtc.classificacao.ClassificacaoNcmOutput.Produto;
import br.gov.serpro.rtc.classificacao.ClassificacaoNcmOutput.Resultado;
import br.gov.serpro.rtc.domain.model.entity.ClassificacaoTributaria;
import br.gov.serpro.rtc.domain.repository.NcmAplicavelRepository;
import br.gov.serpro.rtc.domain.repository.NcmRepository;
import br.gov.serpro.rtc.domain.repository.PercentualReducaoRepository;
import br.gov.serpro.rtc.domain.service.NcmAplicavelService;
import br.gov.serpro.rtc.domain.service.VersaoBaseDadosService;
import br.gov.serpro.rtc.domain.service.exception.NcmNaoVinculadaException;
import lombok.RequiredArgsConstructor;

/**
 * Lista as classificações tributárias (cClassTrib) da CBS e do IBS possíveis
 * para um NCM, conforme a base da Receita Federal distribuída com a
 * calculadora.
 * <p>
 * O NCM sozinho não define o cClassTrib: o mesmo código aparece em mais de um
 * anexo, e o enquadramento depende também do produto e de quem compra. Por isso
 * o serviço devolve opções com o texto legal de cada uma e nunca escolhe.
 */
@RequiredArgsConstructor
@Service
public class ClassificacaoNcmService {

    private static final String REGRA_GERAL = "000001";

    /**
     * Classificações definidas pelo produto cuja lista de NCM não existe na base
     * oficial: medicamentos (200009, 200010, 200032 e 200053), saúde menstrual
     * (200013), produtos in natura (200036) e livros, jornais e periódicos (410008).
     */
    private static final List<String> SEM_LISTA_DE_NCM =
            List.of("200009", "200010", "200013", "200032", "200036", "200053", "410008");

    private static final long TRIBUTO_CBS = 2L;
    private static final long TRIBUTO_IBS_UF = 3L;

    private final VinculoNcmRepository vinculoRepository;
    private final NcmRepository ncmRepository;
    private final NcmAplicavelRepository ncmAplicavelRepository;
    private final NcmAplicavelService ncmAplicavelService;
    private final PercentualReducaoRepository percentualReducaoRepository;
    private final VersaoBaseDadosService versaoBaseDadosService;

    public ClassificacaoNcmOutput classificar(ClassificacaoNcmInput input) {
        final LocalDate data = input.data();
        final Map<String, Produto> porNcm = new HashMap<>();
        final List<Produto> produtos = input.produtos().stream().map(p -> {
            final Produto r = porNcm.computeIfAbsent(p.ncm() == null ? "" : p.ncm().strip(), n -> classificar(n, data));
            return new Produto(p.codigo(), r.ncm(), r.descricaoNcm(), r.resultado(), r.mensagem(), r.opcoes());
        }).toList();

        return new ClassificacaoNcmOutput(data, versaoBaseDadosService.getUltimaVersao().getNumeroVersao(), produtos,
                buscarClassificacoes(List.of(REGRA_GERAL), data).stream().findFirst().orElse(null),
                buscarClassificacoes(SEM_LISTA_DE_NCM, data));
    }

    private Produto classificar(String informado, LocalDate data) {
        final String ncm = informado.replace(".", "");
        if (!ncm.matches("[0-9]{8}")) {
            return semOpcoes(informado, null, Resultado.NCM_INVALIDO, "O NCM deve ter exatamente 8 dígitos.");
        }
        if (!ncmRepository.existeNcm(ncm, data)) {
            return semOpcoes(ncm, null, Resultado.NCM_NAO_ENCONTRADO, "NCM inexistente ou não vigente na data informada.");
        }
        final String descricao = ncmRepository.buscarDescricaoNcm(ncm, 8, data).orElse(null);

        final Map<Long, List<VinculoNcm>> porClassificacao = vinculoRepository.buscarVinculos(ncm, data).stream()
                .collect(groupingBy(VinculoNcm::idClassificacao, LinkedHashMap::new, toList()));
        final List<Classificacao> opcoes = porClassificacao.values().stream()
                .filter(vinculos -> aceitaNaCalculadora(ncm, vinculos.getFirst(), data))
                .map(vinculos -> opcao(ncm, vinculos, data))
                .toList();

        return switch (opcoes.size()) {
            case 0 -> semOpcoes(ncm, descricao, Resultado.NAO_LISTADO,
                    "Nenhum anexo lista este NCM. Vale a regra geral, salvo se o produto se enquadrar em semListaDeNcm "
                            + "ou a operação tiver tratamento próprio.");
            case 1 -> new Produto(null, ncm, descricao, Resultado.UMA_OPCAO,
                    "Confira se o produto corresponde ao texto do item e a operação à descrição da classificação. "
                            + "Se não, vale a regra geral, salvo enquadramento em semListaDeNcm ou em outro "
                            + "tratamento próprio da operação.", opcoes);
            default -> new Produto(null, ncm, descricao, Resultado.VARIAS_OPCOES,
                    "Mais de uma classificação lista este NCM. A escolha depende do produto, de quem compra e da "
                            + "operação. Se nenhuma servir, vale a regra geral, salvo enquadramento em semListaDeNcm "
                            + "ou em outro tratamento próprio da operação.", opcoes);
        };
    }

    /** Usa a mesma crítica do cálculo, para que toda opção devolvida aqui seja aceita por ele. */
    private boolean aceitaNaCalculadora(String ncm, VinculoNcm vinculo, LocalDate data) {
        try {
            ncmAplicavelService.criticarNcmContraAnexo(
                    ncm, vinculo.idClassificacao(), vinculo.cClassTrib(), data, "CBS e IBS");
            return true;
        } catch (NcmNaoVinculadaException _) {
            return false;
        }
    }

    private Classificacao opcao(String ncm, List<VinculoNcm> vinculos, LocalDate data) {
        final VinculoNcm primeiro = vinculos.getFirst();
        // Quando uma exceção alcança o NCM, só as linhas sem exceção o sustentam.
        final boolean excepcionado = ncmAplicavelRepository.temExcecaoNcmAplicavel(ncm, primeiro.idClassificacao(), data);
        final List<ItemAnexo> itens = vinculos.stream()
                .filter(v -> !excepcionado || v.semExcecao())
                .filter(v -> v.anexo() != null)
                .map(v -> new ItemAnexo(v.anexo(), v.item(), v.textoItem()))
                .distinct()
                .toList();
        return classificacao(primeiro.idClassificacao(), primeiro.cClassTrib(), primeiro.cst(), primeiro.descricao(),
                itens, data);
    }

    private List<Classificacao> buscarClassificacoes(List<String> codigos, LocalDate data) {
        return vinculoRepository.buscarClassificacoes(codigos, data).stream()
                .map((ClassificacaoTributaria c) -> classificacao(c.getId(), c.getCodigo(),
                        c.getSituacaoTributaria().getCodigo(), c.getDescricao(), null, data))
                .toList();
    }

    private Classificacao classificacao(Long id, String cClassTrib, String cst, String descricao,
            List<ItemAnexo> itens, LocalDate data) {
        return new Classificacao(cClassTrib, cst, descricao,
                percentualReducaoRepository.buscar(id, TRIBUTO_CBS, data),
                percentualReducaoRepository.buscar(id, TRIBUTO_IBS_UF, data), itens);
    }

    private static Produto semOpcoes(String ncm, String descricao, Resultado resultado, String mensagem) {
        return new Produto(null, ncm, descricao, resultado, mensagem, List.of());
    }
}
