package it.proloconerito.sicurezza;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import it.proloconerito.registro.Azione;
import it.proloconerito.registro.Oggetto;
import it.proloconerito.registro.RegistroAttivita;

/**
 * Ruoli di un utente: solo con UTENTI_GESTIONE (regola in SicurezzaConfig).
 * Non si può restare senza nessuno che gestisca gli utenti.
 */
@Controller
@RequestMapping("/utenti/{id}/ruoli")
public class RuoliController {

    static final String GESTIONE = "UTENTI_GESTIONE";

    private record Intestazione(long id, String nome, String cognome) {
    }

    private final RuoliRepository ruoli;
    private final JdbcClient jdbc;
    private final RegistroAttivita registro;

    public RuoliController(RuoliRepository ruoli, JdbcClient jdbc, RegistroAttivita registro) {
        this.ruoli = ruoli;
        this.jdbc = jdbc;
        this.registro = registro;
    }

    @GetMapping
    public String ruoli(@PathVariable long id, Model model) {
        return mostra(model, utente(id), ruoli.diUtente(id));
    }

    @PostMapping
    @Transactional
    public String salva(@PathVariable long id, @RequestParam(name = "ruolo", required = false) List<String> scelti,
                        @AuthenticationPrincipal UtenteAutenticato io, Model model, RedirectAttributes redirect) {
        Intestazione utente = utente(id);
        Set<String> esistenti = new TreeSet<>(ruoli.tutti().stream().map(RuoliRepository.Ruolo::codice).toList());
        Set<String> nuovi = new TreeSet<>(scelti == null ? List.of() : scelti);
        if (!esistenti.containsAll(nuovi)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        boolean gestisce = ruoli.danno(nuovi, GESTIONE);
        if (!gestisce && id == io.getId()) {
            model.addAttribute("errore", "Non puoi toglierti da solo la gestione degli utenti.");
            return mostra(model, utente, nuovi);
        }
        if (!gestisce && ruoli.altriCon(GESTIONE, id) == 0) {
            model.addAttribute("errore", "Deve restare almeno un utente che gestisce gli utenti.");
            return mostra(model, utente, nuovi);
        }
        Set<String> prima = new TreeSet<>(ruoli.diUtente(id));
        ruoli.imposta(id, nuovi);
        if (!prima.equals(nuovi)) {
            registro.annota(io.getId(), Azione.RUOLI_CAMBIATI, Oggetto.SOCIO, id,
                    "ruoli: " + elenco(prima) + " → " + elenco(nuovi));
        }
        redirect.addFlashAttribute("messaggio", "Ruoli salvati: valgono dal prossimo accesso di "
                + utente.nome() + ".");
        return "redirect:/soci/" + id;
    }

    private static String elenco(Set<String> codici) {
        return codici.isEmpty() ? "nessuno" : String.join(", ", codici);
    }

    private String mostra(Model model, Intestazione utente, Set<String> assegnati) {
        model.addAttribute("utente", utente);
        model.addAttribute("ruoli", ruoli.tutti());
        model.addAttribute("assegnati", assegnati);
        return "utenti/ruoli";
    }

    private Intestazione utente(long id) {
        return jdbc.sql("SELECT id, nome, cognome FROM utenti WHERE id = :id").param("id", id)
                .query(Intestazione.class).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
