package it.proloconerito.documenti;

/** Le categorie dei documenti: fisse (vincolo ck_documenti_categoria in V9). */
public enum CategoriaDocumento {

    STATUTO("Statuto e regolamenti", "bi-bank"),
    BILANCIO("Bilanci e rendiconti", "bi-bar-chart"),
    VERBALE_ASSEMBLEA("Verbali dell'assemblea", "bi-people"),
    VERBALE_DIRETTIVO("Verbali del direttivo", "bi-person-workspace"),
    ALTRO("Altri documenti", "bi-file-earmark");

    private final String etichetta;
    private final String icona;

    CategoriaDocumento(String etichetta, String icona) {
        this.etichetta = etichetta;
        this.icona = icona;
    }

    public String getEtichetta() {
        return etichetta;
    }

    public String getIcona() {
        return icona;
    }
}
