package it.proloconerito.puntoincontro;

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
        var c = Conteggio.calcola(e("44.00"), e("235.00"), e("41.60"));

        assertThat(c.contato()).isEqualByComparingTo("276.60");
        assertThat(c.incasso()).isEqualByComparingTo("232.60");
        assertThat(c.ammanco()).isFalse();
        assertThat(c.resta(e("195.00"))).isEqualByComparingTo("81.60");
    }

    @Test
    void seMancanoSoldiLIncassoENegativo() {
        var c = Conteggio.calcola(e("103.60"), e("60.00"), e("35.00"));

        assertThat(c.incasso()).isEqualByComparingTo("-8.60");
        assertThat(c.ammanco()).isTrue();
    }

    @Test
    void siPortaViaDaZeroATuttoIlContato() {
        var c = Conteggio.calcola(e("0"), e("50.00"), e("7.50"));

        assertThat(c.versamentoValido(e("0"))).isTrue();
        assertThat(c.versamentoValido(e("57.50"))).isTrue();
        assertThat(c.versamentoValido(e("57.51"))).isFalse();
        assertThat(c.versamentoValido(e("-1"))).isFalse();
        assertThat(c.versamentoValido(null)).isFalse();
    }
}
