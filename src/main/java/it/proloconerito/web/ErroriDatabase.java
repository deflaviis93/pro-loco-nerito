package it.proloconerito.web;

import java.sql.SQLException;

/**
 * Traduce gli errori del database in messaggi per l'utente.
 * I controlli scritti nelle migrazioni (RAISE EXCEPTION, codice P0001) hanno già
 * un messaggio in italiano pensato per chi usa l'app: si mostra quello.
 */
public final class ErroriDatabase {

    private static final String REGOLA_VIOLATA = "P0001";
    private static final String VALORE_DUPLICATO = "23505";

    private ErroriDatabase() {
    }

    public static String messaggio(Throwable errore) {
        for (Throwable t = errore; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql) {
                if (REGOLA_VIOLATA.equals(sql.getSQLState())) {
                    return primaRigaSenzaPrefisso(sql.getMessage());
                }
                if (VALORE_DUPLICATO.equals(sql.getSQLState())) {
                    return "Esiste già un elemento con questi dati.";
                }
            }
        }
        return "Non è stato possibile salvare. Riprova; se il problema continua, avvisa il tesoriere.";
    }

    /** "ERROR: Il saldo ...\n  Where: PL/pgSQL ..." → "Il saldo ..." */
    private static String primaRigaSenzaPrefisso(String messaggio) {
        String riga = messaggio == null ? "" : messaggio.lines().findFirst().orElse("");
        int posizione = riga.indexOf(": ");
        return posizione >= 0 && posizione < 12 ? riga.substring(posizione + 2) : riga;
    }
}
