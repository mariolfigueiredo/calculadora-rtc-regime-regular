# Controle de acesso

Toda consulta e todo cálculo exigem uma **chave de acesso**. Crie uma chave para cada pessoa ou sistema: assim dá para cortar o acesso de um sem afetar os outros.

Ficam abertos, sem chave: a tela `precos.html` (ela pede a chave antes de calcular), o Swagger e `/health`, usado pela hospedagem para saber se a aplicação está no ar.

## Criar, listar e revogar chaves

Na raiz do projeto, depois de gerar o JAR (ver [README](../README.md)):

```bash
java -jar target/api-regime-geral.jar chave criar Loja Centro
java -jar target/api-regime-geral.jar chave listar
java -jar target/api-regime-geral.jar chave revogar Loja Centro
```

- A chave aparece **uma única vez**, ao ser criada. Quem a perder precisa de outra.
- Criar e revogar valem na hora, sem reiniciar a aplicação.
- O arquivo `calculadora/acessos.properties` guarda só o nome e um código que confere a chave, nunca a chave. Ele não vai para o Git. Inclua-o no backup: sem ele, todas as chaves deixam de valer.

## Usar a chave

- **Na tela:** informe a chave quando ela for pedida. Ela fica guardada só até a aba ser fechada.
- **No Swagger:** botão "Authorize".
- **Em outro sistema:** envie o cabeçalho `X-API-Key` em cada chamada:

```bash
curl http://localhost:8080/api/calculadora/dados-abertos/versao -H 'X-API-Key: rtc_...'
```

Sem chave, ou com chave inválida ou revogada, a resposta é HTTP 401.

A chave dá acesso a quem a tiver. Em um site ou aplicativo próprio, guarde-a no servidor, nunca no código que vai para o navegador.

## Simples Nacional

A `api-simples-nacional` tem o mesmo controle, com arquivo de chaves próprio. Para o cálculo de preços do Simples funcionar:

1. No projeto `calculadora-rtc-simples-nacional`, crie uma chave: `java -jar target/api-simples-nacional.jar chave criar calculadora`.
2. Inicie esta aplicação com essa chave na variável de ambiente `PRECOS_SIMPLES_NACIONAL_CHAVE`.

## Configurações

| Variável de ambiente | Uso | Padrão |
|---|---|---|
| `ACESSO_ARQUIVO` | Local do arquivo de chaves (vale também para os comandos `chave`) | `./calculadora/acessos.properties` |
| `ACESSO_EXIGIR_CHAVE` | `false` libera tudo, só para uso no próprio computador | `true` |
| `PRECOS_SIMPLES_NACIONAL_CHAVE` | Chave usada para chamar a `api-simples-nacional` | vazio |

## Antes de publicar

- Use sempre **HTTPS**: sem ele, a chave trafega aberta. Em geral a hospedagem oferece.
- Guarde o arquivo de chaves em disco permanente. Em hospedagens que recriam o disco a cada publicação, aponte `ACESSO_ARQUIVO` para um volume.
- Não exponha a porta 9101 (métricas) nem, se só esta aplicação a usa, a `api-simples-nacional` (portas 8082 e 9103).
- As métricas em `/metrics` também passam a exigir a chave.
- Não há limite de chamadas por chave.
