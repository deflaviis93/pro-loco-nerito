package it.proloconerito.cassa;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Entrate, spese e giroconti registrati dalla pagina di un conto.
 * Il database ricontrolla coerenza della categoria, conti attivi e date (V2__cassa.sql).
 */
@Service
public class MovimentiService {

    static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final MovimentiRepository movimenti;
    private final CategorieRepository categorie;
    private final ContiRepository conti;
    private final CalendarioCassa calendario;

    public MovimentiService(MovimentiRepository movimenti, CategorieRepository categorie,
                            ContiRepository conti, CalendarioCassa calendario) {
        this.movimenti = movimenti;
        this.categorie = categorie;
        this.conti = conti;
        this.calendario = calendario;
    }

    /** Form vuoto: nuovo identificativo e data proposta; dal punto incontro il giroconto va in cassa. */
    public MovimentoForm nuovoForm(Conto conto, TipoMovimento tipo) {
        var form = new MovimentoForm();
        form.setClientUuid(UUID.randomUUID());
        form.setData(calendario.proposta(conto));
        if (tipo == TipoMovimento.GIROCONTO && conto.conConteggio()) {
            // Dal punto incontro i soldi vanno di solito in cassa
            conti.perCodice(Conto.CASSA).ifPresent(c -> form.setContoA(c.id()));
        }
        return form;
    }

    /** Conti che possono ricevere un giroconto da questo. */
    public List<Conto> destinazioni(Conto conto) {
        return conti.tutti().stream().filter(c -> c.attivo() && c.id() != conto.id()).toList();
    }

    /** Controlli che dipendono dai dati (quelli sui singoli campi sono nelle annotazioni del form). */
    public List<String> controlla(Conto conto, TipoMovimento tipo, MovimentoForm form) {
        List<String> problemi = new ArrayList<>();
        if (!conto.ammette(tipo)) {
            problemi.add("In questo conto entrate e spese risultano dal conteggio di chiusura.");
            return problemi;
        }
        if (form.getData() != null) {
            if (form.getData().isAfter(calendario.oggi())) {
                problemi.add("La data non può essere nel futuro.");
            }
            if (form.getData().isBefore(conto.dataSaldoIniziale())) {
                problemi.add("La data è anteriore al saldo iniziale del conto ("
                        + DATA.format(conto.dataSaldoIniziale()) + ").");
            }
        }
        if (tipo == TipoMovimento.GIROCONTO) {
            boolean valida = form.getContoA() != null
                    && destinazioni(conto).stream().anyMatch(c -> c.id() == form.getContoA());
            if (!valida) {
                problemi.add("Scegli il conto dove vanno i soldi.");
            }
        } else {
            boolean valida = form.getCategoriaId() != null
                    && categorie.selezionabili(tipo).stream().anyMatch(c -> c.id() == form.getCategoriaId());
            if (!valida) {
                problemi.add("Scegli la categoria.");
            }
        }
        return problemi;
    }

    @Transactional
    public void registra(Conto conto, TipoMovimento tipo, MovimentoForm form, long utenteId) {
        List<String> problemi = controlla(conto, tipo, form);
        if (!problemi.isEmpty()) {
            throw new RegistrazioneNonValida(String.join(" ", problemi));
        }
        Long contoDa = tipo == TipoMovimento.ENTRATA ? null : conto.id();
        Long contoA = switch (tipo) {
            case ENTRATA -> conto.id();
            case SPESA -> null;
            case GIROCONTO -> form.getContoA();
        };
        Long categoria = tipo == TipoMovimento.GIROCONTO ? null : form.getCategoriaId();
        movimenti.inserisci(form.getClientUuid(), form.getData(), form.getImporto(), contoDa, contoA,
                categoria, form.getDescrizione(), null, utenteId);
    }
}
