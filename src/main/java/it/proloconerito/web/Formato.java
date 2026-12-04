package it.proloconerito.web;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import org.springframework.stereotype.Component;

/**
 * Formattazione per i template: {@code ${@formato.euro(importo)}}.
 * Gli importi con segno usano il vero segno meno (−), come da linee guida dell'interfaccia.
 */
@Component("formato")
public class Formato {

    private static final Locale ITALIA = Locale.ITALY;
    private static final DateTimeFormatter DATA_ESTESA = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", ITALIA);
    private static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy", ITALIA);
    private static final DateTimeFormatter GIORNO = DateTimeFormatter.ofPattern("EEEE d MMMM", ITALIA);
    private static final DateTimeFormatter GIORNO_BREVE = DateTimeFormatter.ofPattern("EEE d MMM", ITALIA);
    private static final DateTimeFormatter MESE = DateTimeFormatter.ofPattern("MMMM yyyy", ITALIA);

    /** 1234.5 → "1.234,50 €" */
    public String euro(BigDecimal importo) {
        if (importo == null) {
            return "";
        }
        return numero(importo) + " €";
    }

    /** 85 → "+85,00 €", −120 → "−120,00 €", 0 → "0,00 €" */
    public String euroConSegno(BigDecimal importo) {
        if (importo == null) {
            return "";
        }
        return switch (importo.signum()) {
            case 1 -> "+" + euro(importo);
            case -1 -> "−" + euro(importo.negate());
            default -> euro(importo);
        };
    }

    public String data(LocalDate data) {
        return data == null ? "" : DATA.format(data);
    }

    /** "venerdì 4 dicembre 2026" */
    public String dataEstesa(LocalDate data) {
        return data == null ? "" : DATA_ESTESA.format(data);
    }

    /** 52.4 → "52%", 0.3 → "<1%", 0 → "0%" */
    public String percentuale(BigDecimal valore) {
        if (valore == null) {
            return "";
        }
        if (valore.signum() > 0 && valore.compareTo(BigDecimal.ONE) < 0) {
            return "<1%";
        }
        return valore.setScale(0, java.math.RoundingMode.HALF_UP).toPlainString() + "%";
    }

    /** "venerdì 4 dicembre" */
    public String giorno(LocalDate data) {
        return data == null ? "" : GIORNO.format(data);
    }

    /** "ven 4 dic" */
    public String giornoBreve(LocalDate data) {
        return data == null ? "" : GIORNO_BREVE.format(data);
    }

    /** "Dicembre 2026" */
    public String mese(YearMonth mese) {
        if (mese == null) {
            return "";
        }
        String testo = MESE.format(mese);
        return Character.toUpperCase(testo.charAt(0)) + testo.substring(1);
    }

    private static String numero(BigDecimal importo) {
        var formato = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(ITALIA));
        return formato.format(importo);
    }
}
