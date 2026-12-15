package it.proloconerito.sicurezza;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.event.AbstractAuthenticationFailureEvent;
import org.springframework.security.authentication.event.InteractiveAuthenticationSuccessEvent;
import org.springframework.security.authentication.event.LogoutSuccessEvent;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.WebAuthenticationDetails;
import org.springframework.security.web.authentication.rememberme.RememberMeAuthenticationFilter;
import org.springframework.stereotype.Component;

/**
 * Accessi nel log: entrate (con password o "ricordami"), uscite e tentativi falliti.
 * Dei tentativi falliti non si scrive il nome digitato (a volte è la password scritta
 * nel campo sbagliato), solo il motivo e l'indirizzo IP.
 */
@Component
public class EventiAccesso {

    private static final Logger log = LoggerFactory.getLogger(EventiAccesso.class);

    @EventListener
    public void entrato(InteractiveAuthenticationSuccessEvent evento) {
        String come = RememberMeAuthenticationFilter.class.equals(evento.getGeneratedBy()) ? "ricordami" : "password";
        log.info("Accesso dell'utente {} ({}) da {}", id(evento.getAuthentication()), come,
                ip(evento.getAuthentication()));
    }

    @EventListener
    public void fallito(AbstractAuthenticationFailureEvent evento) {
        log.warn("Accesso fallito da {}: {}", ip(evento.getAuthentication()),
                evento.getException().getClass().getSimpleName());
    }

    @EventListener
    public void uscito(LogoutSuccessEvent evento) {
        log.info("Uscita dell'utente {}", id(evento.getAuthentication()));
    }

    private static String id(Authentication autenticazione) {
        return autenticazione != null && autenticazione.getPrincipal() instanceof UtenteAutenticato utente
                ? String.valueOf(utente.getId())
                : "?";
    }

    /** Dietro il tunnel l'indirizzo vero arriva da X-Forwarded-For (server.forward-headers-strategy). */
    private static String ip(Authentication autenticazione) {
        return autenticazione != null && autenticazione.getDetails() instanceof WebAuthenticationDetails dettagli
                ? dettagli.getRemoteAddress()
                : "?";
    }
}
