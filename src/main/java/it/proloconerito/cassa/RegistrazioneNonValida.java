package it.proloconerito.cassa;

/** Dati di un movimento o di un conteggio non accettabili, con un messaggio per chi li inserisce. */
public class RegistrazioneNonValida extends RuntimeException {

    public RegistrazioneNonValida(String messaggio) {
        super(messaggio);
    }
}
