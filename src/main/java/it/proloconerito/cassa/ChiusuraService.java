package it.proloconerito.cassa;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Chiusura serale di un conto con fondo cassa (il punto incontro).
 *
 * Con una sola conferma scrive, in un'unica transazione:
 * la riga in chiusure_cassa, l'entrata "Incasso bar", le spese pagate dal
 * cassetto, l'eventuale ammanco ("Differenze di cassa") e il giroconto di
 * quanto si versa. Il database ricontrolla tutto (vedi V2__cassa.sql).
 */
@Service
public class ChiusuraService {

    /** Prima di quest'ora la serata è ancora quella del giorno prima. */
    static final int ORA_CAMBIO_GIORNATA = 6;

    private final ContiRepository conti;
    private final ChiusureRepository chiusure;
    private final CategorieRepository categorie;
    private final Clock orologio;

    public ChiusuraService(ContiRepository conti, ChiusureRepository chiusure,
                           CategorieRepository categorie, Clock orologio) {
        this.conti = conti;
        this.chiusure = chiusure;
        this.categorie = categorie;
        this.orologio = orologio;
    }

    /** Data della serata: dopo mezzanotte (fino alle 6) è ancora il giorno prima. */
    public LocalDate dataProposta() {
        LocalDateTime adesso = LocalDateTime.now(orologio);
        LocalDate oggi = adesso.toLocalDate();
        return adesso.getHour() < ORA_CAMBIO_GIORNATA ? oggi.minusDays(1) : oggi;
    }

    public Optional<LocalDate> ultimaChiusura(long contoId) {
        return chiusure.ultimaData(contoId);
    }

    /** Dati iniziali del form: nuovo identificativo, data proposta, una riga di spesa vuota. */
    public DatiChiusura nuoviDati() {
        var dati = new DatiChiusura();
        dati.setClientUuid(UUID.randomUUID());
        dati.setData(dataProposta());
        aggiungiRigaSpesa(dati);
        return dati;
    }

    public void aggiungiRigaSpesa(DatiChiusura dati) {
        var spesa = new DatiChiusura.Spesa();
        spesa.setCategoriaId(categorie.idPerNome(CategorieRepository.SPESA_PREDEFINITA));
        dati.getSpese().add(spesa);
    }

    public RiepilogoChiusura riepilogo(Conto conto, DatiChiusura dati) {
        return RiepilogoChiusura.calcola(conto.saldo(), conto.fondoCassa(), dati.getBanconote(),
                dati.getMonete(), dati.totaleSpese(), dati.getVersato());
    }

    /** Controlli che dipendono dallo stato della cassa (quelli sui singoli campi sono nelle annotazioni). */
    public List<String> controlla(Conto conto, DatiChiusura dati) {
        List<String> problemi = new ArrayList<>();
        LocalDate data = dati.getData();
        if (data != null) {
            if (data.isAfter(LocalDate.now(orologio))) {
                problemi.add("La data della serata non può essere nel futuro.");
            }
            if (data.isBefore(conto.dataSaldoIniziale())) {
                problemi.add("La data è anteriore al saldo iniziale del conto.");
            }
            chiusure.ultimaData(conto.id())
                    .filter(ultima -> !data.isAfter(ultima))
                    .ifPresent(ultima -> problemi.add("La serata del " + ultima.getDayOfMonth() + "/"
                            + ultima.getMonthValue() + " è già stata chiusa: la data deve essere successiva."));
        }
        for (DatiChiusura.Spesa spesa : dati.speseCompilate()) {
            if (spesa.getImporto() == null) {
                problemi.add("Manca l'importo della spesa \"" + spesa.getDescrizione() + "\".");
            } else if (spesa.getDescrizione() == null || spesa.getDescrizione().isBlank()) {
                problemi.add("Scrivi cosa è stato comprato con la spesa di " + spesa.getImporto() + " €.");
            }
            if (spesa.getCategoriaId() == null) {
                problemi.add("Scegli la categoria di ogni spesa.");
            }
        }
        return problemi;
    }

    /** Il versamento non può superare i contanti contati (si controlla sul riepilogo). */
    public Optional<String> problemaVersamento(Conto conto, DatiChiusura dati) {
        RiepilogoChiusura r = riepilogo(conto, dati);
        if (r.versamentoValido()) {
            return Optional.empty();
        }
        return Optional.of("Non si può versare più di quanto c'è in cassa (" + r.contato() + " €).");
    }

    /**
     * Salva la chiusura. Se la stessa chiusura (stesso client_uuid) è già stata
     * salvata, per esempio per un doppio tocco su "Conferma", restituisce quella.
     */
    @Transactional
    public long conferma(long contoId, DatiChiusura dati, long utenteId) {
        Optional<Long> giaSalvata = chiusure.idPerClientUuid(dati.getClientUuid());
        if (giaSalvata.isPresent()) {
            return giaSalvata.get();
        }

        Conto conto = conti.trova(contoId)
                .filter(c -> c.attivo() && c.conChiusura())
                .orElseThrow(() -> new ChiusuraNonValida("Questo conto non prevede la chiusura serale."));
        List<String> problemi = new ArrayList<>(controlla(conto, dati));
        problemaVersamento(conto, dati).ifPresent(problemi::add);
        if (!problemi.isEmpty()) {
            throw new ChiusuraNonValida(String.join(" ", problemi));
        }

        RiepilogoChiusura r = riepilogo(conto, dati);
        LocalDate data = dati.getData();
        long id = chiusure.inserisci(contoId, dati, r, utenteId);

        for (DatiChiusura.Spesa spesa : dati.speseCompilate()) {
            chiusure.inserisciMovimento(id, data, spesa.getImporto(), contoId, null,
                    spesa.getCategoriaId(), spesa.getDescrizione(), utenteId);
        }
        if (r.incasso().signum() > 0) {
            chiusure.inserisciMovimento(id, data, r.incasso(), null, contoId,
                    categorie.idPerNome(CategorieRepository.INCASSO_BAR), null, utenteId);
        }
        if (r.ammanco()) {
            chiusure.inserisciMovimento(id, data, r.differenza(), contoId, null,
                    categorie.idPerNome(CategorieRepository.DIFFERENZE_DI_CASSA),
                    "Ammanco alla chiusura serale", utenteId);
        }
        if (r.versato().signum() > 0) {
            chiusure.inserisciMovimento(id, data, r.versato(), contoId, conto.contoVersamentoId(),
                    null, "Versamento alla chiusura serale", utenteId);
        }
        return id;
    }
}
