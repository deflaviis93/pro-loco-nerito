package it.proloconerito.puntoincontro;

import static it.proloconerito.puntoincontro.PuntoIncontroDiProva.INIZIO;
import static it.proloconerito.puntoincontro.PuntoIncontroDiProva.conteggio;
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
import it.proloconerito.cassa.CategorieRepository;
import it.proloconerito.cassa.RegistrazioneNonValida;

/** Conteggi di chiusura fino al database, con l'entrata nella cassa. Importi inventati. */
@SpringBootTest
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, PuntoIncontroDiProva.class})
class SerateTest {

    @Autowired
    PuntoIncontroService servizio;

    @Autowired
    PuntoIncontroDiProva prova;

    @Autowired
    JdbcClient jdbc;

    private long serate(long cassetto) {
        return jdbc.sql("SELECT count(*) FROM serate WHERE cassetto_id = :c").param("c", cassetto)
                .query(Long.class).single();
    }

    @Test
    void serataCompletaConIncassoInCassa() {
        long bar = prova.nuovoCassetto("50.00");
        long utente = prova.idAmministratore();
        LocalDate serata = INIZIO.plusDays(1);

        // Chi chiude sceglie quanto portare in cassa
        var esito = servizio.registra(bar, conteggio(serata, "235.00", "41.60", "195.00"), utente);
        assertThat(esito.incasso()).isEqualByComparingTo("226.60");
        assertThat(esito.versato()).isEqualByComparingTo("195.00");
        assertThat(esito.resta()).isEqualByComparingTo("81.60");
        assertThat(prova.cassetto(bar).contanti()).isEqualByComparingTo("81.60");

        // Nella cassa entra solo quello che si è portato via, come "Incasso bar"
        assertThat(prova.saldoVersamento(bar)).isEqualByComparingTo("195.00");
        String categoria = jdbc.sql("""
                SELECT cat.nome FROM serate s
                JOIN movimenti m ON m.id = s.movimento_id
                JOIN categorie cat ON cat.id = m.categoria_id
                WHERE s.cassetto_id = :c
                """).param("c", bar).query(String.class).single();
        assertThat(categoria).isEqualTo(CategorieRepository.INCASSO_BAR);

        // La sera dopo si parte da quello che era rimasto
        var seconda = servizio.registra(bar, conteggio(serata.plusDays(1), "60.00", "43.60", "20.00"), utente);
        assertThat(seconda.incasso()).isEqualByComparingTo("22.00");
        assertThat(prova.saldoVersamento(bar)).isEqualByComparingTo("215.00");
    }

    @Test
    void conMenoSoldiDelPrevistoLIncassoENegativo() {
        long bar = prova.nuovoCassetto("103.60");

        var esito = servizio.registra(bar, conteggio(INIZIO.plusDays(1), "60.00", "35.00", "20.00"), prova.idAmministratore());

        assertThat(esito.incasso()).isEqualByComparingTo("-8.60");
        assertThat(esito.versato()).isEqualByComparingTo("20.00");
        assertThat(prova.cassetto(bar).contanti()).isEqualByComparingTo("75.00");
    }

    @Test
    void quantoPortareInCassaSiSceglie() {
        long bar = prova.nuovoCassetto("0");
        long utente = prova.idAmministratore();

        // Anche gli spicci, quando sono troppi
        servizio.registra(bar, conteggio(INIZIO.plusDays(1), "100.00", "30.00", "80.00"), utente);
        assertThat(prova.saldoVersamento(bar)).isEqualByComparingTo("80.00");
        assertThat(prova.cassetto(bar).contanti()).isEqualByComparingTo("50.00");

        // Niente: nessun movimento
        servizio.registra(bar, conteggio(INIZIO.plusDays(2), "60.00", "30.00", "0"), utente);
        assertThat(prova.saldoVersamento(bar)).isEqualByComparingTo("80.00");
        assertThat(prova.cassetto(bar).contanti()).isEqualByComparingTo("90.00");

        // Senza sceglierlo non si registra
        assertThatThrownBy(() -> servizio.registra(bar, conteggio(INIZIO.plusDays(3), "60.00", "0"), utente))
                .isInstanceOf(RegistrazioneNonValida.class)
                .hasMessageContaining("quanto porti in cassa");

        // Più del contato no
        assertThatThrownBy(() -> servizio.registra(bar, conteggio(INIZIO.plusDays(3), "60.00", "0", "60.01"), utente))
                .isInstanceOf(RegistrazioneNonValida.class)
                .hasMessageContaining("tutto il contato");
    }

    @Test
    void unaSecondaConfermaDelloStessoConteggioNonRegistraNulla() {
        long bar = prova.nuovoCassetto("50.00");
        var dati = conteggio(INIZIO.plusDays(1), "100.00", "5.00", "60.00");

        servizio.registra(bar, dati, prova.idAmministratore());
        servizio.registra(bar, dati, prova.idAmministratore());

        assertThat(serate(bar)).isEqualTo(1);
        assertThat(prova.saldoVersamento(bar)).isEqualByComparingTo("60.00");
    }

    @Test
    void nonSiContaDueVolteLaStessaSerataNePrimaDellUltimoConteggio() {
        long bar = prova.nuovoCassetto("50.00");
        long utente = prova.idAmministratore();
        servizio.registra(bar, conteggio(INIZIO.plusDays(5), "50.00", "0", "0"), utente);

        assertThatThrownBy(() -> servizio.registra(bar, conteggio(INIZIO.plusDays(5), "50.00", "0", "0"), utente))
                .isInstanceOf(RegistrazioneNonValida.class)
                .hasMessageContaining("già stata contata");
        assertThatThrownBy(() -> servizio.registra(bar, conteggio(INIZIO.plusDays(4), "50.00", "0", "0"), utente))
                .isInstanceOf(RegistrazioneNonValida.class);
    }

    @Test
    void banconoteCheNonSonoMultipliDi5VengonoRifiutate() {
        long bar = prova.nuovoCassetto("0");

        assertThatThrownBy(() -> servizio.registra(bar, conteggio(INIZIO.plusDays(1), "12.00", "0"),
                prova.idAmministratore()))
                .isInstanceOf(RegistrazioneNonValida.class)
                .hasMessageContaining("multiplo di 5");
    }

    @Test
    void nienteDateNelFuturoNePrimaDellInizio() {
        Cassetto bar = prova.cassetto(prova.nuovoCassetto("0"));

        assertThat(servizio.controlla(bar, conteggio(LocalDate.now().plusDays(2), "0", "0")))
                .anyMatch(p -> p.contains("futuro"));
        assertThat(servizio.controlla(bar, conteggio(INIZIO.minusDays(1), "0", "0")))
                .anyMatch(p -> p.contains("anteriore"));
    }

    @Test
    void nonSiVersaPrimaDelSaldoInizialeDellaCassa() {
        Cassetto bar = prova.cassetto(prova.nuovoCassetto("0", INIZIO.plusDays(10)));

        assertThat(servizio.controlla(bar, conteggio(INIZIO.plusDays(1), "100.00", "0", "60.00")))
                .anyMatch(p -> p.contains("saldo iniziale"));
        // Senza versamento la serata si conta lo stesso
        assertThat(servizio.controlla(bar, conteggio(INIZIO.plusDays(1), "100.00", "0", "0"))).isEmpty();
    }
}
