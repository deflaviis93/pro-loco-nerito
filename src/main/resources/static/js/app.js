// Aggiunge il token CSRF di Spring Security a tutte le richieste HTMX
document.addEventListener('htmx:configRequest', (evento) => {
    const header = document.querySelector('meta[name="csrf-header"]')?.content;
    const token = document.querySelector('meta[name="csrf-token"]')?.content;
    if (header && token) {
        evento.detail.headers[header] = token;
    }
});

// File troppo grandi: si avvisa subito, prima di inviarli. Oltre il limite il server
// rifiuta la richiesta intera e il modulo non saprebbe mostrare l'errore.
document.addEventListener('change', (evento) => {
    const campo = evento.target;
    if (!(campo instanceof HTMLInputElement) || campo.type !== 'file' || !campo.dataset.dimensioneMassima) {
        return;
    }
    const massimo = Number(campo.dataset.dimensioneMassima);
    const troppoGrande = [...campo.files].some((file) => file.size > massimo);
    campo.setCustomValidity(troppoGrande
        ? `Il file è troppo grande: al massimo ${Math.round(massimo / 1024 / 1024)} MB`
        : '');
    campo.reportValidity();
});

// I moduli hanno novalidate (gli errori li mostra il server): il file troppo grande va fermato qui
document.addEventListener('submit', (evento) => {
    const campo = [...evento.target.querySelectorAll('input[type=file][data-dimensione-massima]')]
        .find((c) => !c.checkValidity());
    if (campo) {
        evento.preventDefault();
        campo.reportValidity();
    }
});

// Menu laterale sul telefono: si apre trascinando il dito verso sinistra (dalla metà destra
// dello schermo) e si chiude trascinandolo verso destra. Solo gesti decisi e orizzontali,
// e mai dentro campi o elementi che scorrono in orizzontale.
(() => {
    const menu = document.getElementById('menuLaterale');
    if (!menu || !window.bootstrap) {
        return;
    }
    const telefono = matchMedia('(max-width: 991.98px)');
    const DISTANZA_MINIMA = 70;
    const DURATA_MASSIMA = 600;
    let inizio = null;

    const scorreInOrizzontale = (elemento) => {
        for (let e = elemento; e && e !== document.body; e = e.parentElement) {
            if (e.scrollWidth > e.clientWidth && getComputedStyle(e).overflowX !== 'visible') {
                return true;
            }
        }
        return false;
    };

    document.addEventListener('touchstart', (evento) => {
        inizio = null;
        if (!telefono.matches || evento.touches.length !== 1 || document.querySelector('.modal.show')) {
            return;
        }
        const tocco = evento.touches[0];
        const bersaglio = evento.target;
        if (bersaglio.closest('input, textarea, select, [contenteditable]') || scorreInOrizzontale(bersaglio)) {
            return;
        }
        const aperto = menu.classList.contains('show');
        if (!aperto && tocco.clientX < window.innerWidth / 2) {
            return;
        }
        inizio = { x: tocco.clientX, y: tocco.clientY, tempo: Date.now(), aperto };
    }, { passive: true });

    document.addEventListener('touchend', (evento) => {
        if (!inizio) {
            return;
        }
        const tocco = evento.changedTouches[0];
        const dx = tocco.clientX - inizio.x;
        const dy = tocco.clientY - inizio.y;
        const deciso = Math.abs(dx) >= DISTANZA_MINIMA && Math.abs(dy) < Math.abs(dx) / 2
            && Date.now() - inizio.tempo <= DURATA_MASSIMA;
        if (deciso) {
            const offcanvas = bootstrap.Offcanvas.getOrCreateInstance(menu);
            if (!inizio.aperto && dx < 0) {
                offcanvas.show();
            } else if (inizio.aperto && dx > 0) {
                offcanvas.hide();
            }
        }
        inizio = null;
    }, { passive: true });
})();
