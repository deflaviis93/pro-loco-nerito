package it.proloconerito.documenti;

/** Chi vede un documento: tutti i soci (DOCUMENTI_LETTURA) o solo il direttivo (anche DOCUMENTI_RISERVATI). */
public enum Visibilita {

    SOCI("Tutti i soci"),
    DIRETTIVO("Solo il direttivo");

    private final String etichetta;

    Visibilita(String etichetta) {
        this.etichetta = etichetta;
    }

    public String getEtichetta() {
        return etichetta;
    }
}
