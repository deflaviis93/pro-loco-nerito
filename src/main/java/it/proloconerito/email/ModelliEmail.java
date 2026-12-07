package it.proloconerito.email;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.thymeleaf.ITemplateEngine;
import org.thymeleaf.context.Context;

/**
 * Compone le email dai testi in resources/email/*.txt (formato in email/LEGGIMI.txt):
 * la versione solo testo è il file stesso con i segnaposto sostituiti, la versione
 * HTML è impaginata da templates/email/messaggio.html con logo, pulsante e firma.
 */
@Component
public class ModelliEmail {

    /** Un paragrafo; {@code pulsante} non null = riga [Testo del pulsante] con il link. */
    public record Paragrafo(String testo, String pulsante) {
    }

    private final ITemplateEngine template;

    public ModelliEmail(ITemplateEngine template) {
        this.template = template;
    }

    /**
     * @param modello nome del file senza estensione, es. "invito"
     * @param valori  segnaposto senza graffe, es. "nome" → "Maria"; "link" è obbligatorio
     */
    public Email componi(String modello, String destinatario, Map<String, String> valori) {
        List<String> righe = righe(modello);
        if (righe.isEmpty() || !righe.getFirst().startsWith("Oggetto:")) {
            throw new IllegalStateException("email/" + modello + ".txt deve iniziare con \"Oggetto: ...\"");
        }
        String oggetto = sostituisci(righe.getFirst().substring("Oggetto:".length()).strip(), valori);
        List<Paragrafo> paragrafi = paragrafi(righe.subList(1, righe.size()), valori);
        List<String> firma = righe("firma");
        String link = valori.get("link");

        var testo = new StringBuilder();
        for (Paragrafo p : paragrafi) {
            testo.append(p.pulsante() == null ? p.testo() : p.pulsante() + ":\n" + link).append("\n\n");
        }
        testo.append("-- \n").append(String.join("\n", firma)).append('\n');

        var contesto = new Context(Locale.ITALY, Map.of(
                "oggetto", oggetto, "paragrafi", paragrafi, "firma", firma, "link", link == null ? "" : link));
        return new Email(destinatario, oggetto, testo.toString(), template.process("email/messaggio", contesto));
    }

    private static List<Paragrafo> paragrafi(List<String> righe, Map<String, String> valori) {
        var paragrafi = new ArrayList<Paragrafo>();
        var corrente = new StringBuilder();
        for (String riga : righe) {
            if (riga.isBlank()) {
                aggiungi(paragrafi, corrente, valori);
            } else {
                corrente.append(corrente.isEmpty() ? "" : " ").append(riga.strip());
            }
        }
        aggiungi(paragrafi, corrente, valori);
        return paragrafi;
    }

    private static void aggiungi(List<Paragrafo> paragrafi, StringBuilder corrente, Map<String, String> valori) {
        if (corrente.isEmpty()) {
            return;
        }
        String testo = sostituisci(corrente.toString(), valori);
        corrente.setLength(0);
        boolean pulsante = testo.startsWith("[") && testo.endsWith("]");
        paragrafi.add(pulsante ? new Paragrafo(null, testo.substring(1, testo.length() - 1).strip())
                               : new Paragrafo(testo, null));
    }

    private static String sostituisci(String testo, Map<String, String> valori) {
        for (var v : valori.entrySet()) {
            testo = testo.replace("{" + v.getKey() + "}", v.getValue());
        }
        return testo;
    }

    /** Le righe del file, senza i commenti; le righe vuote iniziali e finali tolte. */
    private static List<String> righe(String modello) {
        var risorsa = new ClassPathResource("email/" + modello + ".txt");
        try {
            List<String> righe = new ArrayList<>(risorsa.getContentAsString(StandardCharsets.UTF_8).lines()
                    .filter(r -> !r.startsWith("#"))
                    .toList());
            while (!righe.isEmpty() && righe.getFirst().isBlank()) {
                righe.removeFirst();
            }
            while (!righe.isEmpty() && righe.getLast().isBlank()) {
                righe.removeLast();
            }
            return righe;
        } catch (IOException e) {
            throw new UncheckedIOException("Manca il testo email/" + modello + ".txt", e);
        }
    }
}
