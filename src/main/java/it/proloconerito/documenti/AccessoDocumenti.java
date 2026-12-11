package it.proloconerito.documenti;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;

import it.proloconerito.sicurezza.UtenteAutenticato;

/**
 * Chi può fare cosa sui documenti. DOCUMENTI_LETTURA consulta quelli per tutti i soci;
 * i riservati al direttivo richiedono anche DOCUMENTI_RISERVATI, anche per caricarli
 * o renderli riservati. DOCUMENTI_CARICA carica, modifica e archivia.
 */
@Component
public class AccessoDocumenti {

    public static final String LETTURA = "DOCUMENTI_LETTURA";
    public static final String RISERVATI = "DOCUMENTI_RISERVATI";
    public static final String CARICA = "DOCUMENTI_CARICA";

    public boolean puoVedere(Documento documento, UtenteAutenticato utente) {
        boolean lettura = ha(utente, LETTURA) || ha(utente, CARICA);
        return lettura && (!documento.riservato() || ha(utente, RISERVATI));
    }

    public boolean puoVedereRiservati(UtenteAutenticato utente) {
        return ha(utente, RISERVATI);
    }

    public boolean puoCaricare(UtenteAutenticato utente) {
        return ha(utente, CARICA);
    }

    /** Può dare questa visibilità a un documento. */
    public boolean puoImpostare(Visibilita visibilita, UtenteAutenticato utente) {
        return puoCaricare(utente) && (visibilita != Visibilita.DIRETTIVO || ha(utente, RISERVATI));
    }

    private static boolean ha(UtenteAutenticato utente, String permesso) {
        return utente != null && utente.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(permesso::equals);
    }
}
