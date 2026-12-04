package it.proloconerito.cassa;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class CategorieRepository {

    /** Categorie usate dalla chiusura serale (create dalla migrazione V2). */
    public static final String INCASSO_BAR = "Incasso bar";
    public static final String DIFFERENZE_DI_CASSA = "Differenze di cassa";
    public static final String SPESA_PREDEFINITA = "Acquisto bevande e snack";

    private final JdbcClient jdbc;

    public CategorieRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Categorie di uscita selezionabili per una spesa (esclusa quella degli ammanchi). */
    public List<Categoria> usciteSelezionabili() {
        return jdbc.sql("""
                SELECT id, nome, tipo FROM categorie
                WHERE tipo = 'USCITA' AND attiva AND nome <> :differenze
                ORDER BY nome
                """)
                .param("differenze", DIFFERENZE_DI_CASSA)
                .query(Categoria.class).list();
    }

    public long idPerNome(String nome) {
        return jdbc.sql("SELECT id FROM categorie WHERE nome = :nome")
                .param("nome", nome)
                .query(Long.class)
                .optional()
                .orElseThrow(() -> new IllegalStateException("Manca la categoria \"" + nome + "\""));
    }
}
