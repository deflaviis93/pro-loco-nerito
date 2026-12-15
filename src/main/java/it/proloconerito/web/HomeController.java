package it.proloconerito.web;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import it.proloconerito.cassa.AccessoConti;
import it.proloconerito.cassa.ContiRepository;
import it.proloconerito.cassa.Conto;
import it.proloconerito.cassa.MovimentiRepository;
import it.proloconerito.puntoincontro.AccessoPuntoIncontro;
import it.proloconerito.puntoincontro.CassettiRepository;
import it.proloconerito.puntoincontro.Cassetto;
import it.proloconerito.sicurezza.UtenteAutenticato;

/**
 * La Home: le azioni di tutti i giorni a un tocco (conteggio di chiusura, spesa, entrata, giroconto),
 * quello che manca (partenze da impostare, spese senza giustificativo) e il riepilogo di conti e
 * cassetto. Ogni blocco solo per chi ha il permesso; chi non ha la cassa vede le sue sezioni.
 */
@Controller
public class HomeController {

    private final AccessoConti accessoConti;
    private final ContiRepository conti;
    private final MovimentiRepository movimenti;
    private final CassettiRepository cassetti;
    private final AccessoPuntoIncontro accessoPuntoIncontro;

    public HomeController(AccessoConti accessoConti, ContiRepository conti, MovimentiRepository movimenti,
                          CassettiRepository cassetti, AccessoPuntoIncontro accessoPuntoIncontro) {
        this.accessoConti = accessoConti;
        this.conti = conti;
        this.movimenti = movimenti;
        this.cassetti = cassetti;
        this.accessoPuntoIncontro = accessoPuntoIncontro;
    }

    @GetMapping("/")
    public String home(@AuthenticationPrincipal UtenteAutenticato utente, Model model) {
        List<Conto> visibili = accessoConti.visibili(utente);
        List<Conto> gestibili = accessoConti.gestibili(utente);
        model.addAttribute("conti", visibili);
        model.addAttribute("totale", visibili.stream().map(Conto::saldo).reduce(BigDecimal.ZERO, BigDecimal::add));
        model.addAttribute("puoRegistrare", !gestibili.isEmpty());
        model.addAttribute("puoGirare", !gestibili.isEmpty() && conti.tutti().size() > 1);
        model.addAttribute("contiDaImpostare", gestibili.stream().filter(c -> !c.partenzaImpostata()).toList());
        model.addAttribute("daCompletare", movimenti.quantiDaCompletare(visibili.stream().map(Conto::id).toList()));

        Cassetto cassetto = cassetti.perCodice(Cassetto.PUNTO_INCONTRO)
                .filter(c -> accessoPuntoIncontro.puoVedere(c, utente)).orElse(null);
        model.addAttribute("cassetto", cassetto);
        model.addAttribute("puoContare", cassetto != null && accessoPuntoIncontro.puoGestire(cassetto, utente));
        return "index";
    }
}
