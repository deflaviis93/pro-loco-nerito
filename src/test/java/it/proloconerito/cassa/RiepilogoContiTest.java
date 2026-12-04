package it.proloconerito.cassa;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Totale e quote della pagina dei conti, senza database. Importi inventati. */
class RiepilogoContiTest {

    private static Conto conto(String codice, String saldo, boolean attivo) {
        return new Conto(1, codice, codice, "CONTANTI", "P", BigDecimal.ZERO, LocalDate.of(2026, 1, 1),
                null, attivo, new BigDecimal(saldo), true);
    }

    @Test
    void totaleEQuoteDeiContiAttivi() {
        var punto = conto(Conto.PUNTO_INCONTRO, "100.00", true);
        var cassa = conto(Conto.CASSA, "300.00", true);
        var dismesso = conto(null, "50.00", false);
        var r = RiepilogoConti.di(List.of(punto, cassa, dismesso), 2);

        assertThat(r.totale()).isEqualByComparingTo("400.00");
        assertThat(r.completo()).isTrue();
        assertThat(r.dismessi()).containsExactly(dismesso);
        assertThat(r.quota(punto)).isEqualByComparingTo("25.0");
        assertThat(r.conBarra()).isTrue();
    }

    @Test
    void conUnSaldoNegativoNienteBarra() {
        var r = RiepilogoConti.di(List.of(conto(Conto.CASSA, "300.00", true), conto(Conto.BANCA, "-20.00", true)), 3);

        assertThat(r.conBarra()).isFalse();
        assertThat(r.completo()).isFalse();
    }

    @Test
    void ilColoreSegueIlConto() {
        assertThat(conto(Conto.PUNTO_INCONTRO, "0", true).serie()).isEqualTo(1);
        assertThat(conto(Conto.CASSA, "0", true).serie()).isEqualTo(2);
        assertThat(conto(Conto.BANCA, "0", true).serie()).isEqualTo(3);
        assertThat(conto(null, "0", false).serie()).isZero();
    }
}
