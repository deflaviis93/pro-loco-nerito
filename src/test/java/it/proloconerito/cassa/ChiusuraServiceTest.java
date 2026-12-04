package it.proloconerito.cassa;

import static it.proloconerito.cassa.CassaDiProva.INIZIO;
import static it.proloconerito.cassa.CassaDiProva.dati;
import static it.proloconerito.cassa.CassaDiProva.spesa;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

import it.proloconerito.TestcontainersConfiguration;

/** Chiusura serale fino al database (con i suoi trigger di controllo). Importi inventati. */
@SpringBootTest
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, CassaDiProva.class})
class ChiusuraServiceTest {

    @Autowired
    ChiusuraService servizio;

    @Autowired
    ChiusureRepository chiusure;

    @Autowired
    CategorieRepository categorie;

    @Autowired
    CassaDiProva prova;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    ContiRepository contiRepository;

    @Test
    void serataConSpesaVersamentoESerataSuccessivaLasciandoTutto() {
        var conti = prova.nuovaCoppia("50.00");
        long utente = prova.idAmministratore();
        long bevande = categorie.idPerNome(CategorieRepository.SPESA_PREDEFINITA);

        long prima = servizio.conferma(conti.puntoIncontro(),
                dati(INIZIO.plusDays(1), "235.00", "41.60", null, List.of(spesa("Ghiaccio", "6.00", bevande))),
                utente);

        assertThat(prova.saldo(conti.puntoIncontro())).isEqualByComparingTo("81.60");
        assertThat(prova.saldo(conti.tesoriere())).isEqualByComparingTo("195.00");
        var chiusura = chiusure.trova(prima).orElseThrow();
        assertThat(chiusura.incasso()).isEqualByComparingTo("232.60");
        assertThat(chiusura.versato()).isEqualByComparingTo("195.00");
        assertThat(chiusure.movimenti(prima))
                .extracting(m -> m.importo().toPlainString())
                .containsExactly("6.00", "232.60", "195.00");

        // La sera dopo: incasso di 22 €, tutto resta nel cassetto
        long seconda = servizio.conferma(conti.puntoIncontro(),
                dati(INIZIO.plusDays(2), "60.00", "43.60", "0", List.of()), utente);

        assertThat(chiusure.trova(seconda).orElseThrow().saldoInizio()).isEqualByComparingTo("81.60");
        assertThat(chiusure.movimenti(seconda)).hasSize(1);
        assertThat(prova.saldo(conti.puntoIncontro())).isEqualByComparingTo("103.60");
        assertThat(prova.saldo(conti.tesoriere())).isEqualByComparingTo("195.00");
    }

    @Test
    void lAmmancoVieneRegistratoComeDifferenzaDiCassa() {
        var conti = prova.nuovaCoppia("103.60");

        long id = servizio.conferma(conti.puntoIncontro(),
                dati(INIZIO.plusDays(1), "60.00", "35.00", "0", List.of()), prova.idAmministratore());

        var chiusura = chiusure.trova(id).orElseThrow();
        assertThat(chiusura.incasso()).isEqualByComparingTo("0");
        assertThat(chiusura.differenza()).isEqualByComparingTo("8.60");
        assertThat(chiusure.movimenti(id)).singleElement()
                .satisfies(m -> assertThat(m.categoria()).isEqualTo(CategorieRepository.DIFFERENZE_DI_CASSA));
        assertThat(prova.saldo(conti.puntoIncontro())).isEqualByComparingTo("95.00");
    }

    @Test
    void unaSecondaConfermaDegliStessiDatiNonCreaUnaNuovaChiusura() {
        var conti = prova.nuovaCoppia("50.00");
        var dati = dati(INIZIO.plusDays(1), "100.00", "5.00", null, List.of());

        long prima = servizio.conferma(conti.puntoIncontro(), dati, prova.idAmministratore());
        long seconda = servizio.conferma(conti.puntoIncontro(), dati, prova.idAmministratore());

        assertThat(seconda).isEqualTo(prima);
        long numero = jdbc.sql("SELECT count(*) FROM chiusure_cassa WHERE conto_id = :c")
                .param("c", conti.puntoIncontro()).query(Long.class).single();
        assertThat(numero).isEqualTo(1);
    }

    @Test
    void nonSiChiudeDueVolteLaStessaSerataNePrimaDellUltimaChiusura() {
        var conti = prova.nuovaCoppia("50.00");
        long utente = prova.idAmministratore();
        servizio.conferma(conti.puntoIncontro(), dati(INIZIO.plusDays(5), "50.00", "0", null, List.of()), utente);

        assertThatThrownBy(() -> servizio.conferma(conti.puntoIncontro(),
                dati(INIZIO.plusDays(5), "50.00", "0", null, List.of()), utente))
                .isInstanceOf(ChiusuraNonValida.class)
                .hasMessageContaining("già stata chiusa");
        assertThatThrownBy(() -> servizio.conferma(conti.puntoIncontro(),
                dati(INIZIO.plusDays(4), "50.00", "0", null, List.of()), utente))
                .isInstanceOf(ChiusuraNonValida.class);
    }

    @Test
    void nonSiVersaPiuDiQuantoCeInCassa() {
        var conti = prova.nuovaCoppia("0");

        assertThatThrownBy(() -> servizio.conferma(conti.puntoIncontro(),
                dati(INIZIO.plusDays(1), "20.00", "1.00", "21.01", List.of()), prova.idAmministratore()))
                .isInstanceOf(ChiusuraNonValida.class)
                .hasMessageContaining("Non si può versare");
        assertThat(prova.saldo(conti.puntoIncontro())).isEqualByComparingTo("0");
    }

    @Test
    void nienteDateNelFuturoNePrimaDelSaldoIniziale() {
        var conti = prova.nuovaCoppia("0");
        var conto = contiRepository.trova(conti.puntoIncontro()).orElseThrow();

        assertThat(servizio.controlla(conto, dati(LocalDate.now().plusDays(2), "0", "0", null, List.of())))
                .anyMatch(p -> p.contains("futuro"));
        assertThat(servizio.controlla(conto, dati(INIZIO.minusDays(1), "0", "0", null, List.of())))
                .anyMatch(p -> p.contains("saldo iniziale"));
    }
}
