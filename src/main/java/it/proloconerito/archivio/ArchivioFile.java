package it.proloconerito.archivio;

import java.io.InputStream;
import java.nio.file.Path;
import java.util.regex.Pattern;

/**
 * Dove stanno i file caricati (documenti, poi giustificativi): bucket S3 in staging e
 * produzione (Oracle Object Storage), cartella su disco in locale. Nel database resta solo
 * la chiave. Le chiavi le genera l'app (es. "documenti/&lt;uuid&gt;"), mai l'utente.
 */
public interface ArchivioFile {

    /** Solo lettere minuscole, cifre, trattini e barre tra i pezzi: niente "..", niente nomi dell'utente. */
    Pattern CHIAVE_VALIDA = Pattern.compile("[a-z0-9-]+(/[a-z0-9-]+)*");

    /** Salva il file alla chiave (un file già letto per intero e controllato, in una cartella temporanea). */
    void salva(String chiave, Path file, String tipoMime);

    /** Il contenuto del file: chi lo riceve lo deve chiudere. */
    InputStream apri(String chiave);

    /** Solo per rimediare a un salvataggio rimasto a metà (file salvato, riga nel database no). */
    void elimina(String chiave);

    static String controlla(String chiave) {
        if (chiave == null || !CHIAVE_VALIDA.matcher(chiave).matches()) {
            throw new IllegalArgumentException("Chiave dell'archivio non valida");
        }
        return chiave;
    }
}
