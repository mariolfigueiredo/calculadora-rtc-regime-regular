package br.gov.serpro.rtc.classificacao;

/**
 * Linha da tabela oficial que liga um NCM (ou um prefixo dele) a uma
 * classificação tributária da CBS e do IBS, com o item do anexo da LC 214/2025.
 *
 * @param semExcecao {@code true} quando a linha não tem nenhuma exceção vigente
 */
public record VinculoNcm(
        Long idClassificacao,
        String cClassTrib,
        String descricao,
        String cst,
        String anexo,
        String item,
        String textoItem,
        boolean semExcecao) {
}
