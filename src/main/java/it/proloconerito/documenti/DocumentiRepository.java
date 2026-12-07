package it.proloconerito.documenti;

import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Documenti: si inseriscono, si modificano i dati descrittivi e si archiviano; mai cancellati. */
@Repository
public class DocumentiRepository {

    private static final String SELECT = """
            SELECT d.id, d.categoria, d.titolo, d.data_documento, d.descrizione, d.visibilita, d.archiviato,
                   d.chiave_file, d.nome_file, d.tipo_mime, d.dimensione, d.sha256,
                   btrim(u.nome || ' ' || u.cognome) AS caricato_da, d.caricato_il
            FROM documenti d
            JOIN utenti u ON u.id = d.caricato_da
            """;

    /**
     * Cosa mostrare nell'elenco.
     *
     * @param categoria  null = tutte
     * @param anno       null = tutti
     * @param archiviati anche gli archiviati
     * @param riservati  anche i riservati al direttivo
     */
    public record Filtro(CategoriaDocumento categoria, Integer anno, boolean archiviati, boolean riservati) {
    }

    /** I dati del file, già controllato e salvato nell'archivio. */
    public record FileCaricato(String chiave, String nome, String tipoMime, long dimensione, String sha256) {
    }

    private final JdbcClient jdbc;

    public DocumentiRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Documento> elenco(Filtro f) {
        return jdbc.sql(SELECT + """
                WHERE (CAST(:categoria AS text) IS NULL OR d.categoria = :categoria)
                  AND (CAST(:anno AS integer) IS NULL OR extract(year FROM d.data_documento) = :anno)
                  AND (:archiviati OR NOT d.archiviato)
                  AND (:riservati OR d.visibilita = 'SOCI')
                ORDER BY d.data_documento DESC, d.id DESC
                """)
                .param("categoria", f.categoria() == null ? null : f.categoria().name())
                .param("anno", f.anno())
                .param("archiviati", f.archiviati())
                .param("riservati", f.riservati())
                .query(Documento.class)
                .list();
    }

    /** Gli anni che hanno almeno un documento visibile, dal più recente. */
    public List<Integer> anni(boolean archiviati, boolean riservati) {
        return jdbc.sql("""
                SELECT DISTINCT CAST(extract(year FROM data_documento) AS integer) AS anno
                FROM documenti
                WHERE (:archiviati OR NOT archiviato) AND (:riservati OR visibilita = 'SOCI')
                ORDER BY anno DESC
                """)
                .param("archiviati", archiviati)
                .param("riservati", riservati)
                .query(Integer.class)
                .list();
    }

    public Optional<Documento> trova(long id) {
        return jdbc.sql(SELECT + "WHERE d.id = :id").param("id", id).query(Documento.class).optional();
    }

    public long inserisci(DocumentoForm f, FileCaricato file, long caricatoDa) {
        return jdbc.sql("""
                INSERT INTO documenti (categoria, titolo, data_documento, descrizione, visibilita,
                                       chiave_file, nome_file, tipo_mime, dimensione, sha256, caricato_da)
                VALUES (:categoria, :titolo, :data, :descrizione, :visibilita,
                        :chiave, :nome, :tipo, :dimensione, :sha256, :caricatoDa)
                RETURNING id
                """)
                .param("categoria", f.getCategoria().name())
                .param("titolo", f.getTitolo())
                .param("data", f.getDataDocumento())
                .param("descrizione", f.getDescrizione())
                .param("visibilita", f.getVisibilita().name())
                .param("chiave", file.chiave())
                .param("nome", file.nome())
                .param("tipo", file.tipoMime())
                .param("dimensione", file.dimensione())
                .param("sha256", file.sha256())
                .param("caricatoDa", caricatoDa)
                .query(Long.class)
                .single();
    }

    public void aggiorna(long id, DocumentoForm f) {
        jdbc.sql("""
                UPDATE documenti
                   SET categoria = :categoria, titolo = :titolo, data_documento = :data,
                       descrizione = :descrizione, visibilita = :visibilita
                 WHERE id = :id
                """)
                .param("categoria", f.getCategoria().name())
                .param("titolo", f.getTitolo())
                .param("data", f.getDataDocumento())
                .param("descrizione", f.getDescrizione())
                .param("visibilita", f.getVisibilita().name())
                .param("id", id)
                .update();
    }

    public void impostaArchiviato(long id, boolean archiviato) {
        jdbc.sql("UPDATE documenti SET archiviato = :archiviato WHERE id = :id")
                .param("archiviato", archiviato).param("id", id).update();
    }
}
