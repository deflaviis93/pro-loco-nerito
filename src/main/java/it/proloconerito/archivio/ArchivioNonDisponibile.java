package it.proloconerito.archivio;

/** L'archivio dei file non ha risposto o non è configurato: il messaggio è già adatto a chi usa l'app. */
public class ArchivioNonDisponibile extends RuntimeException {

    public ArchivioNonDisponibile(String messaggio, Throwable causa) {
        super(messaggio, causa);
    }
}
