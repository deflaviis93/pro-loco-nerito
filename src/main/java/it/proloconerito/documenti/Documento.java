package it.proloconerito.documenti;

import java.time.LocalDate;
import java.time.OffsetDateTime;

/** Un documento dell'associazione; il file sta nell'archivio alla chiave {@code chiaveFile}. */
public record Documento(
        long id,
        CategoriaDocumento categoria,
        String titolo,
        LocalDate dataDocumento,
        String descrizione,
        Visibilita visibilita,
        boolean archiviato,
        String chiaveFile,
        String nomeFile,
        String tipoMime,
        long dimensione,
        String sha256,
        String caricatoDa,
        OffsetDateTime caricatoIl) {

    public boolean riservato() {
        return visibilita == Visibilita.DIRETTIVO;
    }

    public boolean pdf() {
        return "application/pdf".equals(tipoMime);
    }

    public int anno() {
        return dataDocumento.getYear();
    }

    /** 532 KB, 3,4 MB */
    public String dimensioneLeggibile() {
        if (dimensione < 1024 * 1024) {
            return Math.max(1, Math.round(dimensione / 1024.0)) + " KB";
        }
        return String.format(java.util.Locale.ITALY, "%.1f MB", dimensione / (1024.0 * 1024));
    }
}
