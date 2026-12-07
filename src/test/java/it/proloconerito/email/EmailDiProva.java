package it.proloconerito.email;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Al posto del server di posta nei test: conserva le email "spedite". */
public class EmailDiProva implements InvioEmail {

    private static final Pattern TOKEN = Pattern.compile("token=([A-Za-z0-9_-]+)");

    private final List<Email> spedite = new CopyOnWriteArrayList<>();
    private volatile boolean guasto;

    @Override
    public void invia(Email email) {
        if (guasto) {
            throw new EmailNonInviata("Server di posta di prova guasto", null);
        }
        spedite.add(email);
    }

    /** L'ultima email spedita a questo indirizzo. */
    public Email ultimaPer(String destinatario) {
        return spedite.reversed().stream().filter(e -> e.destinatario().equalsIgnoreCase(destinatario))
                .findFirst().orElseThrow(() -> new AssertionError("Nessuna email per " + destinatario));
    }

    public boolean nessunaPer(String destinatario) {
        return spedite.stream().noneMatch(e -> e.destinatario().equalsIgnoreCase(destinatario));
    }

    /** Il token del link nell'ultima email per questo indirizzo. */
    public String tokenPer(String destinatario) {
        Matcher m = TOKEN.matcher(ultimaPer(destinatario).testo());
        if (!m.find()) {
            throw new AssertionError("Nessun link nell'email");
        }
        return m.group(1);
    }

    public void guasto(boolean guasto) {
        this.guasto = guasto;
    }
}
