package br.gov.serpro.rtc.classificacao;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import br.gov.serpro.rtc.domain.model.entity.ClassificacaoTributaria;
import br.gov.serpro.rtc.domain.model.entity.NcmAplicavel;

/** Consulta, a partir do NCM, as classificações da CBS e do IBS que o listam. */
public interface VinculoNcmRepository extends Repository<NcmAplicavel, Long> {

    /*
     * A tabela também guarda os vínculos do Imposto Seletivo, que reusa os
     * mesmos códigos com outro significado (200003, por exemplo); por isso o
     * filtro pelo tributo da situação tributária.
     */
    @Query("""
            SELECT new br.gov.serpro.rtc.classificacao.VinculoNcm(
                c.id, c.codigo, c.descricao, s.codigo, a.numero, a.numeroItem, a.textoItem,
                NOT EXISTS (
                    SELECT 1 FROM ExcecaoNcmAplicavel e
                    WHERE e.ncmAplicavel = n
                    AND :data BETWEEN e.inicioVigencia AND COALESCE(e.fimVigencia, :data)))
            FROM NcmAplicavel n
            JOIN n.classificacaoTributaria c
            JOIN c.situacaoTributaria s
            LEFT JOIN n.anexo a
            WHERE n.ncm = SUBSTRING(:ncm, 1, LENGTH(n.ncm))
            AND :data BETWEEN n.inicioVigencia AND COALESCE(n.fimVigencia, :data)
            AND :data BETWEEN c.inicioVigencia AND COALESCE(c.fimVigencia, :data)
            AND EXISTS (
                SELECT 1 FROM TributoSituacaoTributaria ts
                WHERE ts.situacaoTributaria = s AND ts.tributo.sigla = 'CBS'
                AND :data BETWEEN ts.inicioVigencia AND COALESCE(ts.fimVigencia, :data))
            ORDER BY c.codigo, n.id
            """)
    List<VinculoNcm> buscarVinculos(@Param("ncm") String ncm, @Param("data") LocalDate data);

    @Query("""
            FROM ClassificacaoTributaria c
            JOIN FETCH c.situacaoTributaria s
            WHERE c.codigo IN :codigos
            AND :data BETWEEN c.inicioVigencia AND COALESCE(c.fimVigencia, :data)
            AND EXISTS (
                SELECT 1 FROM TributoSituacaoTributaria ts
                WHERE ts.situacaoTributaria = s AND ts.tributo.sigla = 'CBS'
                AND :data BETWEEN ts.inicioVigencia AND COALESCE(ts.fimVigencia, :data))
            ORDER BY c.codigo
            """)
    List<ClassificacaoTributaria> buscarClassificacoes(
            @Param("codigos") List<String> codigos, @Param("data") LocalDate data);
}
