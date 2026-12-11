package it.proloconerito.soci;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;

import it.proloconerito.sicurezza.UtenteAutenticato;

/**
 * Chi può fare cosa sui soci. SOCI_SCRITTURA inserisce e modifica l'anagrafica e
 * gestisce l'accesso dei soci semplici. Per chi ha altri ruoli (tesoriere, admin...)
 * email, cessazione e accesso li cambia solo UTENTI_GESTIONE: altrimenti chi gestisce
 * i soci potrebbe cambiare l'email del tesoriere e prendersi il suo account.
 */
@Component
public class AccessoSoci {

    public static final String LETTURA = "SOCI_LETTURA";
    public static final String SCRITTURA = "SOCI_SCRITTURA";
    public static final String UTENTI = "UTENTI_GESTIONE";

    public boolean puoScrivere(UtenteAutenticato utente) {
        return ha(utente, SCRITTURA) || ha(utente, UTENTI);
    }

    /** Può cambiare email e cessazione, invitare, disabilitare e riabilitare questo socio. */
    public boolean puoGestireAccesso(Socio socio, UtenteAutenticato utente) {
        return ha(utente, UTENTI) || (ha(utente, SCRITTURA) && !socio.protetto());
    }

    public boolean puoAssegnareRuoli(UtenteAutenticato utente) {
        return ha(utente, UTENTI);
    }

    private static boolean ha(UtenteAutenticato utente, String permesso) {
        return utente != null && utente.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(permesso::equals);
    }
}
