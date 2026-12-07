package it.proloconerito.sicurezza;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import it.proloconerito.email.EmailNonInviata;
import it.proloconerito.sicurezza.TokenUtenti.Tipo;

/**
 * Pagine pubbliche dell'accesso: scelta della password dal link di invito
 * (/accesso/attiva) o di reset (/accesso/reimposta), e password dimenticata.
 */
@Controller
@RequestMapping("/accesso")
public class AccessoController {

    private static final Logger log = LoggerFactory.getLogger(AccessoController.class);

    private final Accessi accessi;

    public AccessoController(Accessi accessi) {
        this.accessi = accessi;
    }

    @GetMapping("/{azione:attiva|reimposta}")
    public String sceltaPassword(@PathVariable String azione, @RequestParam(required = false) String token,
                                 Model model) {
        var form = new PasswordForm();
        form.setToken(token);
        return mostra(model, form, azione);
    }

    @PostMapping("/{azione:attiva|reimposta}")
    public String salvaPassword(@PathVariable String azione, @Validated @ModelAttribute("form") PasswordForm form,
                                BindingResult errori, Model model, RedirectAttributes redirect) {
        String problema = Accessi.problemaPassword(form.getPassword(), form.getConferma());
        if (problema != null) {
            errori.rejectValue(problema.startsWith("Le due") ? "conferma" : "password", "password", problema);
        }
        if (errori.hasErrors()) {
            return mostra(model, form, azione);
        }
        if (!accessi.impostaPassword(form.getToken(), tipo(azione), form.getPassword())) {
            return mostra(model, form, azione);  // il token non vale più: la pagina lo dice
        }
        redirect.addFlashAttribute("messaggio", "Password salvata: ora puoi entrare con la tua email.");
        return "redirect:/login";
    }

    @GetMapping("/password-dimenticata")
    public String passwordDimenticata() {
        return "accesso/password-dimenticata";
    }

    @PostMapping("/password-dimenticata")
    public String chiediReset(@RequestParam(required = false) String email, RedirectAttributes redirect) {
        try {
            accessi.richiediReset(email);
        } catch (EmailNonInviata e) {
            // Stessa risposta: non si rivela se l'indirizzo è registrato
            log.warn("Reset password non inviato: {}", e.getMessage());
        }
        redirect.addFlashAttribute("inviata", true);
        return "redirect:/accesso/password-dimenticata";
    }

    private String mostra(Model model, PasswordForm form, String azione) {
        model.addAttribute("form", form);
        model.addAttribute("azione", azione);
        model.addAttribute("nome", accessi.nomeDelToken(form.getToken(), tipo(azione)).orElse(null));
        return "accesso/password";
    }

    private static Tipo tipo(String azione) {
        return "reimposta".equals(azione) ? Tipo.RESET_PASSWORD : Tipo.INVITO;
    }
}
