package it.proloconerito.documenti;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import it.proloconerito.archivio.ArchivioFile;
import it.proloconerito.documenti.DocumentiRepository.FileCaricato;

/**
 * Caricamento dei documenti: il tipo del file si riconosce dai primi byte (non dal nome né da
 * quello che dichiara il browser), si calcola lo SHA-256, si salva il file nell'archivio e poi
 * la riga nel database. Se la riga non si salva, il file appena caricato si elimina.
 */
@Service
public class DocumentiService {

    private static final Logger log = LoggerFactory.getLogger(DocumentiService.class);

    /** Uguale a spring.servlet.multipart.max-file-size in application.yaml. */
    public static final long DIMENSIONE_MASSIMA = 20L * 1024 * 1024;

    /** I tipi ammessi, riconosciuti dall'inizio del file. */
    enum TipoFile {
        PDF("application/pdf", ".pdf", new byte[] {'%', 'P', 'D', 'F', '-'}),
        JPEG("image/jpeg", ".jpg", new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}),
        PNG("image/png", ".png", new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'});

        final String mime;
        final String estensione;
        final byte[] firma;

        TipoFile(String mime, String estensione, byte[] firma) {
            this.mime = mime;
            this.estensione = estensione;
            this.firma = firma;
        }

        static TipoFile riconosci(byte[] inizio) {
            for (TipoFile tipo : values()) {
                if (inizio.length >= tipo.firma.length
                        && Arrays.equals(inizio, 0, tipo.firma.length, tipo.firma, 0, tipo.firma.length)) {
                    return tipo;
                }
            }
            return null;
        }
    }

    private final DocumentiRepository documenti;
    private final ArchivioFile archivio;

    public DocumentiService(DocumentiRepository documenti, ArchivioFile archivio) {
        this.documenti = documenti;
        this.archivio = archivio;
    }

    /**
     * Carica un nuovo documento.
     *
     * @throws FileNonValido        se il file manca, è troppo grande o non è PDF/JPEG/PNG
     * @throws it.proloconerito.archivio.ArchivioNonDisponibile se l'archivio non risponde
     */
    public long carica(DocumentoForm form, MultipartFile file, long caricatoDa) {
        if (file == null || file.isEmpty()) {
            throw new FileNonValido("Scegli il file da caricare");
        }
        if (file.getSize() > DIMENSIONE_MASSIMA) {
            throw new FileNonValido("Il file è troppo grande: al massimo " + DIMENSIONE_MASSIMA / (1024 * 1024) + " MB");
        }
        Path temporaneo = null;
        try {
            temporaneo = Files.createTempFile("proloco-documento-", ".tmp");
            var digest = MessageDigest.getInstance("SHA-256");
            try (InputStream in = new DigestInputStream(file.getInputStream(), digest)) {
                Files.copy(in, temporaneo, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            TipoFile tipo = tipo(temporaneo);
            if (tipo == null) {
                throw new FileNonValido("Si possono caricare solo PDF e foto (JPEG o PNG)");
            }
            var caricato = new FileCaricato("documenti/" + UUID.randomUUID(), nomeFile(file.getOriginalFilename(), tipo),
                    tipo.mime, Files.size(temporaneo), HexFormat.of().formatHex(digest.digest()));

            archivio.salva(caricato.chiave(), temporaneo, caricato.tipoMime());
            try {
                return documenti.inserisci(form, caricato, caricatoDa);
            } catch (RuntimeException e) {
                eliminaSenzaErrori(caricato.chiave());
                throw e;
            }
        } catch (IOException e) {
            throw new FileNonValido("Non è stato possibile leggere il file caricato. Riprova.");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        } finally {
            if (temporaneo != null) {
                try {
                    Files.deleteIfExists(temporaneo);
                } catch (IOException e) {
                    log.warn("File temporaneo non eliminato: {}", temporaneo);
                }
            }
        }
    }

    private static TipoFile tipo(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            return TipoFile.riconosci(in.readNBytes(8));
        }
    }

    /**
     * Il nome da mostrare e da usare nel download: solo l'ultima parte (alcuni browser mandano il
     * percorso intero), senza caratteri di controllo, con l'estensione giusta per il tipo.
     */
    static String nomeFile(String originale, TipoFile tipo) {
        String nome = originale == null ? "" : originale;
        nome = nome.substring(Math.max(nome.lastIndexOf('/'), nome.lastIndexOf('\\')) + 1);
        nome = nome.replaceAll("[\\p{Cntrl}\"]", "").strip();
        int punto = nome.lastIndexOf('.');
        String base = punto > 0 ? nome.substring(0, punto) : nome;
        String estensione = punto > 0 ? nome.substring(punto).toLowerCase(Locale.ROOT) : "";
        if (base.isBlank()) {
            base = "documento";
        }
        boolean estensioneGiusta = estensione.equals(tipo.estensione)
                || (tipo == TipoFile.JPEG && estensione.equals(".jpeg"));
        if (!estensioneGiusta) {
            estensione = tipo.estensione;
        }
        if (base.length() + estensione.length() > 200) {
            base = base.substring(0, 200 - estensione.length());
        }
        return base + estensione;
    }

    private void eliminaSenzaErrori(String chiave) {
        try {
            archivio.elimina(chiave);
        } catch (RuntimeException e) {
            log.warn("File {} rimasto nell'archivio senza documento: {}", chiave, e.getMessage());
        }
    }

    /** Il file caricato non va bene: il messaggio è per chi usa l'app. */
    public static class FileNonValido extends RuntimeException {

        public FileNonValido(String messaggio) {
            super(messaggio);
        }
    }
}
