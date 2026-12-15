package it.proloconerito.web;

import java.io.IOException;

import org.slf4j.MDC;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import it.proloconerito.sicurezza.UtenteAutenticato;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Mette l'id di chi fa la richiesta in ogni riga di log della richiesta (MDC "utente",
 * vedi logging.pattern.level). Solo l'id: niente nomi né email nei log.
 * Sta nella catena di Spring Security dopo l'autenticazione (SicurezzaConfig).
 */
public class UtenteNeiLog extends OncePerRequestFilter {

    static final String CHIAVE = "utente";

    @Override
    protected void doFilterInternal(HttpServletRequest richiesta, HttpServletResponse risposta, FilterChain catena)
            throws ServletException, IOException {
        Authentication autenticazione = SecurityContextHolder.getContext().getAuthentication();
        if (autenticazione != null && autenticazione.getPrincipal() instanceof UtenteAutenticato utente) {
            MDC.put(CHIAVE, String.valueOf(utente.getId()));
        }
        try {
            catena.doFilter(richiesta, risposta);
        } finally {
            MDC.remove(CHIAVE);
        }
    }
}
