package it.proloconerito.soci;

import java.util.regex.Pattern;

/**
 * Controllo del codice fiscale delle persone fisiche: forma (16 caratteri,
 * ammesse le lettere al posto delle cifre per l'omocodia) e carattere di controllo.
 */
public final class CodiceFiscale {

    private static final Pattern FORMA = Pattern.compile(
            "[A-Z]{6}[0-9LMNPQRSTUV]{2}[A-EHLMPRST][0-9LMNPQRSTUV]{2}[A-Z][0-9LMNPQRSTUV]{3}[A-Z]");

    /** Valori dei caratteri in posizione dispari (1ª, 3ª, ...): A/0, B/1, ... Z. */
    private static final int[] DISPARI = {1, 0, 5, 7, 9, 13, 15, 17, 19, 21, 2, 4, 18, 20, 11, 3, 6, 8, 12, 14,
            16, 10, 22, 25, 24, 23};

    private CodiceFiscale() {
    }

    public static boolean valido(String codice) {
        return codice != null && FORMA.matcher(codice).matches()
                && carattereDiControllo(codice.substring(0, 15)) == codice.charAt(15);
    }

    /** Il 16° carattere calcolato dai primi 15. */
    public static char carattereDiControllo(String primi15) {
        int somma = 0;
        for (int i = 0; i < 15; i++) {
            char c = primi15.charAt(i);
            int indice = Character.isDigit(c) ? c - '0' : c - 'A';
            somma += (i % 2 == 0) ? DISPARI[indice] : indice;
        }
        return (char) ('A' + somma % 26);
    }
}
