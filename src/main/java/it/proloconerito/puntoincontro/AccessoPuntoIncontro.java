package it.proloconerito.puntoincontro;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import it.proloconerito.cassa.AccessoConti;
import it.proloconerito.sicurezza.UtenteAutenticato;

/**
 * Chi può fare cosa su un cassetto: chi ha il suo permesso (colonna cassetti.permesso,
 * PUNTO_INCONTRO) conta le serate e cambia le impostazioni; CASSA_LETTURA consulta.
 */
@Component
public class AccessoPuntoIncontro {

    private final CassettiRepository cassetti;

    public AccessoPuntoIncontro(CassettiRepository cassetti) {
        this.cassetti = cassetti;
    }

    public boolean puoVedere(Cassetto cassetto, UtenteAutenticato utente) {
        return ha(utente, AccessoConti.LETTURA) || ha(utente, cassetto.permesso());
    }

    public boolean puoGestire(Cassetto cassetto, UtenteAutenticato utente) {
        return ha(utente, cassetto.permesso());
    }

    /** Il cassetto, se l'utente lo può vedere; altrimenti 404 o 403. */
    public Cassetto daVedere(long id, UtenteAutenticato utente) {
        Cassetto cassetto = trova(id);
        if (!puoVedere(cassetto, utente)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return cassetto;
    }

    /** Il cassetto, se l'utente lo può gestire; altrimenti 404 o 403. */
    public Cassetto daGestire(long id, UtenteAutenticato utente) {
        Cassetto cassetto = trova(id);
        if (!puoGestire(cassetto, utente)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return cassetto;
    }

    private Cassetto trova(long id) {
        return cassetti.trova(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private static boolean ha(UtenteAutenticato utente, String permesso) {
        return utente != null && utente.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(permesso::equals);
    }
}
