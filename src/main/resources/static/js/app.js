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

// Gesti sul telefono (solo gesti decisi e orizzontali, mai dentro campi o elementi che
// scorrono in orizzontale; non serve partire dal bordo, che su Android è del sistema):
//  - verso sinistra, partendo dalla metà destra dello schermo: apre il menu;
//  - verso destra col menu aperto: lo chiude;
//  - verso destra, partendo dalla metà sinistra: torna alla pagina precedente
//    (non se c'è un modulo compilato a metà, per non perdere quello che si è scritto).
(() => {
    const menu = document.getElementById('menuLaterale');
    if (!menu || !window.bootstrap) {
        return;
    }
    const telefono = matchMedia('(max-width: 991.98px)');
    const DISTANZA_MINIMA = 70;
    const DURATA_MASSIMA = 600;
    const BORDO_DEL_SISTEMA = 24;
    let inizio = null;
    let moduloModificato = false;

    document.addEventListener('input', (evento) => {
        if (evento.target.closest('form')) {
            moduloModificato = true;
        }
    });

    const scorreInOrizzontale = (elemento) => {
        for (let e = elemento; e && e !== document.body; e = e.parentElement) {
            if (e.scrollWidth > e.clientWidth && getComputedStyle(e).overflowX !== 'visible') {
                return true;
            }
        }
        return false;
    };

    // C'è una pagina precedente di questa app? (Navigation API dove c'è, altrimenti il referrer)
    const puoTornareIndietro = () => {
        if (window.navigation && 'canGoBack' in window.navigation) {
            return window.navigation.canGoBack;
        }
        try {
            return document.referrer !== '' && new URL(document.referrer).origin === location.origin;
        } catch {
            return false;
        }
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
        // Dal bordo sinistro decide il sistema (indietro di iOS e Android): niente doppio indietro
        if (tocco.clientX < BORDO_DEL_SISTEMA) {
            return;
        }
        inizio = {
            x: tocco.clientX,
            y: tocco.clientY,
            tempo: Date.now(),
            aperto: menu.classList.contains('show'),
            aDestra: tocco.clientX >= window.innerWidth / 2,
        };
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
        const { aperto, aDestra } = inizio;
        inizio = null;
        if (!deciso) {
            return;
        }
        const offcanvas = bootstrap.Offcanvas.getOrCreateInstance(menu);
        if (aperto) {
            if (dx > 0) {
                offcanvas.hide();
            }
        } else if (dx < 0 && aDestra) {
            offcanvas.show();
        } else if (dx > 0 && !aDestra && !moduloModificato && puoTornareIndietro()) {
            history.back();
        }
    }, { passive: true });
})();
