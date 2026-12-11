package it.proloconerito.cassa;

/** Una parte di un evento (es. carretto bevande, fuoco): può avere entrate e spese. */
public record VoceEvento(long id, long eventoId, String nome, boolean attiva) {
}
