package it.proloconerito.cassa;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Conteggio di chiusura del punto incontro: chi chiude conta banconote e monete,
 * l'app confronta il contato con il saldo registrato e scrive la differenza come
 * entrata "Incasso bar" (o come uscita "Differenze di cassa" se mancano soldi).
 * È l'unico modo in cui entrano o escono soldi dal punto incontro, oltre ai
 * giroconti (lo spostamento in cassa): le spese pagate dal cassetto non si
 * registrano, l'incasso è al netto.
 * Il database ricontrolla tutto (vedi V3__conti_fissi.sql).
 */
@Service
public class ConteggioService {

    static final String BANCONOTE_NON_VALIDE = "Le banconote devono essere un multiplo di 5 €.";

    private final ConteggiRepository conteggi;
    private final MovimentiRepository movimenti;
    private final CategorieRepository categorie;
    private final ContiRepository conti;
    private final CalendarioCassa calendario;

    public ConteggioService(ConteggiRepository conteggi, MovimentiRepository movimenti,
                            CategorieRepository categorie, ContiRepository conti, CalendarioCassa calendario) {
        this.conteggi = conteggi;
        this.movimenti = movimenti;
        this.categorie = categorie;
        this.conti = conti;
        this.calendario = calendario;
    }

    public DatiConteggio nuoviDati() {
        var dati = new DatiConteggio();
        dati.setClientUuid(UUID.randomUUID());
        dati.setData(calendario.serata());
        return dati;
    }

    public Optional<ConteggiRepository.ConteggioSalvato> ultimo(long contoId) {
        return conteggi.ultimo(contoId);
    }

    public Conteggio calcola(Conto conto, DatiConteggio dati) {
        return Conteggio.calcola(conto.saldo(), conto.fondoCassa(), dati.getBanconote(), dati.getMonete());
    }

    /** Controlli che dipendono dallo stato del conto (quelli sui singoli campi sono nelle annotazioni). */
    public List<String> controlla(Conto conto, DatiConteggio dati) {
        List<String> problemi = new ArrayList<>();
        if (!conto.conConteggio()) {
            problemi.add("Questo conto non prevede il conteggio di chiusura.");
        }
        if (!dati.banconoteValide()) {
            problemi.add(BANCONOTE_NON_VALIDE);
        }
        LocalDate data = dati.getData();
        if (data != null) {
            if (data.isAfter(calendario.oggi())) {
                problemi.add("La data della serata non può essere nel futuro.");
            }
            if (data.isBefore(conto.dataSaldoIniziale())) {
                problemi.add("La data è anteriore al saldo iniziale del conto.");
            }
            conteggi.ultimo(conto.id())
                    .map(ConteggiRepository.ConteggioSalvato::data)
                    .filter(ultima -> !data.isAfter(ultima))
                    .ifPresent(ultima -> problemi.add("La serata del " + MovimentiService.DATA.format(ultima)
                            + " è già stata contata: la data deve essere successiva."));
        }
        return problemi;
    }

    /**
     * Salva il conteggio e il movimento di incasso o ammanco. Se lo stesso conteggio
     * (stesso client_uuid) è già stato salvato, per un doppio tocco su "Conferma",
     * non registra nulla e restituisce quello.
     */
    @Transactional
    public Conteggio registra(long contoId, DatiConteggio dati, long utenteId) {
        Conto conto = conti.trova(contoId)
                .filter(Conto::attivo)
                .orElseThrow(() -> new RegistrazioneNonValida("Conto non trovato."));
        Optional<ConteggiRepository.ConteggioSalvato> giaSalvato = conteggi.perClientUuid(dati.getClientUuid());
        if (giaSalvato.isPresent()) {
            var s = giaSalvato.get();
            return Conteggio.calcola(s.saldoRegistrato(), conto.fondoCassa(), s.banconote(), s.monete());
        }

        List<String> problemi = controlla(conto, dati);
        if (!problemi.isEmpty()) {
            throw new RegistrazioneNonValida(String.join(" ", problemi));
        }

        Conteggio c = calcola(conto, dati);
        long id = conteggi.inserisci(contoId, dati, c, utenteId);
        if (c.incasso().signum() > 0) {
            movimenti.inserisci(null, dati.getData(), c.incasso(), null, contoId,
                    categorie.idObbligatorio(CategorieRepository.INCASSO_BAR), null, null, "Conteggio di chiusura", id,
                    utenteId);
        }
        if (c.ammanco()) {
            movimenti.inserisci(null, dati.getData(), c.differenza(), contoId, null,
                    categorie.idObbligatorio(CategorieRepository.DIFFERENZE_DI_CASSA), null, null,
                    "Ammanco al conteggio di chiusura", id, utenteId);
        }
        return c;
    }
}
