package it.proloconerito.registro;

/** Che cosa è stato fatto (colonna registro_attivita.azione). Il codice non va rinominato: resta nello storico. */
public enum Azione {
    // Soci e accessi (oggetto SOCIO)
    SOCIO_INSERITO,
    SOCIO_MODIFICATO,
    ACCESSO_ABILITATO,
    ACCESSO_DISABILITATO,
    INVITO_INVIATO,
    INVITO_ACCETTATO,
    PASSWORD_REIMPOSTATA,
    PASSWORD_CAMBIATA,
    RECAPITI_MODIFICATI,
    DISPOSITIVI_CHIUSI,
    RUOLI_CAMBIATI,
    // Eventi
    EVENTO_CREATO,
    EVENTO_MODIFICATO,
    VOCE_CREATA,
    VOCE_ARCHIVIATA,
    VOCE_RIATTIVATA,
    // Documenti (il caricamento ha già caricato_da)
    DOCUMENTO_MODIFICATO,
    DOCUMENTO_ARCHIVIATO,
    DOCUMENTO_RIPRISTINATO,
    // Cassa (registrazioni e giustificativi hanno già chi e quando)
    MOTIVO_SENZA_DOCUMENTO
}
