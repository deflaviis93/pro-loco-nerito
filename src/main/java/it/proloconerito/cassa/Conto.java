package it.proloconerito.cassa;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Un conto con il suo saldo attuale (dalla funzione fn_saldo_conto del database). */
public record Conto(
        long id,
        String nome,
        String tipo,
        BigDecimal saldoIniziale,
        LocalDate dataSaldoIniziale,
        BigDecimal fondoCassa,
        Long contoVersamentoId,
        boolean attivo,
        BigDecimal saldo,
        boolean haRegistrazioni) {

    /** Si chiude a fine serata (punto incontro, cassa di uno stand...). */
    public boolean conChiusura() {
        return fondoCassa != null;
    }
}
