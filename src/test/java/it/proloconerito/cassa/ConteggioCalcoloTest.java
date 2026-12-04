package it.proloconerito.cassa;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

/** I numeri del conteggio di chiusura, senza database. Importi inventati. */
class ConteggioCalcoloTest {

    private static BigDecimal e(String importo) {
        return new BigDecimal(importo);
    }

    @Test
    void serataNormale() {
        // 50 di fondo, 6 di spesa già registrata: saldo 44
        var c = Conteggio.calcola(e("44.00"), e("40.00"), e("235.00"), e("41.60"));

        assertThat(c.contato()).isEqualByComparingTo("276.60");
        assertThat(c.incasso()).isEqualByComparingTo("232.60");
        assertThat(c.differenza()).isEqualByComparingTo("0");
        assertThat(c.ammanco()).isFalse();
        assertThat(c.versamentoProposto()).isEqualByComparingTo("195.00");
    }

    @Test
    void seMancanoSoldiLIncassoEZeroELaDifferenzaEUnAmmanco() {
        var c = Conteggio.calcola(e("103.60"), e("40.00"), e("60.00"), e("35.00"));

        assertThat(c.incasso()).isEqualByComparingTo("0");
        assertThat(c.differenza()).isEqualByComparingTo("8.60");
        assertThat(c.ammanco()).isTrue();
        assertThat(c.versamentoProposto()).isEqualByComparingTo("20.00");
    }

    @Test
    void conBanconoteSottoIlFondoNonSiProponeNessunVersamento() {
        var c = Conteggio.calcola(e("30.00"), e("40.00"), e("40.00"), e("5.00"));

        assertThat(c.incasso()).isEqualByComparingTo("15.00");
        assertThat(c.versamentoProposto()).isEqualByComparingTo("0");
    }
}
