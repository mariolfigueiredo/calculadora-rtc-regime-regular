# cClassTrib a partir do NCM

`/api/calculadora/ncm/classificacoes` recebe o NCM de um ou vários produtos e devolve as classificações tributárias (cClassTrib) da CBS e do IBS possíveis para cada um.

## De onde vêm os dados

Da base da Receita Federal distribuída com esta calculadora (tabelas `NCM_APLICAVEL`, `EXCECAO_NCM_APLICAVEL` e `ANEXO`), que liga os NCMs aos anexos da LC 214/2025. É a mesma base com que o cálculo aceita ou recusa o par NCM e cClassTrib. O campo `versaoBase` da resposta informa a versão consultada. A base só muda quando o repositório é atualizado com uma nova versão da Receita.

## O que a consulta não faz

O NCM sozinho não define o cClassTrib, por isso a API devolve opções e não escolhe:

- O mesmo NCM pode ter mais de uma classificação. A bengala (6602.00.00), por exemplo, muda de classificação quando o comprador é órgão público.
- Mesmo com uma opção só, o produto precisa corresponder ao texto do item do anexo (`itens[].texto`). O NCM 1905.90.90 está no Anexo I apenas para o pão francês.
- Medicamentos, produtos de saúde menstrual, produtos in natura e livros têm classificação própria, mas a base oficial não traz lista de NCM para eles. Essas classificações vêm em `semListaDeNcm` e exigem conferência. O absorvente (9619.00.00) é um caso em que isso importa: o NCM está no Anexo VIII (200035, redução de 60%), mas há classificação própria com redução de 100% (200013).
- Classificações que dependem só da operação (exportação, doação, Zona Franca de Manaus e outras) não aparecem.
- O Imposto Seletivo não é tratado aqui; use `GET /dados-abertos/ncm`.

## Um produto

```bash
curl 'http://localhost:8080/api/calculadora/ncm/classificacoes?ncm=02011000&data=2027-01-15'
```

## Vários produtos

Até 1.000 por chamada. `codigo` é opcional e volta igual na resposta. O NCM pode ter pontos.

```bash
curl -X POST http://localhost:8080/api/calculadora/ncm/classificacoes \
  -H 'Content-Type: application/json' \
  -d '{"data":"2027-01-15","produtos":[{"codigo":"SKU-1","ncm":"0201.10.00"},{"codigo":"SKU-2","ncm":"66020000"}]}'
```

Resposta (resumida):

```json
{
  "data": "2027-01-15",
  "versaoBase": "V0074",
  "produtos": [
    {
      "codigo": "SKU-1",
      "ncm": "02011000",
      "resultado": "UMA_OPCAO",
      "opcoes": [
        {
          "cClassTrib": "200003",
          "cst": "200",
          "descricao": "Vendas de produtos destinados à alimentação humana (Anexo I)",
          "percentualReducaoCbs": 100.0,
          "percentualReducaoIbs": 100.0,
          "itens": [{ "anexo": "I", "item": "19", "texto": "Carnes bovina, suína, ..." }]
        }
      ]
    },
    { "codigo": "SKU-2", "ncm": "66020000", "resultado": "VARIAS_OPCOES", "opcoes": ["..."] }
  ],
  "regraGeral": { "cClassTrib": "000001", "cst": "000" },
  "semListaDeNcm": ["..."]
}
```

| `resultado` | Significado |
|---|---|
| `UMA_OPCAO` | Uma classificação lista o NCM |
| `VARIAS_OPCOES` | Mais de uma classificação lista o NCM |
| `NAO_LISTADO` | Nenhum anexo lista o NCM: vale a regra geral, salvo `semListaDeNcm` ou tratamento próprio da operação |
| `NCM_INVALIDO` | O NCM não tem 8 dígitos |
| `NCM_NAO_ENCONTRADO` | O NCM não existe ou não está vigente na data |

Um NCM com problema não interrompe os demais: a chamada responde 200 e o motivo vem no produto.
