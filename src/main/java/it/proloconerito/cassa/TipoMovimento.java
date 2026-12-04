package it.proloconerito.cassa;

import java.util.Arrays;
import java.util.Optional;

/** I movimenti che si registrano dalla pagina di un conto (il conto è sempre quello della pagina). */
public enum TipoMovimento {

    /** Soldi che entrano nel conto: categoria di entrata. */
    ENTRATA("entrata", "Entrata", "Entrata registrata."),
    /** Soldi che escono dal conto: categoria di uscita. */
    SPESA("spesa", "Spesa", "Spesa registrata."),
    /** Soldi che passano dal conto a un altro conto: senza categoria. */
    GIROCONTO("giroconto", "Giroconto", "Giroconto registrato.");

    private final String percorso;
    private final String titolo;
    private final String conferma;

    TipoMovimento(String percorso, String titolo, String conferma) {
        this.percorso = percorso;
        this.titolo = titolo;
        this.conferma = conferma;
    }

    public String getPercorso() { return percorso; }
    public String getTitolo() { return titolo; }
    public String getConferma() { return conferma; }

    public static Optional<TipoMovimento> perPercorso(String percorso) {
        return Arrays.stream(values()).filter(t -> t.percorso.equals(percorso)).findFirst();
    }
}
