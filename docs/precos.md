# Impostos e preços

`POST /api/calculadora/precos` calcula o preço e os impostos de um produto ou serviço para empresa do regime regular ou do Simples Nacional. A tela fica em `http://localhost:8080/api/precos.html`.

## Como executar

1. Suba esta aplicação (porta 8080), como descrito no [README](../README.md).
2. Para o Simples Nacional, suba também a `api-simples-nacional` (porta 8082), do projeto `calculadora-rtc-simples-nacional`. Sem ela, só o regime regular funciona; o Simples responde HTTP 502.

O endereço da `api-simples-nacional` muda pela propriedade `precos.simples-nacional.url` (padrão `http://localhost:8082/api`).

## Como chamar de outro endereço

Por padrão, o navegador só deixa chamar o cálculo a partir da própria aplicação. Para uma tela publicada em outro endereço, como o Dashboard Gerenciador, informe a origem dela (protocolo, domínio e porta, sem caminho). Separe várias por vírgula e não use `*`.

Linux/macOS:

```bash
APP_CORS_ALLOWED_ORIGINS=https://painel.empresa.com.br ./mvnw spring-boot:run -Dspring-boot.run.profiles=offline
```

Windows (cmd):

```bat
set "APP_CORS_ALLOWED_ORIGINS=https://painel.empresa.com.br"
mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=offline"
```

A liberação vale só para `POST /api/calculadora/precos`. Uma página aberta direto do disco (`file://`) não tem origem válida: sirva-a por HTTP.

## Exemplos

Empresa regular, a partir do custo e da margem:

```bash
curl -X POST http://localhost:8080/api/calculadora/precos -H 'Content-Type: application/json' -d '{
  "tipoEmpresa": "REGULAR", "formacaoPreco": "CUSTO_E_MARGEM", "data": "2027-03-10",
  "custo": 100, "margem": 20, "regular": { "aliquotaIcms": 18 } }'
```

Simples Nacional, a partir de um preço já definido:

```bash
curl -X POST http://localhost:8080/api/calculadora/precos -H 'Content-Type: application/json' -d '{
  "tipoEmpresa": "SIMPLES_NACIONAL", "formacaoPreco": "PRECO_DEFINIDO", "data": "2027-03-10",
  "preco": 200, "custo": 100, "simples": { "receitaBruta12Meses": 500000, "atividade": "01" } }'
```

Todos os campos estão no Swagger, no grupo "Impostos e preços".

## Como o preço é formado

| | Regular | Simples Nacional |
|---|---|---|
| CBS e IBS | Somados ao preço; cálculo oficial deste projeto | Dentro do DAS |
| ICMS e ISS | Dentro do preço, com a alíquota **informada** por quem usa | Dentro do DAS, conforme a atividade |
| IRPJ, CSLL, INSS patronal, IPI | Fora do cálculo | Dentro do DAS, conforme o anexo |

- **Margem:** por padrão, incide sobre o preço sem CBS e IBS por fora. Com `tipoMargem: SOBRE_CUSTO`, incide sobre o custo.
- **Custo:** informe já sem os tributos que a empresa recupera como crédito.
- **Preço definido (Regular):** por padrão é o total que o cliente paga. Com `precoIncluiCbsIbs: false`, a CBS e o IBS são somados a ele.
- **ICMS (Regular):** incide sobre o preço sem CBS e IBS.
- **CBS e IBS no Simples:** os valores em `tributos` são a parte do DAS com a alíquota inteira. Os de `simples.cbsDocumentoFiscal` e `simples.ibsDocumentoFiscal` vêm da `api-simples-nacional` e seguem o arredondamento do documento fiscal (na NFS-e, alíquota com 2 casas).

## Alíquotas gravadas

- **CBS de 2027:** 10,4% (referência de 10,5% da Resolução do Senado 61/2026, menos 0,1 ponto do art. 347 da LC 214/2025). Para 2028, informe `regular.aliquotaCbs`.
- **IBS de 2027 e 2028:** 0,05% estadual e 0,05% municipal.
- **Simples Nacional:** Anexos I a V de 2027 e 2028 (LC 214/2025; Resoluções CGSN 190/2026 e 196/2026), em `TabelaSimplesNacional`.

## O que não é atendido

- Vendas de 2026 e depois de 2028.
- Imposto Seletivo e classificações monofásicas. Com o NCM ou o NBS informado, o regime regular recusa o item sujeito ao Imposto Seletivo; o Simples confere só o NCM.
- Substituição tributária, diferencial de alíquota, FCP e ISS retido.
- MEI, receita acima de R$ 3,6 milhões em 12 meses e a opção do Simples de pagar CBS e IBS pelo regime regular.
