package it.proloconerito.cassa;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Giustificativi e loro pagine: si inseriscono e si annullano, mai cancellati né modificati. */
@Repository
public class GiustificativiRepository {

    /** Una pagina già controllata e salvata nell'archivio. */
    public record FileCaricato(String chiave, String nome, String tipoMime, long dimensione, String sha256) {
    }

    private record Testata(long id, long movimentoId, long numeroProg, String caricatoDa, OffsetDateTime caricatoIl) {
    }

    private final JdbcClient jdbc;

    public GiustificativiRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Nuovo giustificativo con le sue pagine, nell'ordine dato; restituisce il numero progressivo. */
    @Transactional
    public long inserisci(long movimentoId, long caricatoDa, List<FileCaricato> pagine) {
        if (pagine.isEmpty()) {
            throw new IllegalArgumentException("Un giustificativo ha almeno una pagina");
        }
        record Inserito(long id, long numeroProg) {
        }
        Inserito g = jdbc.sql("""
                INSERT INTO giustificativi (movimento_id, caricato_da) VALUES (:movimento, :utente)
                RETURNING id, numero_prog
                """)
                .param("movimento", movimentoId)
                .param("utente", caricatoDa)
                .query(Inserito.class)
                .single();
        int numero = 1;
        for (FileCaricato f : pagine) {
            jdbc.sql("""
                    INSERT INTO giustificativi_file (giustificativo_id, pagina, chiave_file, nome_file, tipo_mime,
                                                     dimensione, sha256)
                    VALUES (:g, :pagina, :chiave, :nome, :tipo, :dimensione, :sha256)
                    """)
                    .param("g", g.id())
                    .param("pagina", numero++)
                    .param("chiave", f.chiave())
                    .param("nome", f.nome())
                    .param("tipo", f.tipoMime())
                    .param("dimensione", f.dimensione())
                    .param("sha256", f.sha256())
                    .update();
        }
        return g.numeroProg();
    }

    /** I giustificativi validi (non annullati) del movimento, con le pagine. */
    public List<Giustificativo> diMovimento(long movimentoId) {
        List<Testata> testate = jdbc.sql("""
                SELECT g.id, g.movimento_id, g.numero_prog, btrim(u.nome || ' ' || u.cognome) AS caricato_da,
                       g.caricato_il
                FROM giustificativi g
                JOIN utenti u ON u.id = g.caricato_da
                WHERE g.movimento_id = :m AND g.annullato_il IS NULL
                ORDER BY g.numero_prog
                """)
                .param("m", movimentoId)
                .query(Testata.class)
                .list();
        Map<Long, List<Giustificativo.Pagina>> pagine = jdbc.sql("""
                SELECT f.id, f.giustificativo_id, f.pagina, f.chiave_file, f.nome_file, f.tipo_mime, f.dimensione
                FROM giustificativi_file f
                JOIN giustificativi g ON g.id = f.giustificativo_id
                WHERE g.movimento_id = :m AND g.annullato_il IS NULL
                ORDER BY f.giustificativo_id, f.pagina
                """)
                .param("m", movimentoId)
                .query(Giustificativo.Pagina.class)
                .list()
                .stream()
                .collect(Collectors.groupingBy(Giustificativo.Pagina::giustificativoId));
        return testate.stream()
                .map(t -> new Giustificativo(t.id(), t.movimentoId(), t.numeroProg(), t.caricatoDa(), t.caricatoIl(),
                        pagine.getOrDefault(t.id(), List.of())))
                .toList();
    }

    /**
     * Un giustificativo nell'archivio della cassa, con il suo movimento. {@code importo} con il
     * segno (negativo per le spese); {@code contesto}: evento e voce.
     */
    public record InArchivio(long id, long numeroProg, long movimentoId, LocalDate data, BigDecimal importo,
                             String descrizione, String categoria, String conto, String contesto,
                             List<Giustificativo.Pagina> pagine) {

        public boolean entrata() {
            return importo.signum() > 0;
        }

        /** La descrizione o, se manca, la categoria. */
        public String titolo() {
            return descrizione != null ? descrizione : categoria;
        }

        /** Conto, poi la categoria (se non è già nel titolo), evento e voce. */
        public String sottotitolo() {
            return Stream.of(conto, descrizione != null ? categoria : null, contesto)
                    .filter(t -> t != null && !t.isBlank())
                    .collect(Collectors.joining(" · "));
        }

        /** La prima pagina, per l'anteprima. */
        public Giustificativo.Pagina copertina() {
            return pagine.getFirst();
        }
    }

    private record RigaArchivio(long id, long numeroProg, long movimentoId, LocalDate data, BigDecimal importo,
                                String descrizione, String categoria, String conto, String contesto) {
    }

    /**
     * I giustificativi validi dei movimenti dei conti dati con data tra da e a (inclusi), dal
     * più recente. Il conto è quello del movimento (le entrate e le spese ne hanno uno solo).
     */
    public List<InArchivio> traDate(List<Long> conti, LocalDate da, LocalDate a) {
        if (conti.isEmpty()) {
            return List.of();
        }
        List<RigaArchivio> righe = jdbc.sql("""
                SELECT g.id, g.numero_prog, m.id AS movimento_id, m.data,
                       CASE WHEN m.conto_a IS NULL THEN -m.importo ELSE m.importo END AS importo,
                       m.descrizione, cat.nome AS categoria, c.nome AS conto,
                       concat_ws(' · ', ev.nome, vo.nome) AS contesto
                FROM giustificativi g
                JOIN movimenti m ON m.id = g.movimento_id
                JOIN conti c ON c.id = coalesce(m.conto_da, m.conto_a)
                LEFT JOIN categorie cat ON cat.id = m.categoria_id
                LEFT JOIN eventi ev ON ev.id = m.evento_id
                LEFT JOIN voci_evento vo ON vo.id = m.voce_id
                WHERE g.annullato_il IS NULL
                  AND c.id IN (:conti)
                  AND m.data BETWEEN :da AND :a
                ORDER BY m.data DESC, g.numero_prog DESC
                """)
                .param("conti", conti)
                .param("da", da)
                .param("a", a)
                .query(RigaArchivio.class)
                .list();
        if (righe.isEmpty()) {
            return List.of();
        }
        Map<Long, List<Giustificativo.Pagina>> pagine = jdbc.sql("""
                SELECT f.id, f.giustificativo_id, f.pagina, f.chiave_file, f.nome_file, f.tipo_mime, f.dimensione
                FROM giustificativi_file f
                WHERE f.giustificativo_id IN (:ids)
                ORDER BY f.giustificativo_id, f.pagina
                """)
                .param("ids", righe.stream().map(RigaArchivio::id).toList())
                .query(Giustificativo.Pagina.class)
                .list()
                .stream()
                .collect(Collectors.groupingBy(Giustificativo.Pagina::giustificativoId));
        return righe.stream()
                .filter(r -> pagine.containsKey(r.id()))
                .map(r -> new InArchivio(r.id(), r.numeroProg(), r.movimentoId(), r.data(), r.importo(),
                        r.descrizione(), r.categoria(), r.conto(), r.contesto(),
                        pagine.get(r.id())))
                .toList();
    }

    /** Una pagina di un giustificativo valido di questo movimento. */
    public Optional<Giustificativo.Pagina> pagina(long movimentoId, long fileId) {
        return jdbc.sql("""
                SELECT f.id, f.giustificativo_id, f.pagina, f.chiave_file, f.nome_file, f.tipo_mime, f.dimensione
                FROM giustificativi_file f
                JOIN giustificativi g ON g.id = f.giustificativo_id
                WHERE f.id = :f AND g.movimento_id = :m AND g.annullato_il IS NULL
                """)
                .param("f", fileId)
                .param("m", movimentoId)
                .query(Giustificativo.Pagina.class)
                .optional();
    }

    /** Annulla un giustificativo valido di questo movimento; false se non c'è. */
    public boolean annulla(long movimentoId, long giustificativoId, long utenteId) {
        return jdbc.sql("""
                UPDATE giustificativi SET annullato_da = :utente, annullato_il = now()
                WHERE id = :g AND movimento_id = :m AND annullato_il IS NULL
                """)
                .param("utente", utenteId)
                .param("g", giustificativoId)
                .param("m", movimentoId)
                .update() == 1;
    }
}
