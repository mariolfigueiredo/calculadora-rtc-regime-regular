package br.gov.serpro.rtc.config.security;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.List;

/**
 * Comandos de administração das chaves, executados no lugar da aplicação:
 * {@code chave criar NOME}, {@code chave revogar NOME} e {@code chave listar}.
 */
public final class ComandoChave {

    private static final String USO = "Uso: chave criar NOME | chave revogar NOME | chave listar";

    private ComandoChave() {
    }

    public static boolean reconhece(String[] args) {
        return args.length > 0 && "chave".equals(args[0]);
    }

    /** @return código de saída do processo */
    public static int executar(String[] args) {
        String arquivo = System.getenv().getOrDefault("ACESSO_ARQUIVO", ChavesAcesso.ARQUIVO_PADRAO);
        return executar(args, new ChavesAcesso(Path.of(arquivo)), System.out);
    }

    static int executar(String[] args, ChavesAcesso chaves, PrintStream saida) {
        String acao = args.length > 1 ? args[1] : "";
        String nome = String.join(" ", List.of(args).subList(Math.min(2, args.length), args.length));
        try {
            if ("criar".equals(acao) && !nome.isEmpty()) {
                saida.println("Chave de \"" + nome + "\": " + chaves.criar(nome));
                saida.println("Guarde-a agora: ela não será mostrada de novo.");
            } else if ("revogar".equals(acao) && !nome.isEmpty()) {
                chaves.revogar(nome);
                saida.println("Chave de \"" + nome + "\" revogada.");
            } else if ("listar".equals(acao) && nome.isEmpty()) {
                List<String> nomes = chaves.nomes();
                saida.println(nomes.isEmpty() ? "Nenhuma chave criada." : String.join(System.lineSeparator(), nomes));
            } else {
                saida.println(USO);
                return 1;
            }
            return 0;
        } catch (IllegalArgumentException e) {
            saida.println(e.getMessage());
        } catch (IOException e) {
            saida.println("Não foi possível usar o arquivo de chaves: " + e);
        }
        return 1;
    }
}
