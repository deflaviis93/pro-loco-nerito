// Aggiunge il token CSRF di Spring Security a tutte le richieste HTMX
document.addEventListener('htmx:configRequest', (evento) => {
    const header = document.querySelector('meta[name="csrf-header"]')?.content;
    const token = document.querySelector('meta[name="csrf-token"]')?.content;
    if (header && token) {
        evento.detail.headers[header] = token;
    }
});
