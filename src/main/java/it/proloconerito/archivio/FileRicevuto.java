package it.proloconerito.archivio;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.multipart.MultipartFile;

/**
 * Un file caricato dall'utente, copiato in una cartella temporanea e controllato: il tipo si
 * riconosce dai primi byte (non dal nome né da quello che dichiara il browser), con SHA-256 e
 * nome pulito. Va chiuso (try-with-resources) per cancellare la copia temporanea.
 */
public final class FileRicevuto implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(FileRicevuto.class);

    /** I tipi ammessi, riconosciuti dall'inizio del file. */
    public enum Tipo {
        PDF("application/pdf", ".pdf", new byte[] {'%', 'P', 'D', 'F', '-'}),
        JPEG("image/jpeg", ".jpg", new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}),
        PNG("image/png", ".png", new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'});

        private final String mime;
        private final String estensione;
        private final byte[] firma;

        Tipo(String mime, String estensione, byte[] firma) {
            this.mime = mime;
            this.estensione = estensione;
            this.firma = firma;
        }

        public String mime() {
            return mime;
        }

        static Tipo riconosci(byte[] inizio) {
            for (Tipo tipo : values()) {
                if (inizio.length >= tipo.firma.length
                        && Arrays.equals(inizio, 0, tipo.firma.length, tipo.firma, 0, tipo.firma.length)) {
                    return tipo;
                }
            }
            return null;
        }
    }

    /** Il file non va bene: il messaggio è per chi usa l'app. */
    public static class NonValido extends RuntimeException {

        public NonValido(String messaggio) {
            super(messaggio);
        }
    }

    private final Path percorso;
    private final Tipo tipo;
    private final String nome;
    private final long dimensione;
    private final String sha256;

    private FileRicevuto(Path percorso, Tipo tipo, String nome, long dimensione, String sha256) {
        this.percorso = percorso;
        this.tipo = tipo;
        this.nome = nome;
        this.dimensione = dimensione;
        this.sha256 = sha256;
    }

    /**
     * Copia e controlla il file caricato.
     *
     * @throws NonValido se manca, è troppo grande o non è PDF, JPEG o PNG
     */
    public static FileRicevuto da(MultipartFile file, long dimensioneMassima) {
        if (file == null || file.isEmpty()) {
            throw new NonValido("Scegli il file da caricare");
        }
        if (file.getSize() > dimensioneMassima) {
            throw new NonValido("Il file " + nomeMostrabile(file) + " è troppo grande: al massimo "
                    + dimensioneMassima / (1024 * 1024) + " MB");
        }
        Path temporaneo = null;
        try {
            temporaneo = Files.createTempFile("proloco-caricamento-", ".tmp");
            var digest = MessageDigest.getInstance("SHA-256");
            try (InputStream in = new DigestInputStream(file.getInputStream(), digest)) {
                Files.copy(in, temporaneo, StandardCopyOption.REPLACE_EXISTING);
            }
            Tipo tipo;
            try (InputStream in = Files.newInputStream(temporaneo)) {
                tipo = Tipo.riconosci(in.readNBytes(8));
            }
            if (tipo == null) {
                throw new NonValido("Il file " + nomeMostrabile(file) + " non è un PDF né una foto (JPEG o PNG)");
            }
            var ricevuto = new FileRicevuto(temporaneo, tipo, nomeFile(file.getOriginalFilename(), tipo),
                    Files.size(temporaneo), HexFormat.of().formatHex(digest.digest()));
            temporaneo = null;
            return ricevuto;
        } catch (IOException e) {
            throw new NonValido("Non è stato possibile leggere il file caricato. Riprova.");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        } finally {
            cancella(temporaneo);
        }
    }

    private static String nomeMostrabile(MultipartFile file) {
        String nome = file.getOriginalFilename();
        return nome == null || nome.isBlank() ? "" : "\"" + nomeFile(nome, null) + "\"";
    }

    /**
     * Il nome da mostrare e da usare nel download: solo l'ultima parte (alcuni browser mandano il
     * percorso intero), senza caratteri di controllo, con l'estensione giusta per il tipo.
     */
    static String nomeFile(String originale, Tipo tipo) {
        String nome = originale == null ? "" : originale;
        nome = nome.substring(Math.max(nome.lastIndexOf('/'), nome.lastIndexOf('\\')) + 1);
        nome = nome.replaceAll("[\\p{Cntrl}\"]", "").strip();
        if (tipo == null) {
            return nome;
        }
        int punto = nome.lastIndexOf('.');
        String base = punto > 0 ? nome.substring(0, punto) : nome;
        String estensione = punto > 0 ? nome.substring(punto).toLowerCase(Locale.ROOT) : "";
        if (base.isBlank()) {
            base = "documento";
        }
        boolean estensioneGiusta = estensione.equals(tipo.estensione)
                || (tipo == Tipo.JPEG && estensione.equals(".jpeg"));
        if (!estensioneGiusta) {
            estensione = tipo.estensione;
        }
        if (base.length() + estensione.length() > 200) {
            base = base.substring(0, 200 - estensione.length());
        }
        return base + estensione;
    }

    public Path percorso() {
        return percorso;
    }

    public Tipo tipo() {
        return tipo;
    }

    public String mime() {
        return tipo.mime;
    }

    public String nome() {
        return nome;
    }

    public long dimensione() {
        return dimensione;
    }

    public String sha256() {
        return sha256;
    }

    @Override
    public void close() {
        cancella(percorso);
    }

    private static void cancella(Path file) {
        if (file == null) {
            return;
        }
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            log.warn("File temporaneo non eliminato: {}", file);
        }
    }
}
