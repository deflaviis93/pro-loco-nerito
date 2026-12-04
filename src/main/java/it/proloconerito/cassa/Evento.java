package it.proloconerito.cassa;

import java.time.LocalDate;

/**
 * A cosa sono destinati i soldi. {@code vincolato}: fondo che si porta avanti negli anni
 * (quello che avanza resta all'evento). Archiviato quando non è {@code attivo}.
 */
public record Evento(long id, String nome, boolean vincolato, LocalDate dataInizio, LocalDate dataFine,
                     String note, boolean attivo) {
}
