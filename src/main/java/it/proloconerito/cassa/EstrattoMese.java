package it.proloconerito.cassa;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import it.proloconerito.cassa.MovimentiRepository.RigaMovimento;

/**
 * I movimenti di un conto in un mese, raggruppati per giorno, con i totali.
 * Entrate e uscite sono quelle con categoria (gli storni, negativi, le riducono);
 * i giroconti spostano soldi tra conti e non sono né entrate né uscite.
 *
 * @param giorni dal più recente; in ogni giorno i movimenti dal più recente
 * @param precedente mese precedente navigabile, o null
 * @param successivo mese successivo navigabile, o null
 */
public record EstrattoMese(
        YearMonth mese,
        BigDecimal saldoInizio,
        BigDecimal saldoFine,
        BigDecimal entrate,
        BigDecimal uscite,
        List<Giorno> giorni,
        YearMonth precedente,
        YearMonth successivo) {

    /**
     * Una giornata (per il punto incontro, una serata).
     * {@code entrate} e {@code uscite} positive; {@code giroconti} con segno (negativo se escono).
     */
    public record Giorno(LocalDate data, List<RigaMovimento> movimenti, BigDecimal entrate,
                         BigDecimal uscite, BigDecimal giroconti, BigDecimal saldoFine) {

        /** Entrate meno uscite: per il punto incontro l'incasso (negativo se ammanco). */
        public BigDecimal risultato() {
            return entrate.subtract(uscite);
        }
    }

    /**
     * @param movimenti del mese, in ordine di data e registrazione
     * @param primo primo mese navigabile (quello del saldo iniziale)
     * @param ultimo ultimo mese navigabile (quello corrente)
     */
    public static EstrattoMese costruisci(YearMonth mese, BigDecimal saldoInizio, List<RigaMovimento> movimenti,
                                          YearMonth primo, YearMonth ultimo) {
        List<Giorno> giorni = perGiorno(saldoInizio, movimenti);
        BigDecimal entrate = giorni.stream().map(Giorno::entrate).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal uscite = giorni.stream().map(Giorno::uscite).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal saldoFine = giorni.isEmpty() ? saldoInizio : giorni.getFirst().saldoFine();
        return new EstrattoMese(mese, saldoInizio, saldoFine, entrate, uscite, giorni,
                mese.isAfter(primo) ? mese.minusMonths(1) : null,
                mese.isBefore(ultimo) ? mese.plusMonths(1) : null);
    }

    /**
     * Raggruppa per giorno, dal più recente, con il saldo progressivo a fine giornata.
     *
     * @param movimenti in ordine di data e registrazione
     */
    public static List<Giorno> perGiorno(BigDecimal saldoInizio, List<RigaMovimento> movimenti) {
        Map<LocalDate, List<RigaMovimento>> perData = new LinkedHashMap<>();
        for (RigaMovimento m : movimenti) {
            perData.computeIfAbsent(m.data(), d -> new ArrayList<>()).add(m);
        }
        List<Giorno> giorni = new ArrayList<>();
        BigDecimal saldo = saldoInizio;
        for (var giorno : perData.entrySet()) {
            BigDecimal entrate = BigDecimal.ZERO;
            BigDecimal uscite = BigDecimal.ZERO;
            BigDecimal giroconti = BigDecimal.ZERO;
            for (RigaMovimento m : giorno.getValue()) {
                if (m.giroconto()) {
                    giroconti = giroconti.add(m.importo());
                } else if (m.entrata()) {
                    entrate = entrate.add(m.importo());
                } else {
                    uscite = uscite.subtract(m.importo());
                }
                saldo = saldo.add(m.importo());
            }
            giorni.add(new Giorno(giorno.getKey(), giorno.getValue().reversed(), entrate, uscite, giroconti, saldo));
        }
        return giorni.reversed();
    }

    public boolean vuoto() {
        return giorni.isEmpty();
    }
}
