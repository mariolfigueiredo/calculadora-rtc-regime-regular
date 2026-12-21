package br.gov.serpro.rtc.config.security;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Properties;

/**
 * Chaves de acesso guardadas em arquivo, uma por pessoa ou sistema. O arquivo
 * tem só o SHA-256 de cada chave e o nome do dono ({@code hash=nome}): a chave
 * tem 256 bits aleatórios, então o hash simples basta. O arquivo é lido a cada
 * consulta, para que criar ou revogar valha sem reiniciar a aplicação.
 */
public class ChavesAcesso {

    public static final String ARQUIVO_PADRAO = "./calculadora/acessos.properties";

    private static final String NOME_VALIDO = "[\\p{L}\\d][\\p{L}\\d ._-]{0,59}";
    private static final int BYTES_CHAVE = 32;

    private final Path arquivo;

    public ChavesAcesso(Path arquivo) {
        this.arquivo = arquivo;
    }

    /** Nome do dono da chave, ou vazio se ela não existe ou foi revogada. */
    public Optional<String> dono(String chave) throws IOException {
        return Optional.ofNullable(ler().getProperty(hash(chave)));
    }

    public List<String> nomes() throws IOException {
        return ler().values().stream().map(Object::toString).sorted().toList();
    }

    /** Cria a chave e a devolve. É a única vez em que ela pode ser vista. */
    public String criar(String nome) throws IOException {
        if (!nome.matches(NOME_VALIDO)) {
            throw new IllegalArgumentException(
                    "Use no nome até 60 letras, números, espaços, pontos, hifens ou sublinhados. "
                            + "Se o problema for um acento, escreva sem ele.");
        }
        Properties chaves = ler();
        if (chaves.containsValue(nome)) {
            throw new IllegalArgumentException("Já existe uma chave para \"" + nome + "\". Revogue-a ou use outro nome.");
        }
        byte[] aleatorio = new byte[BYTES_CHAVE];
        new SecureRandom().nextBytes(aleatorio);
        String chave = "rtc_" + Base64.getUrlEncoder().withoutPadding().encodeToString(aleatorio);
        chaves.setProperty(hash(chave), nome);
        gravar(chaves);
        return chave;
    }

    public void revogar(String nome) throws IOException {
        Properties chaves = ler();
        if (!chaves.values().removeIf(nome::equals)) {
            throw new IllegalArgumentException("Não existe chave para \"" + nome + "\".");
        }
        gravar(chaves);
    }

    private Properties ler() throws IOException {
        Properties chaves = new Properties();
        try (Reader leitor = Files.newBufferedReader(arquivo, UTF_8)) {
            chaves.load(leitor);
        } catch (NoSuchFileException e) {
            // Sem arquivo, nenhuma chave vale.
        }
        return chaves;
    }

    /** Troca o arquivo de uma vez, para a aplicação nunca ler um arquivo pela metade. */
    private void gravar(Properties chaves) throws IOException {
        Path destino = arquivo.toAbsolutePath();
        Files.createDirectories(destino.getParent());
        Path temporario = Files.createTempFile(destino.getParent(), "acessos", ".tmp");
        try {
            try (Writer escritor = Files.newBufferedWriter(temporario, UTF_8)) {
                chaves.store(escritor, null);
            }
            Files.move(temporario, destino, REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporario);
        }
    }

    private static String hash(String chave) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(chave.getBytes(UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
