package it.proloconerito.soci;

import java.time.LocalDate;

/**
 * Una riga di utenti vista come socio: anagrafica e stato dell'accesso.
 *
 * @param cessato       data di cessazione già arrivata
 * @param haPassword    ha accettato l'invito
 * @param invitoInCorso c'è un link di invito ancora valido
 * @param ruoli         codici dei ruoli, separati da virgola (null = nessuno)
 * @param protetto      ha ruoli diversi da SOCIO: email e accesso li gestisce solo l'amministratore
 */
public record Socio(
        long id,
        String username,
        String email,
        String nome,
        String cognome,
        String telefono,
        String codiceFiscale,
        LocalDate dataNascita,
        String luogoNascita,
        String indirizzo,
        String cap,
        String comune,
        String provincia,
        LocalDate dataAmmissione,
        LocalDate dataCessazione,
        String note,
        boolean attivo,
        boolean cessato,
        boolean haPassword,
        boolean invitoInCorso,
        String ruoli,
        boolean protetto) {

    public String nomeCompleto() {
        return cognome + " " + nome;
    }

    /** Ha una data di ammissione: è nel libro soci (gli altri sono solo account). */
    public boolean socio() {
        return dataAmmissione != null;
    }

    public StatoAccesso statoAccesso() {
        if (haPassword) {
            return attivo && !cessato ? StatoAccesso.ATTIVO : StatoAccesso.DISABILITATO;
        }
        if (!attivo) {
            return StatoAccesso.DISABILITATO;
        }
        return invitoInCorso && !cessato ? StatoAccesso.INVITATO : StatoAccesso.NESSUNO;
    }

    /** Si può mandare (o rimandare) l'invito. */
    public boolean invitabile() {
        return email != null && !haPassword && attivo && !cessato;
    }

    /** Residenza su una riga: "Via Roma 1, 00100 Roma (RM)". */
    public String residenza() {
        var sb = new StringBuilder();
        if (indirizzo != null) {
            sb.append(indirizzo);
        }
        String luogo = String.join(" ", java.util.stream.Stream.of(cap, comune)
                .filter(java.util.Objects::nonNull).toList());
        if (provincia != null) {
            luogo = luogo + " (" + provincia + ")";
        }
        if (!luogo.isBlank()) {
            if (!sb.isEmpty()) {
                sb.append(", ");
            }
            sb.append(luogo.strip());
        }
        return sb.isEmpty() ? null : sb.toString();
    }
}
