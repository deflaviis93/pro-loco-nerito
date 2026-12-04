package it.proloconerito.cassa;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Prepara conti inventati per i test. Movimenti e chiusure non si cancellano
 * (lo impedisce il database), quindi ogni test usa conti nuovi con nomi unici.
 */
@Component
class CassaDiProva {

    /** Data del saldo iniziale dei conti di prova: le serate dei test vengono dopo. */
    static final LocalDate INIZIO = LocalDate.now().minusDays(30);

    private final ContiRepository conti;
    private final JdbcClient jdbc;

    CassaDiProva(ContiRepository conti, JdbcClient jdbc) {
        this.conti = conti;
        this.jdbc = jdbc;
    }

    record Coppia(long puntoIncontro, long tesoriere) {
    }

    /** Un conto con chiusura serale (fondo 40, saldo iniziale dato) e il conto dove si versa. */
    Coppia nuovaCoppia(String saldoIniziale) {
        String suffisso = UUID.randomUUID().toString().substring(0, 8);
        var tesoriere = new ContoForm();
        tesoriere.setNome("Cassa di prova " + suffisso);
        tesoriere.setDataSaldoIniziale(INIZIO);
        long idTesoriere = conti.inserisci(tesoriere);

        var bar = new ContoForm();
        bar.setNome("Bar di prova " + suffisso);
        bar.setSaldoIniziale(new BigDecimal(saldoIniziale));
        bar.setDataSaldoIniziale(INIZIO);
        bar.setFondoCassa(new BigDecimal("40.00"));
        bar.setContoVersamentoId(idTesoriere);
        return new Coppia(conti.inserisci(bar), idTesoriere);
    }

    BigDecimal saldo(long contoId) {
        return conti.trova(contoId).orElseThrow().saldo();
    }

    long idAmministratore() {
        return jdbc.sql("SELECT id FROM utenti WHERE username = 'Admin-Test'").query(Long.class).single();
    }

    static DatiChiusura dati(LocalDate data, String banconote, String monete, String versato,
                             List<DatiChiusura.Spesa> spese) {
        var dati = new DatiChiusura();
        dati.setClientUuid(UUID.randomUUID());
        dati.setData(data);
        dati.setBanconote(new BigDecimal(banconote));
        dati.setMonete(new BigDecimal(monete));
        dati.setVersato(versato == null ? null : new BigDecimal(versato));
        dati.setSpese(new java.util.ArrayList<>(spese));
        return dati;
    }

    static DatiChiusura.Spesa spesa(String descrizione, String importo, long categoriaId) {
        var spesa = new DatiChiusura.Spesa();
        spesa.setDescrizione(descrizione);
        spesa.setImporto(new BigDecimal(importo));
        spesa.setCategoriaId(categoriaId);
        return spesa;
    }
}
