package it.proloconerito.sicurezza;

import java.io.IOException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.AccessDeniedHandlerImpl;
import org.springframework.security.web.csrf.CsrfException;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Accesso negato (403): lo scrive nel log, poi risponde come sempre. Chi tocca a mano gli
 * indirizzi di pagine che non può vedere, o un modulo scaduto (CSRF), lascia traccia.
 */
class AccessoNegatoNeiLog implements AccessDeniedHandler {

    private static final Logger log = LoggerFactory.getLogger(AccessoNegatoNeiLog.class);

    private final AccessDeniedHandler predefinito = new AccessDeniedHandlerImpl();

    @Override
    public void handle(HttpServletRequest richiesta, HttpServletResponse risposta, AccessDeniedException errore)
            throws IOException, ServletException {
        String percorso = richiesta.getRequestURI();
        if (errore instanceof CsrfException) {
            log.info("Modulo rifiutato (token CSRF mancante o scaduto): {} {}", richiesta.getMethod(), percorso);
        } else {
            log.warn("Accesso negato: {} {}", richiesta.getMethod(), percorso);
        }
        predefinito.handle(richiesta, risposta, errore);
    }
}
