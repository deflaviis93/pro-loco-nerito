package it.proloconerito.web;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Le voci del menu, in base ai permessi (mai ai ruoli), e quella della pagina aperta. Una sola fonte
 * per la barra in basso del telefono (le prime {@value #NELLA_BARRA} voci più "Altro") e per la barra
 * a sinistra da tablet/PC (tutte). Nei template: {@code ${nav}}, null per chi non è entrato.
 */
@ControllerAdvice
public class Navigazione {

    /** Quante voci stanno nella barra in basso prima di "Altro". */
    static final int NELLA_BARRA = 4;

    /**
     * Una voce del menu.
     *
     * @param permessi basta uno di questi per vederla; vuoto = tutti
     * @param percorsi gli indirizzi che appartengono alla voce (per prefisso)
     */
    public record Voce(String codice, String etichetta, String icona, String url,
                       Set<String> permessi, List<String> percorsi) {

        boolean visibile(Set<String> haPermessi) {
            return permessi.isEmpty() || permessi.stream().anyMatch(haPermessi::contains);
        }

        boolean comprende(String percorso) {
            return percorsi.stream().anyMatch(p -> p.equals("/") ? percorso.equals("/")
                    : percorso.equals(p) || percorso.startsWith(p + "/"));
        }
    }

    /** Tutte le sezioni, nell'ordine del menu. Profilo sta a parte (in "Altro" e in fondo alla barra). */
    static final List<Voce> SEZIONI = List.of(
            new Voce("home", "Home", "bi-house", "/", Set.of(), List.of("/")),
            new Voce("conti", "Conti", "bi-wallet2", "/cassa/conti",
                    Set.of("CASSA_LETTURA", "CONTO_CASSA", "CONTO_BANCA"),
                    List.of("/cassa/conti", "/cassa/movimenti", "/cassa/giustificativi")),
            new Voce("punto-incontro", "Punto incontro", "bi-shop", "/punto-incontro",
                    Set.of("CASSA_LETTURA", "PUNTO_INCONTRO"), List.of("/punto-incontro")),
            new Voce("eventi", "Eventi", "bi-calendar-event", "/eventi",
                    Set.of("CASSA_LETTURA", "EVENTI_GESTIONE"), List.of("/eventi")),
            new Voce("soci", "Soci", "bi-people", "/soci",
                    Set.of("SOCI_LETTURA", "UTENTI_GESTIONE"), List.of("/soci", "/utenti")),
            new Voce("documenti", "Documenti", "bi-folder2-open", "/documenti",
                    Set.of("DOCUMENTI_LETTURA", "DOCUMENTI_CARICA"), List.of("/documenti")));

    static final Voce PROFILO = new Voce("profilo", "Profilo", "bi-person-gear", "/profilo",
            Set.of(), List.of("/profilo"));

    /**
     * Il menu di chi è entrato.
     *
     * @param voci       le sezioni che vede, in ordine
     * @param principali quelle nella barra in basso
     * @param altre      quelle nel pannello "Altro" (dove ci sono anche Profilo ed Esci)
     * @param attiva     codice della voce della pagina aperta, o null
     */
    public record Menu(List<Voce> voci, List<Voce> principali, List<Voce> altre, Voce profilo, String attiva) {

        /** "Altro" si illumina quando la pagina aperta è una delle sue voci. */
        public boolean altroAttivo() {
            return attiva != null && (attiva.equals(profilo.codice())
                    || altre.stream().anyMatch(v -> v.codice().equals(attiva)));
        }
    }

    @ModelAttribute("nav")
    public Menu nav(HttpServletRequest richiesta) {
        Authentication autenticazione = SecurityContextHolder.getContext().getAuthentication();
        if (autenticazione == null || !autenticazione.isAuthenticated()
                || autenticazione instanceof AnonymousAuthenticationToken) {
            return null;
        }
        Set<String> permessi = autenticazione.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
        String percorso = richiesta.getRequestURI().substring(richiesta.getContextPath().length());
        return menu(permessi, percorso);
    }

    static Menu menu(Set<String> permessi, String percorso) {
        List<Voce> voci = SEZIONI.stream().filter(v -> v.visibile(permessi)).toList();
        int nellaBarra = Math.min(NELLA_BARRA, voci.size());
        String attiva = Stream.concat(voci.stream(), Stream.of(PROFILO))
                .filter(v -> v.comprende(percorso.isEmpty() ? "/" : percorso))
                .map(Voce::codice).findFirst().orElse(null);
        return new Menu(voci, voci.subList(0, nellaBarra), voci.subList(nellaBarra, voci.size()), PROFILO, attiva);
    }
}
