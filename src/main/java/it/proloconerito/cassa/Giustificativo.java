package it.proloconerito.cassa;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * Un documento di carta (scontrino, fattura, ricevuta) allegato a un movimento, con le sue pagine.
 * {@code numeroProg} va scritto a penna sull'originale.
 */
public record Giustificativo(long id, long movimentoId, long numeroProg, String caricatoDa,
                             OffsetDateTime caricatoIl, List<Pagina> pagine) {

    /** Una pagina: foto compressa o PDF, nell'archivio alla chiave {@code chiaveFile}. */
    public record Pagina(long id, long giustificativoId, int pagina, String chiaveFile, String nomeFile,
                         String tipoMime, long dimensione) {

        public boolean immagine() {
            return tipoMime.startsWith("image/");
        }
    }
}
