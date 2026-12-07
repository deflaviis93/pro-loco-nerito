package it.proloconerito.email;

/** Un messaggio da spedire: testo semplice e la stessa cosa in HTML. */
public record Email(String destinatario, String oggetto, String testo, String html) {
}
