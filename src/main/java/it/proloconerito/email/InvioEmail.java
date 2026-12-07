package it.proloconerito.email;

/** Spedizione delle email dell'app. Nei test c'è un'implementazione finta che le conserva. */
public interface InvioEmail {

    /** @throws EmailNonInviata se il server di posta non è configurato o rifiuta il messaggio */
    void invia(Email email);
}
