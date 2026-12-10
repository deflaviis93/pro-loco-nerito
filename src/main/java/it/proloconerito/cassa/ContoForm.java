package it.proloconerito.cassa;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Il nome di un conto. Tipo e codice sono fissi; il saldo di partenza ha il suo form (PartenzaForm). */
public class ContoForm {

    @NotBlank(message = "Il nome è obbligatorio")
    @Size(max = 60, message = "Al massimo 60 caratteri")
    private String nome;

    public static ContoForm da(Conto conto) {
        var form = new ContoForm();
        form.nome = conto.nome();
        return form;
    }

    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome == null ? null : nome.strip(); }
}
