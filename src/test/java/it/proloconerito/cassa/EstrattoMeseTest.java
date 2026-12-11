package it.proloconerito.cassa;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import org.junit.jupiter.api.Test;

import it.proloconerito.cassa.MovimentiRepository.RigaMovimento;

/** Movimenti di un mese raggruppati per giorno, senza database. Importi inventati. */
class EstrattoMeseTest {

    private static final YearMonth DICEMBRE = YearMonth.of(2026, 12);

    private static RigaMovimento entrata(long id, int giorno, String importo) {
        return new RigaMovimento(id, DICEMBRE.atDay(giorno), new BigDecimal(importo), false, true,
                "Incasso bar", null, null, null, false, 0, false, false);
    }

    private static RigaMovimento uscita(long id, int giorno, String importo) {
        return new RigaMovimento(id, DICEMBRE.atDay(giorno), new BigDecimal(importo).negate(), false, false,
                "Altre uscite", "Bicchieri", null, null, false, 0, false, false);
    }

    private static RigaMovimento giroconto(long id, int giorno, String importo) {
        return new RigaMovimento(id, DICEMBRE.atDay(giorno), new BigDecimal(importo), true, false,
                null, null, "Cassa", null, false, 0, false, false);
    }

    @Test
    void raggruppaPerGiornoDalPiuRecenteConSaldoProgressivo() {
        var e = EstrattoMese.costruisci(DICEMBRE, new BigDecimal("50.00"), List.of(
                entrata(1, 4, "226.60"), giroconto(2, 4, "-195.00"),
                entrata(3, 5, "22.00")), YearMonth.of(2026, 11), DICEMBRE);

        assertThat(e.giorni()).extracting(EstrattoMese.Giorno::data)
                .containsExactly(LocalDate.of(2026, 12, 5), LocalDate.of(2026, 12, 4));
        var quattro = e.giorni().get(1);
        assertThat(quattro.entrate()).isEqualByComparingTo("226.60");
        assertThat(quattro.giroconti()).isEqualByComparingTo("-195.00");
        assertThat(quattro.saldoFine()).isEqualByComparingTo("81.60");
        // Nel giorno, dal movimento più recente
        assertThat(quattro.movimenti()).extracting(RigaMovimento::id).containsExactly(2L, 1L);

        assertThat(e.entrate()).isEqualByComparingTo("248.60");
        assertThat(e.uscite()).isEqualByComparingTo("0");
        assertThat(e.saldoFine()).isEqualByComparingTo("103.60");
        assertThat(e.precedente()).isEqualTo(YearMonth.of(2026, 11));
        assertThat(e.successivo()).isNull();
    }

    @Test
    void loStornoDiUnUscitaRiduceLeUscite() {
        var storno = new RigaMovimento(3, DICEMBRE.atDay(2), new BigDecimal("10.00"), false, false,
                "Altre uscite", "Bicchieri", null, null, true, 0, false, false);
        var e = EstrattoMese.costruisci(DICEMBRE, BigDecimal.ZERO,
                List.of(uscita(1, 1, "10.00"), uscita(2, 1, "5.00"), storno), DICEMBRE, DICEMBRE);

        assertThat(e.uscite()).isEqualByComparingTo("5.00");
        assertThat(e.saldoFine()).isEqualByComparingTo("-5.00");
        assertThat(e.precedente()).isNull();
    }

    @Test
    void ilGirocontoTraDueContiMostratiNonCambiaIlSaldo() {
        var interno = new RigaMovimento(2, DICEMBRE.atDay(3), new BigDecimal("100.00"), true, false,
                null, null, "Cassa → Banca", null, false, 0, false, true);
        var e = EstrattoMese.costruisci(DICEMBRE, new BigDecimal("500.00"),
                List.of(entrata(1, 2, "20.00"), interno), DICEMBRE, DICEMBRE);

        assertThat(e.saldoFine()).isEqualByComparingTo("520.00");
        assertThat(e.entrate()).isEqualByComparingTo("20.00");
        assertThat(e.uscite()).isEqualByComparingTo("0");
        assertThat(interno.titolo()).isEqualTo("Cassa → Banca");
    }

    @Test
    void titoliDeiMovimenti() {
        assertThat(giroconto(1, 1, "-10").titolo()).isEqualTo("Verso Cassa");
        assertThat(giroconto(1, 1, "10").titolo()).isEqualTo("Da Cassa");
        assertThat(uscita(1, 1, "10").titolo()).isEqualTo("Bicchieri");
        assertThat(uscita(1, 1, "10").sottotitolo()).isEqualTo("Altre uscite");
        assertThat(entrata(1, 1, "10").titolo()).isEqualTo("Incasso bar");
        assertThat(entrata(1, 1, "10").sottotitolo()).isNull();
    }
}
