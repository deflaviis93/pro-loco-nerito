package it.proloconerito.cassa;

import static it.proloconerito.cassa.CassaDiProva.INIZIO;
import static it.proloconerito.cassa.CassaDiProva.movimento;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import it.proloconerito.TestcontainersConfiguration;

/** Movimenti fino al database (con i suoi trigger di controllo). Importi inventati. */
@SpringBootTest
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, CassaDiProva.class})
class RegistrazioniTest {

    @Autowired
    MovimentiService movimenti;

    @Autowired
    CategorieRepository categorie;

    @Autowired
    CassaDiProva prova;

    private long bevande() {
        return categorie.idObbligatorio("Acquisto bevande e snack");
    }

    @Test
    void entrateSpeseEGiroconti() {
        var conti = prova.nuovaCoppia("0");
        Conto cassa = prova.conto(conti.cassa());
        long utente = prova.idAmministratore();

        movimenti.registra(cassa, TipoMovimento.ENTRATA, movimento(INIZIO.plusDays(1), "100.00",
                categorie.idObbligatorio("Erogazioni liberali"), null, null), utente);
        movimenti.registra(cassa, TipoMovimento.SPESA, movimento(INIZIO.plusDays(1), "30.00",
                bevande(), null, "Rifornimento bar"), utente);
        movimenti.registra(cassa, TipoMovimento.GIROCONTO, movimento(INIZIO.plusDays(2), "20.00",
                null, conti.altro(), null), utente);

        assertThat(prova.saldo(conti.cassa())).isEqualByComparingTo("50.00");
        assertThat(prova.saldo(conti.altro())).isEqualByComparingTo("20.00");
    }

    @Test
    void unaSecondaConfermaDelloStessoMovimentoNonRegistraNulla() {
        var conti = prova.nuovaCoppia("50.00");
        var form = movimento(INIZIO.plusDays(1), "10.00", null, conti.altro(), null);

        movimenti.registra(prova.conto(conti.cassa()), TipoMovimento.GIROCONTO, form, prova.idAmministratore());
        movimenti.registra(prova.conto(conti.cassa()), TipoMovimento.GIROCONTO, form, prova.idAmministratore());

        assertThat(prova.saldo(conti.cassa())).isEqualByComparingTo("40.00");
    }

    @Test
    void categoriaDelTipoSbagliatoOContoDiDestinazioneSbagliatoVengonoRifiutati() {
        var conti = prova.nuovaCoppia("50.00");
        Conto cassa = prova.conto(conti.cassa());
        long incassoBar = categorie.idObbligatorio(CategorieRepository.INCASSO_BAR);

        assertThat(movimenti.controlla(cassa, TipoMovimento.SPESA,
                movimento(INIZIO.plusDays(1), "5.00", incassoBar, null, null)))
                .anyMatch(p -> p.contains("categoria"));
        assertThat(movimenti.controlla(cassa, TipoMovimento.GIROCONTO,
                movimento(INIZIO.plusDays(1), "5.00", null, cassa.id(), null)))
                .anyMatch(p -> p.contains("conto dove vanno"));
    }

    @Test
    void ilFondoCassaDelPuntoIncontroEUnaSpesaDellaCassa() {
        var conti = prova.nuovaCoppia("100.00");
        long fondo = categorie.idObbligatorio("Fondo cassa punto incontro");

        movimenti.registra(prova.conto(conti.cassa()), TipoMovimento.SPESA,
                movimento(INIZIO.plusDays(1), "40.00", fondo, null, null), prova.idAmministratore());

        assertThat(prova.saldo(conti.cassa())).isEqualByComparingTo("60.00");
    }

    @Test
    void nienteDateNelFuturoNePrimaDelSaldoIniziale() {
        var conti = prova.nuovaCoppia("0");
        Conto cassa = prova.conto(conti.cassa());

        assertThat(movimenti.controlla(cassa, TipoMovimento.GIROCONTO,
                movimento(LocalDate.now().plusDays(2), "1.00", null, conti.altro(), null)))
                .anyMatch(p -> p.contains("futuro"));
        assertThat(movimenti.controlla(cassa, TipoMovimento.GIROCONTO,
                movimento(INIZIO.minusDays(1), "1.00", null, conti.altro(), null)))
                .anyMatch(p -> p.contains("saldo iniziale"));
    }
}
