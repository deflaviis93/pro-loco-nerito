package it.proloconerito.cassa;

/** Errore nei dati di una chiusura, con un messaggio da mostrare a chi chiude. */
public class ChiusuraNonValida extends RuntimeException {

    public ChiusuraNonValida(String messaggio) {
        super(messaggio);
    }
}
