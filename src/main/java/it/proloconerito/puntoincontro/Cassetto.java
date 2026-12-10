package it.proloconerito.puntoincontro;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Un cassetto dove si contano i contanti a fine serata: oggi solo il punto incontro
 * (codice PUNTO_INCONTRO, vedi V5__punto_incontro.sql). Non è un conto della cassa:
 * i suoi contanti non sono nei saldi. I contanti portati via entrano nel conto di
 * versamento come entrata "Incasso bar".
 *
 * @param contanti nel cassetto adesso: quelli rimasti all'ultima serata, o i contanti iniziali
 * @param ultimaSerata data dell'ultimo conteggio, o null
 * @param inizioContoVersamento data del saldo iniziale del conto di versamento (le entrate non
 *                              possono essere precedenti)
 * @param partenzaImpostata i contanti di partenza sono stati impostati (o ci sono già serate):
 *                          finché no, la pagina del cassetto chiede di farlo
 */
public record Cassetto(
        long id,
        String codice,
        String nome,
        BigDecimal contantiIniziali,
        LocalDate dataInizio,
        long contoVersamentoId,
        String contoVersamento,
        LocalDate inizioContoVersamento,
        String permesso,
        BigDecimal contanti,
        LocalDate ultimaSerata,
        boolean partenzaImpostata) {

    public static final String PUNTO_INCONTRO = "PUNTO_INCONTRO";

    /** Con serate già contate, correggere i contanti di partenza richiede il motivo. */
    public boolean haSerate() {
        return ultimaSerata != null;
    }
}
