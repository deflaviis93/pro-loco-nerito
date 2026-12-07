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
 * I conti di prova hanno permessi di prova: così i conti fissi restano gli
 * unici con i permessi CONTO_* e non vengono toccati dai test.
 */
@Component
class CassaDiProva {

    /** Data del saldo iniziale dei conti di prova: le serate dei test vengono dopo. */
    static final LocalDate INIZIO = LocalDate.now().minusDays(30);

    /** Permessi dei conti di prova. */
    static final String PERMESSO_ALTRO = "PROVA_ALTRO";
    static final String PERMESSO_CASSA = "PROVA_CASSA";

    private final ContiRepository conti;
    private final JdbcClient jdbc;

    CassaDiProva(ContiRepository conti, JdbcClient jdbc) {
        this.conti = conti;
        this.jdbc = jdbc;
    }

    record Coppia(long cassa, long altro) {
    }

    /** Una cassa con il saldo iniziale dato e un altro conto vuoto, dove fare giroconti. */
    Coppia nuovaCoppia(String saldoIniziale) {
        String suffisso = UUID.randomUUID().toString().substring(0, 8);
        long cassa = nuovoConto("Cassa di prova " + suffisso, PERMESSO_CASSA, saldoIniziale);
        long altro = nuovoConto("Altro conto di prova " + suffisso, PERMESSO_ALTRO, "0");
        return new Coppia(cassa, altro);
    }

    long nuovoConto(String nome, String permesso, String saldoIniziale) {
        return nuovoConto(nome, permesso, saldoIniziale, INIZIO);
    }

    long nuovoConto(String nome, String permesso, String saldoIniziale, LocalDate dataSaldo) {
        jdbc.sql("INSERT INTO permessi (codice, descrizione) VALUES (:p, 'Permesso di prova') ON CONFLICT DO NOTHING")
                .param("p", permesso)
                .update();
        return jdbc.sql("""
                INSERT INTO conti (nome, tipo, permesso, saldo_iniziale, data_saldo_iniziale)
                VALUES (:nome, 'CONTANTI', :permesso, :saldo, :data)
                RETURNING id
                """)
                .param("nome", nome)
                .param("permesso", permesso)
                .param("saldo", new BigDecimal(saldoIniziale))
                .param("data", dataSaldo)
                .query(Long.class)
                .single();
    }

    /** Un evento con nome unico; restituisce l'id. */
    long nuovoEvento(String nome) {
        return jdbc.sql("INSERT INTO eventi (nome) VALUES (:n) RETURNING id")
                .param("n", nome + " " + UUID.randomUUID().toString().substring(0, 8)).query(Long.class).single();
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
