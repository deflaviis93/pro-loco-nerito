package it.proloconerito.puntoincontro;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Prepara cassetti inventati per i test, ognuno con il suo conto di versamento. Serate
 * e movimenti non si cancellano, quindi ogni test usa un cassetto nuovo (il punto
 * incontro vero non viene toccato). Permessi di prova, importi inventati.
 */
@Component
class PuntoIncontroDiProva {

    /** Inizio dei cassetti e dei conti di prova: le serate dei test vengono dopo. */
    static final LocalDate INIZIO = LocalDate.now().minusDays(30);

    static final String PERMESSO_BAR = "PROVA_BAR";
    private static final String PERMESSO_CONTO = "PROVA_CONTO_BAR";

    private final JdbcClient jdbc;
    private final CassettiRepository cassetti;

    PuntoIncontroDiProva(JdbcClient jdbc, CassettiRepository cassetti) {
        this.jdbc = jdbc;
        this.cassetti = cassetti;
    }

    /** Un cassetto con i contanti iniziali dati; restituisce l'id. */
    long nuovoCassetto(String contantiIniziali) {
        return nuovoCassetto(contantiIniziali, INIZIO);
    }

    /** Con il conto di versamento che inizia alla data indicata. */
    long nuovoCassetto(String contantiIniziali, LocalDate inizioConto) {
        String suffisso = UUID.randomUUID().toString().substring(0, 8);
        for (String permesso : new String[] {PERMESSO_BAR, PERMESSO_CONTO}) {
            jdbc.sql("INSERT INTO permessi (codice, descrizione) VALUES (:p, 'Permesso di prova') ON CONFLICT DO NOTHING")
                    .param("p", permesso)
                    .update();
        }
        long conto = jdbc.sql("""
                INSERT INTO conti (nome, tipo, permesso, saldo_iniziale, data_saldo_iniziale)
                VALUES (:nome, 'CONTANTI', :permesso, 0, :data)
                RETURNING id
                """)
                .param("nome", "Cassa del bar di prova " + suffisso)
                .param("permesso", PERMESSO_CONTO)
                .param("data", inizioConto)
                .query(Long.class)
                .single();
        return jdbc.sql("""
                INSERT INTO cassetti (nome, contanti_iniziali, data_inizio, conto_versamento_id, permesso)
                VALUES (:nome, :iniziali, :data, :conto, :permesso)
                RETURNING id
                """)
                .param("nome", "Bar di prova " + suffisso)
                .param("iniziali", new BigDecimal(contantiIniziali))
                .param("data", INIZIO)
                .param("conto", conto)
                .param("permesso", PERMESSO_BAR)
                .query(Long.class)
                .single();
    }

    Cassetto cassetto(long id) {
        return cassetti.trova(id).orElseThrow();
    }

    /** Saldo del conto di versamento del cassetto. */
    BigDecimal saldoVersamento(long cassettoId) {
        return jdbc.sql("SELECT fn_saldo_conto(conto_versamento_id) FROM cassetti WHERE id = :id")
                .param("id", cassettoId)
                .query(BigDecimal.class)
                .single();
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

    static DatiConteggio conteggio(LocalDate data, String banconote, String monete, String versato) {
        var dati = conteggio(data, banconote, monete);
        dati.setVersato(new BigDecimal(versato));
        return dati;
    }
}
