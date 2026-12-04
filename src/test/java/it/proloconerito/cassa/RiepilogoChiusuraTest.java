package it.proloconerito.cassa;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

/** I conti della chiusura serale, senza database. Importi inventati. */
class RiepilogoChiusuraTest {

    private static BigDecimal e(String importo) {
        return new BigDecimal(importo);
    }

    @Test
    void serataNormaleConSpesaEVersamentoProposto() {
        var r = RiepilogoChiusura.calcola(e("50.00"), e("40.00"), e("235.00"), e("41.60"), e("6.00"), null);

        assertThat(r.contato()).isEqualByComparingTo("276.60");
        assertThat(r.incasso()).isEqualByComparingTo("232.60");
        assertThat(r.differenza()).isEqualByComparingTo("0");
        assertThat(r.versatoProposto()).isEqualByComparingTo("195.00");
        assertThat(r.versato()).isEqualByComparingTo("195.00");
        assertThat(r.rimaneInCassa()).isEqualByComparingTo("81.60");
        assertThat(r.ammanco()).isFalse();
        assertThat(r.versamentoValido()).isTrue();
    }

    @Test
    void lasciandoTuttoInCassaNonSiVersaNulla() {
        var r = RiepilogoChiusura.calcola(e("91.60"), e("40.00"), e("60.00"), e("43.60"), e("0"), e("0"));

        assertThat(r.incasso()).isEqualByComparingTo("12.00");
        assertThat(r.versatoProposto()).isEqualByComparingTo("20.00");
        assertThat(r.versato()).isEqualByComparingTo("0");
        assertThat(r.rimaneInCassa()).isEqualByComparingTo("103.60");
    }

    @Test
    void seMancanoSoldiLIncassoEZeroELaDifferenzaEUnAmmanco() {
        var r = RiepilogoChiusura.calcola(e("103.60"), e("40.00"), e("60.00"), e("35.00"), e("0"), null);

        assertThat(r.incasso()).isEqualByComparingTo("0");
        assertThat(r.differenza()).isEqualByComparingTo("8.60");
        assertThat(r.ammanco()).isTrue();
        assertThat(r.rimaneInCassa()).isEqualByComparingTo("75.00");
    }

    @Test
    void conBanconoteSottoIlFondoLaPropostaEZero() {
        var r = RiepilogoChiusura.calcola(e("30.00"), e("40.00"), e("40.00"), e("5.00"), e("0"), null);

        assertThat(r.versatoProposto()).isEqualByComparingTo("0");
        assertThat(r.rimaneInCassa()).isEqualByComparingTo("45.00");
    }

    @Test
    void nonSiPuoVersarePiuDelContato() {
        var r = RiepilogoChiusura.calcola(e("0"), e("40.00"), e("100.00"), e("5.00"), e("0"), e("105.01"));

        assertThat(r.versamentoValido()).isFalse();
    }
}
