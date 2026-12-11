package it.proloconerito.cassa;

import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class CategorieRepository {

    /** Categoria dei soldi portati in cassa dal punto incontro (creata dalla migrazione V2). */
    public static final String INCASSO_BAR = "Incasso bar";

    private final JdbcClient jdbc;

    public CategorieRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Categorie attive selezionabili per un movimento. */
    public List<Categoria> selezionabili(TipoMovimento tipo) {
        if (tipo == TipoMovimento.GIROCONTO) {
            return List.of();
        }
        return jdbc.sql("""
                SELECT id, nome, tipo FROM categorie
                WHERE tipo = :tipo AND attiva
                ORDER BY nome
                """)
                .param("tipo", tipo == TipoMovimento.ENTRATA ? "ENTRATA" : "USCITA")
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
