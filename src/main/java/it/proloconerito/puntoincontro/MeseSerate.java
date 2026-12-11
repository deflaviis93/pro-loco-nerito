package it.proloconerito.puntoincontro;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

import it.proloconerito.puntoincontro.SerateRepository.Serata;

/**
 * Le serate di un mese, dalla più recente, con i totali.
 *
 * @param precedente mese precedente navigabile, o null
 * @param successivo mese successivo navigabile, o null
 */
public record MeseSerate(YearMonth mese, List<Serata> serate, BigDecimal incasso, BigDecimal versato,
                         YearMonth precedente, YearMonth successivo) {

    /**
     * @param primo primo mese navigabile (quello di inizio del cassetto)
     * @param ultimo ultimo mese navigabile (quello corrente)
     */
    public static MeseSerate di(YearMonth mese, List<Serata> serate, YearMonth primo, YearMonth ultimo) {
        BigDecimal incasso = serate.stream().map(Serata::incasso).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal versato = serate.stream().map(Serata::versato).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new MeseSerate(mese, serate, incasso, versato,
                mese.isAfter(primo) ? mese.minusMonths(1) : null,
                mese.isBefore(ultimo) ? mese.plusMonths(1) : null);
    }

    public boolean vuoto() {
        return serate.isEmpty();
    }
}
