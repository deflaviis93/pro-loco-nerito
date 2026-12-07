package it.proloconerito.email;

/** La spedizione non è riuscita: il messaggio è già adatto a chi usa l'app. */
public class EmailNonInviata extends RuntimeException {

    public EmailNonInviata(String messaggio, Throwable causa) {
        super(messaggio, causa);
    }
}
