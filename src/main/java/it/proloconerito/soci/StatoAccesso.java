package it.proloconerito.soci;

/** Se e come un socio può entrare nell'app. */
public enum StatoAccesso {

    NESSUNO("Senza accesso", "text-bg-light"),
    INVITATO("Invitato", "text-bg-warning"),
    ATTIVO("Accesso attivo", "text-bg-success"),
    DISABILITATO("Accesso disabilitato", "text-bg-secondary");

    private final String etichetta;
    private final String classe;

    StatoAccesso(String etichetta, String classe) {
        this.etichetta = etichetta;
        this.classe = classe;
    }

    public String getEtichetta() {
        return etichetta;
    }

    /** Classe Bootstrap del badge. */
    public String getClasse() {
        return classe;
    }
}
