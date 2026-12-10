package it.proloconerito.cassa;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import it.proloconerito.sicurezza.UtenteAutenticato;

/**
 * Chi può fare cosa su un conto. Ogni conto ha il suo permesso (colonna
 * conti.permesso): chi lo ha registra entrate, spese e giroconti in uscita,
 * e ne cambia le impostazioni. CASSA_LETTURA consulta tutti i conti.
 */
@Component
public class AccessoConti {

    public static final String LETTURA = "CASSA_LETTURA";

    private final ContiRepository conti;

    public AccessoConti(ContiRepository conti) {
        this.conti = conti;
    }

    public boolean puoVedere(Conto conto, UtenteAutenticato utente) {
        return ha(utente, LETTURA) || ha(utente, conto.permesso());
    }

    public boolean puoGestire(Conto conto, UtenteAutenticato utente) {
        return ha(utente, conto.permesso());
    }

    /** I conti che l'utente vede, nell'ordine dei conti (cassa, banca). */
    public List<Conto> visibili(UtenteAutenticato utente) {
        return conti.tutti().stream().filter(c -> puoVedere(c, utente)).toList();
    }

    /** I conti da cui l'utente può registrare. */
    public List<Conto> gestibili(UtenteAutenticato utente) {
        return conti.tutti().stream().filter(c -> puoGestire(c, utente)).toList();
    }

    /** Il conto, se l'utente lo può vedere; altrimenti 404 o 403. */
    public Conto daVedere(long id, UtenteAutenticato utente) {
        Conto conto = trova(id);
        if (!puoVedere(conto, utente)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return conto;
    }

    /** Il conto, se l'utente lo può gestire; altrimenti 404 o 403. */
    public Conto daGestire(long id, UtenteAutenticato utente) {
        Conto conto = trova(id);
        if (!puoGestire(conto, utente)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return conto;
    }

    private Conto trova(long id) {
        return conti.trova(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private static boolean ha(UtenteAutenticato utente, String permesso) {
        return utente != null && utente.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(permesso::equals);
    }
}
