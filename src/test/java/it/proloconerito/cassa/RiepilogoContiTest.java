package it.proloconerito.cassa;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Totale e quote della pagina dei conti, senza database. Importi inventati. */
class RiepilogoContiTest {

    private static Conto conto(String codice, String saldo) {
        return new Conto(1, codice, codice, "CONTANTI", "P", BigDecimal.ZERO, LocalDate.of(2026, 1, 1),
                new BigDecimal(saldo), true);
    }

    @Test
    void totaleEQuoteDeiConti() {
        var banca = conto(Conto.BANCA, "100.00");
        var cassa = conto(Conto.CASSA, "300.00");
        var r = RiepilogoConti.di(List.of(banca, cassa), 2);

        assertThat(r.totale()).isEqualByComparingTo("400.00");
        assertThat(r.completo()).isTrue();
        assertThat(r.quota(banca)).isEqualByComparingTo("25.0");
        assertThat(r.conBarra()).isTrue();
    }

    @Test
    void conUnSaldoNegativoNienteBarra() {
        var r = RiepilogoConti.di(List.of(conto(Conto.CASSA, "300.00"), conto(Conto.BANCA, "-20.00")), 3);

        assertThat(r.conBarra()).isFalse();
        assertThat(r.completo()).isFalse();
    }

    @Test
    void ilColoreSegueIlConto() {
        assertThat(conto(Conto.CASSA, "0").serie()).isEqualTo(2);
        assertThat(conto(Conto.BANCA, "0").serie()).isEqualTo(3);
        assertThat(conto(null, "0").serie()).isZero();
    }
}
