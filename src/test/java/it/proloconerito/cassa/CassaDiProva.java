package it.proloconerito.cassa;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Prepara conti inventati per i test. Movimenti e conteggi non si cancellano
 * (lo impedisce il database), quindi ogni test usa conti nuovi con nomi unici,
 * inseriti direttamente nel database (l'app non crea conti).
 *
 * I conti di prova hanno permessi di prova: così i tre conti fissi restano gli
 * unici con i permessi CONTO_* e non vengono toccati dai test.
 */
@Component
class CassaDiProva {

    /** Data del saldo iniziale dei conti di prova: le serate dei test vengono dopo. */
    static final LocalDate INIZIO = LocalDate.now().minusDays(30);

    /** Permessi dei conti di prova. */
    static final String PERMESSO_BAR = "PROVA_BAR";
    static final String PERMESSO_CASSA = "PROVA_CASSA";

    private final ContiRepository conti;
    private final JdbcClient jdbc;

    CassaDiProva(ContiRepository conti, JdbcClient jdbc) {
        this.conti = conti;
        this.jdbc = jdbc;
    }

    record Coppia(long puntoIncontro, long cassa) {
    }

    /** Un bar con conteggio di chiusura (fondo 40, saldo iniziale dato) e una cassa dove versare. */
    Coppia nuovaCoppia(String saldoIniziale) {
        String suffisso = UUID.randomUUID().toString().substring(0, 8);
        long cassa = nuovoConto("Cassa di prova " + suffisso, PERMESSO_CASSA, "0", null);
        long bar = nuovoConto("Bar di prova " + suffisso, PERMESSO_BAR, saldoIniziale, "40.00");
        return new Coppia(bar, cassa);
    }

    long nuovoConto(String nome, String permesso, String saldoIniziale, String fondoCassa) {
        return nuovoConto(nome, permesso, saldoIniziale, fondoCassa, INIZIO);
    }

    long nuovoConto(String nome, String permesso, String saldoIniziale, String fondoCassa, LocalDate dataSaldo) {
        jdbc.sql("INSERT INTO permessi (codice, descrizione) VALUES (:p, 'Permesso di prova') ON CONFLICT DO NOTHING")
                .param("p", permesso)
                .update();
        return jdbc.sql("""
                INSERT INTO conti (nome, tipo, permesso, saldo_iniziale, data_saldo_iniziale, fondo_cassa)
                VALUES (:nome, 'CONTANTI', :permesso, :saldo, :data, :fondo)
                RETURNING id
                """)
                .param("nome", nome)
                .param("permesso", permesso)
                .param("saldo", new BigDecimal(saldoIniziale))
                .param("data", dataSaldo)
                .param("fondo", fondoCassa == null ? null : new BigDecimal(fondoCassa))
                .query(Long.class)
                .single();
    }

    /** Un evento con nome unico; restituisce l'id. */
    long nuovoEvento(String nome, boolean vincolato) {
        var form = new EventoForm();
        form.setNome(nome + " " + UUID.randomUUID().toString().substring(0, 8));
        form.setVincolato(vincolato);
        return jdbc.sql("INSERT INTO eventi (nome, vincolato) VALUES (:n, :v) RETURNING id")
                .param("n", form.getNome()).param("v", vincolato).query(Long.class).single();
    }

    long nuovaVoce(long eventoId, String nome) {
        return jdbc.sql("INSERT INTO voci_evento (evento_id, nome) VALUES (:e, :n) RETURNING id")
                .param("e", eventoId).param("n", nome).query(Long.class).single();
    }

    Conto conto(long id) {
        return conti.trova(id).orElseThrow();
    }

    BigDecimal saldo(long contoId) {
        return conto(contoId).saldo();
    }

    long idAmministratore() {
        return jdbc.sql("SELECT id FROM utenti WHERE username = 'Admin-Test'").query(Long.class).single();
    }

    static DatiConteggio conteggio(LocalDate data, String banconote, String monete) {
        var dati = new DatiConteggio();
        dati.setClientUuid(UUID.randomUUID());
        dati.setData(data);
        dati.setBanconote(new BigDecimal(banconote));
        dati.setMonete(new BigDecimal(monete));
        return dati;
    }

    static MovimentoForm movimento(LocalDate data, String importo, Long categoriaId, Long contoA, String descrizione) {
        var form = new MovimentoForm();
        form.setClientUuid(UUID.randomUUID());
        form.setData(data);
        form.setImporto(new BigDecimal(importo));
        form.setCategoriaId(categoriaId);
        form.setContoA(contoA);
        form.setDescrizione(descrizione);
        return form;
    }
}
