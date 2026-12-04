package it.proloconerito.cassa;

import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class CategorieRepository {

    /** Categorie usate dal conteggio di chiusura (create dalla migrazione V2). */
    public static final String INCASSO_BAR = "Incasso bar";
    public static final String DIFFERENZE_DI_CASSA = "Differenze di cassa";

    private final JdbcClient jdbc;

    public CategorieRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Categorie attive selezionabili per un movimento. Gli ammanchi ("Differenze di cassa")
     * li registra solo il conteggio di chiusura.
     */
    public List<Categoria> selezionabili(TipoMovimento tipo) {
        if (tipo == TipoMovimento.GIROCONTO) {
            return List.of();
        }
        return jdbc.sql("""
                SELECT id, nome, tipo FROM categorie
                WHERE tipo = :tipo AND attiva AND nome <> :differenze
                ORDER BY nome
                """)
                .param("tipo", tipo == TipoMovimento.ENTRATA ? "ENTRATA" : "USCITA")
                .param("differenze", DIFFERENZE_DI_CASSA)
                .query(Categoria.class).list();
    }

    public Optional<Long> idPerNome(String nome) {
        return jdbc.sql("SELECT id FROM categorie WHERE nome = :nome")
                .param("nome", nome)
                .query(Long.class)
                .optional();
    }

    public long idObbligatorio(String nome) {
        return idPerNome(nome).orElseThrow(() -> new IllegalStateException("Manca la categoria \"" + nome + "\""));
    }
}
