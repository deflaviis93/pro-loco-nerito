package it.proloconerito.cassa;

import java.time.LocalDate;

/**
 * Un evento della Pro Loco: le entrate e le spese registrate con l'evento dicono quanto
 * ha incassato e quanto è costato. Archiviato quando non è {@code attivo}.
 */
public record Evento(long id, String nome, LocalDate dataInizio, LocalDate dataFine,
                     String note, boolean attivo) {
}
