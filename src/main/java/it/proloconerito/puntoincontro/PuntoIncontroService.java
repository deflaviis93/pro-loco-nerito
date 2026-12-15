package it.proloconerito.puntoincontro;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import it.proloconerito.cassa.CalendarioCassa;
import it.proloconerito.cassa.CategorieRepository;
import it.proloconerito.cassa.MovimentiRepository;
import it.proloconerito.cassa.RegistrazioneNonValida;

/**
 * Conteggio di chiusura del punto incontro: chi chiude conta banconote e monete, l'app
 * confronta il contato con i contanti di inizio serata (l'incasso, al netto delle spese
 * pagate dal cassetto); chi chiude sceglie quanto portare via.
 * Quello che si porta via entra nella cassa come entrata "Incasso bar": è l'unico
 * movimento della cassa che nasce dal punto incontro.
 * Il database ricontrolla tutto (vedi V5__punto_incontro.sql).
 */
@Service
public class PuntoIncontroService {

    private static final Logger log = LoggerFactory.getLogger(PuntoIncontroService.class);

    static final String BANCONOTE_NON_VALIDE = "Le banconote devono essere un multiplo di 5 €.";
    static final String VERSATO_NON_VALIDO = "Puoi portare in cassa da 0 € fino a tutto il contato.";
    static final String VERSATO_MANCANTE = "Indica quanto porti in cassa (anche 0).";
    private static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final CassettiRepository cassetti;
    private final SerateRepository serate;
    private final MovimentiRepository movimenti;
    private final CategorieRepository categorie;
    private final CalendarioCassa calendario;

    public PuntoIncontroService(CassettiRepository cassetti, SerateRepository serate, MovimentiRepository movimenti,
                                CategorieRepository categorie, CalendarioCassa calendario) {
        this.cassetti = cassetti;
        this.serate = serate;
        this.movimenti = movimenti;
        this.categorie = categorie;
        this.calendario = calendario;
    }

    public DatiConteggio nuoviDati() {
        var dati = new DatiConteggio();
        dati.setClientUuid(UUID.randomUUID());
        dati.setData(calendario.serata());
        return dati;
    }

    public Conteggio calcola(Cassetto cassetto, DatiConteggio dati) {
        return Conteggio.calcola(cassetto.contanti(), dati.getBanconote(), dati.getMonete());
    }

    /**
     * Le serate del mese richiesto; senza mese, o fuori dall'intervallo navigabile
     * (dal mese di inizio a quello corrente), il mese corrente.
     */
    public MeseSerate mese(Cassetto cassetto, YearMonth richiesto) {
        YearMonth ultimo = YearMonth.from(calendario.serata());
        YearMonth primo = YearMonth.from(cassetto.dataInizio());
        if (primo.isAfter(ultimo)) {
            primo = ultimo;
        }
        YearMonth scelto = richiesto != null && !richiesto.isBefore(primo) && !richiesto.isAfter(ultimo)
                ? richiesto : ultimo;
        return MeseSerate.di(scelto, serate.traDate(cassetto.id(), scelto.atDay(1), scelto.atEndOfMonth()),
                primo, ultimo);
    }

    /**
     * Controlli che dipendono dallo stato del cassetto (quelli sui singoli campi sono nelle annotazioni).
     * L'importo da portare in cassa si controlla solo se è già stato scelto.
     */
    public List<String> controlla(Cassetto cassetto, DatiConteggio dati) {
        List<String> problemi = new ArrayList<>();
        if (!dati.banconoteValide()) {
            problemi.add(BANCONOTE_NON_VALIDE);
        }
        LocalDate data = dati.getData();
        if (data != null) {
            if (data.isAfter(calendario.oggi())) {
                problemi.add("La data della serata non può essere nel futuro.");
            }
            if (data.isBefore(cassetto.dataInizio())) {
                problemi.add("La data è anteriore all'inizio del punto incontro (" + DATA.format(cassetto.dataInizio())
                        + ").");
            }
            if (cassetto.ultimaSerata() != null && !data.isAfter(cassetto.ultimaSerata())) {
                problemi.add("La serata del " + DATA.format(cassetto.ultimaSerata())
                        + " è già stata contata: la data deve essere successiva.");
            }
        }
        BigDecimal versato = dati.getVersato();
        if (dati.completo() && data != null && versato != null) {
            Conteggio c = calcola(cassetto, dati);
            if (!c.versamentoValido(versato)) {
                problemi.add(VERSATO_NON_VALIDO);
            } else if (versato.signum() > 0 && data.isBefore(cassetto.inizioContoVersamento())) {
                problemi.add("La data è anteriore al saldo iniziale del conto \"" + cassetto.contoVersamento()
                        + "\" (" + DATA.format(cassetto.inizioContoVersamento()) + ").");
            }
        }
        return problemi;
    }

    /**
     * Salva il conteggio e, se si porta via qualcosa, l'entrata nel conto di versamento.
     * Se lo stesso conteggio (stesso client_uuid) è già stato salvato, per un doppio tocco
     * su "Conferma", non registra nulla e restituisce quello.
     */
    @Transactional
    public Esito registra(long cassettoId, DatiConteggio dati, long utenteId) {
        Cassetto cassetto = cassetti.trova(cassettoId)
                .orElseThrow(() -> new RegistrazioneNonValida("Punto incontro non trovato."));
        var giaSalvata = serate.perClientUuid(dati.getClientUuid());
        if (giaSalvata.isPresent()) {
            var s = giaSalvata.get();
            return new Esito(s.incasso(), s.versato(), s.resta(), cassetto.contoVersamento());
        }

        List<String> problemi = new ArrayList<>(controlla(cassetto, dati));
        if (dati.getVersato() == null) {
            problemi.add(VERSATO_MANCANTE);
        }
        if (!problemi.isEmpty()) {
            throw new RegistrazioneNonValida(String.join(" ", problemi));
        }

        Conteggio c = calcola(cassetto, dati);
        BigDecimal versato = dati.getVersato();
        Long movimento = null;
        if (versato.signum() > 0) {
            movimento = movimenti.inserisciEntrata(dati.getData(), versato, cassetto.contoVersamentoId(),
                    categorie.idObbligatorio(CategorieRepository.INCASSO_BAR),
                    cassetto.nome() + ", serata del " + DATA.format(dati.getData()), utenteId);
        }
        serate.inserisci(cassettoId, dati, c, versato, movimento, utenteId);
        log.info("Serata del {} registrata: cassetto {}, utente {}, entrata in cassa {}", dati.getData(),
                cassetto.codice(), utenteId, movimento == null ? "nessuna" : "movimento " + movimento);
        return new Esito(c.incasso(), versato, c.resta(versato), cassetto.contoVersamento());
    }

    /** Il risultato di un conteggio salvato, per il messaggio di conferma. */
    public record Esito(BigDecimal incasso, BigDecimal versato, BigDecimal resta, String contoVersamento) {
    }
}
