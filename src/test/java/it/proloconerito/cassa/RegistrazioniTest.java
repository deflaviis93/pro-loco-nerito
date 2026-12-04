package it.proloconerito.cassa;

import static it.proloconerito.cassa.CassaDiProva.INIZIO;
import static it.proloconerito.cassa.CassaDiProva.conteggio;
import static it.proloconerito.cassa.CassaDiProva.movimento;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

import it.proloconerito.TestcontainersConfiguration;

/** Movimenti e conteggi di chiusura fino al database (con i suoi trigger di controllo). Importi inventati. */
@SpringBootTest
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, CassaDiProva.class})
class RegistrazioniTest {

    @Autowired
    MovimentiService movimenti;

    @Autowired
    ConteggioService conteggi;

    @Autowired
    CategorieRepository categorie;

    @Autowired
    CassaDiProva prova;

    @Autowired
    JdbcClient jdbc;

    private long bevande() {
        return categorie.idObbligatorio("Acquisto bevande e snack");
    }

    @Test
    void serataCompletaConteggioEVersamento() {
        var conti = prova.nuovaCoppia("50.00");
        long utente = prova.idAmministratore();
        LocalDate serata = INIZIO.plusDays(1);

        // Conteggio: l'incasso (netto) è quello che c'è in più rispetto al saldo registrato
        var c = conteggi.registra(conti.puntoIncontro(), conteggio(serata, "235.00", "41.60"), utente);
        assertThat(c.incasso()).isEqualByComparingTo("226.60");
        assertThat(c.versamentoProposto()).isEqualByComparingTo("195.00");
        assertThat(prova.saldo(conti.puntoIncontro())).isEqualByComparingTo("276.60");

        // Versamento in cassa delle banconote oltre il fondo
        movimenti.registra(prova.conto(conti.puntoIncontro()), TipoMovimento.GIROCONTO,
                movimento(serata, "195.00", null, conti.cassa(), null), utente);
        assertThat(prova.saldo(conti.puntoIncontro())).isEqualByComparingTo("81.60");
        assertThat(prova.saldo(conti.cassa())).isEqualByComparingTo("195.00");

        // La sera dopo: 22 € di incasso, sul saldo lasciato nel cassetto
        var seconda = conteggi.registra(conti.puntoIncontro(), conteggio(serata.plusDays(1), "60.00", "43.60"), utente);
        assertThat(seconda.saldoRegistrato()).isEqualByComparingTo("81.60");
        assertThat(seconda.incasso()).isEqualByComparingTo("22.00");
    }

    @Test
    void lAmmancoVieneRegistratoComeDifferenzaDiCassa() {
        var conti = prova.nuovaCoppia("103.60");

        var c = conteggi.registra(conti.puntoIncontro(), conteggio(INIZIO.plusDays(1), "60.00", "35.00"),
                prova.idAmministratore());

        assertThat(c.differenza()).isEqualByComparingTo("8.60");
        String categoria = jdbc.sql("""
                SELECT cat.nome FROM movimenti m JOIN categorie cat ON cat.id = m.categoria_id
                WHERE m.conto_da = :c
                """).param("c", conti.puntoIncontro()).query(String.class).single();
        assertThat(categoria).isEqualTo(CategorieRepository.DIFFERENZE_DI_CASSA);
        assertThat(prova.saldo(conti.puntoIncontro())).isEqualByComparingTo("95.00");
    }

    @Test
    void unaSecondaConfermaDelloStessoConteggioNonRegistraNulla() {
        var conti = prova.nuovaCoppia("50.00");
        var dati = conteggio(INIZIO.plusDays(1), "100.00", "5.00");

        conteggi.registra(conti.puntoIncontro(), dati, prova.idAmministratore());
        conteggi.registra(conti.puntoIncontro(), dati, prova.idAmministratore());

        long numero = jdbc.sql("SELECT count(*) FROM chiusure_cassa WHERE conto_id = :c")
                .param("c", conti.puntoIncontro()).query(Long.class).single();
        assertThat(numero).isEqualTo(1);
        assertThat(prova.saldo(conti.puntoIncontro())).isEqualByComparingTo("105.00");
    }

    @Test
    void unaSecondaConfermaDelloStessoMovimentoNonRegistraNulla() {
        var conti = prova.nuovaCoppia("50.00");
        var form = movimento(INIZIO.plusDays(1), "10.00", null, conti.cassa(), null);

        movimenti.registra(prova.conto(conti.puntoIncontro()), TipoMovimento.GIROCONTO, form, prova.idAmministratore());
        movimenti.registra(prova.conto(conti.puntoIncontro()), TipoMovimento.GIROCONTO, form, prova.idAmministratore());

        assertThat(prova.saldo(conti.puntoIncontro())).isEqualByComparingTo("40.00");
    }

    @Test
    void nelPuntoIncontroNonSiRegistranoNeEntrateNeSpese() {
        var conti = prova.nuovaCoppia("50.00");
        Conto bar = prova.conto(conti.puntoIncontro());

        assertThatThrownBy(() -> movimenti.registra(bar, TipoMovimento.SPESA,
                movimento(INIZIO.plusDays(1), "6.00", bevande(), null, "Ghiaccio"), prova.idAmministratore()))
                .isInstanceOf(RegistrazioneNonValida.class);
        assertThat(prova.saldo(conti.puntoIncontro())).isEqualByComparingTo("50.00");
    }

    @Test
    void sugliAltriContiEntrateESpeseSi() {
        var conti = prova.nuovaCoppia("0");
        Conto cassa = prova.conto(conti.cassa());
        long utente = prova.idAmministratore();

        movimenti.registra(cassa, TipoMovimento.ENTRATA, movimento(INIZIO.plusDays(1), "100.00",
                categorie.idObbligatorio("Erogazioni liberali"), null, null), utente);
        movimenti.registra(cassa, TipoMovimento.SPESA, movimento(INIZIO.plusDays(1), "30.00",
                bevande(), null, "Rifornimento bar"), utente);

        assertThat(prova.saldo(conti.cassa())).isEqualByComparingTo("70.00");
    }

    @Test
    void nonSiContaDueVolteLaStessaSerataNePrimaDellUltimoConteggio() {
        var conti = prova.nuovaCoppia("50.00");
        long utente = prova.idAmministratore();
        conteggi.registra(conti.puntoIncontro(), conteggio(INIZIO.plusDays(5), "50.00", "0"), utente);

        assertThatThrownBy(() -> conteggi.registra(conti.puntoIncontro(),
                conteggio(INIZIO.plusDays(5), "50.00", "0"), utente))
                .isInstanceOf(RegistrazioneNonValida.class)
                .hasMessageContaining("già stata contata");
        assertThatThrownBy(() -> conteggi.registra(conti.puntoIncontro(),
                conteggio(INIZIO.plusDays(4), "50.00", "0"), utente))
                .isInstanceOf(RegistrazioneNonValida.class);
    }

    @Test
    void banconoteCheNonSonoMultipliDi5VengonoRifiutate() {
        var conti = prova.nuovaCoppia("0");

        assertThatThrownBy(() -> conteggi.registra(conti.puntoIncontro(), conteggio(INIZIO.plusDays(1), "12.00", "0"),
                prova.idAmministratore()))
                .isInstanceOf(RegistrazioneNonValida.class)
                .hasMessageContaining("multiplo di 5");
    }

    @Test
    void ilConteggioSoloSuiContiConFondoCassa() {
        var conti = prova.nuovaCoppia("0");

        assertThatThrownBy(() -> conteggi.registra(conti.cassa(), conteggio(INIZIO.plusDays(1), "10.00", "0"),
                prova.idAmministratore()))
                .isInstanceOf(RegistrazioneNonValida.class);
    }

    @Test
    void categoriaDelTipoSbagliatoODestinazioneMancanteVengonoRifiutate() {
        var conti = prova.nuovaCoppia("50.00");
        Conto bar = prova.conto(conti.puntoIncontro());
        long incassoBar = categorie.idObbligatorio(CategorieRepository.INCASSO_BAR);

        assertThat(movimenti.controlla(prova.conto(conti.cassa()), TipoMovimento.SPESA,
                movimento(INIZIO.plusDays(1), "5.00", incassoBar, null, null)))
                .anyMatch(p -> p.contains("categoria"));
        assertThat(movimenti.controlla(bar, TipoMovimento.GIROCONTO,
                movimento(INIZIO.plusDays(1), "5.00", null, bar.id(), null)))
                .anyMatch(p -> p.contains("conto dove vanno"));
    }

    @Test
    void nienteDateNelFuturoNePrimaDelSaldoIniziale() {
        var conti = prova.nuovaCoppia("0");
        Conto bar = prova.conto(conti.puntoIncontro());

        assertThat(conteggi.controlla(bar, conteggio(LocalDate.now().plusDays(2), "0", "0")))
                .anyMatch(p -> p.contains("futuro"));
        assertThat(movimenti.controlla(bar, TipoMovimento.GIROCONTO,
                movimento(INIZIO.minusDays(1), "1.00", null, conti.cassa(), null)))
                .anyMatch(p -> p.contains("saldo iniziale"));
    }
}
