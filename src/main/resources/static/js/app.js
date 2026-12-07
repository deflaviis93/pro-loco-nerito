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
    // I giustificativi li controlla il codice qui sotto, dopo la compressione
    if (!(campo instanceof HTMLInputElement) || campo.type !== 'file' || !campo.dataset.dimensioneMassima
        || 'giustificativo' in campo.dataset) {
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

// Giustificativi (scontrini, fatture): le foto si riducono nel telefono prima dell'invio.
// Lato lungo al massimo 2000 px, JPEG qualità 0,8: da 3-8 MB a 300-600 KB, testo ancora nitido.
// La ricodifica toglie anche i metadati della foto (posizione GPS compresa). I PDF restano come sono.
// Le scelte si sommano (una foto alla volta va bene) e ogni pagina si può togliere prima di salvare.
(() => {
    const LATO_MASSIMO = 2000;
    const QUALITA = 0.8;
    const stati = new WeakMap();

    const decodifica = async (file) => {
        if ('createImageBitmap' in window) {
            return createImageBitmap(file, { imageOrientation: 'from-image' });
        }
        const url = URL.createObjectURL(file);
        try {
            const immagine = new Image();
            immagine.src = url;
            await immagine.decode();
            return immagine;
        } finally {
            URL.revokeObjectURL(url);
        }
    };

    const comprimi = async (file) => {
        if (!file.type.startsWith('image/')) {
            return file;
        }
        try {
            const immagine = await decodifica(file);
            const larghezza = immagine.width;
            const altezza = immagine.height;
            const scala = Math.min(1, LATO_MASSIMO / Math.max(larghezza, altezza));
            const tela = document.createElement('canvas');
            tela.width = Math.round(larghezza * scala);
            tela.height = Math.round(altezza * scala);
            const contesto = tela.getContext('2d');
            contesto.fillStyle = '#fff'; // le parti trasparenti dei PNG diventano bianche, non nere
            contesto.fillRect(0, 0, tela.width, tela.height);
            contesto.drawImage(immagine, 0, 0, tela.width, tela.height);
            immagine.close?.();
            const blob = await new Promise((risolvi) => tela.toBlob(risolvi, 'image/jpeg', QUALITA));
            if (!blob || (file.type === 'image/jpeg' && scala === 1 && blob.size >= file.size)) {
                return file;
            }
            const nome = (file.name.replace(/\.[^.]*$/, '') || 'foto') + '.jpg';
            return new File([blob], nome, { type: 'image/jpeg', lastModified: Date.now() });
        } catch {
            // Formato che il browser non sa leggere: si manda com'è, il server dirà se va bene
            return file;
        }
    };

    const dimensione = (byte) => byte < 1024 * 1024
        ? `${Math.max(1, Math.round(byte / 1024))} KB`
        : `${(byte / 1024 / 1024).toFixed(1).replace('.', ',')} MB`;

    const aggiorna = (campo) => {
        const stato = stati.get(campo);
        try {
            const trasferimento = new DataTransfer();
            stato.file.forEach((f) => trasferimento.items.add(f));
            campo.files = trasferimento.files;
        } catch {
            // Browser vecchio: si mandano i file scelti l'ultima volta, senza compressione
        }

        const massimo = Number(campo.dataset.dimensioneMassima);
        const pagineMassime = Number(campo.dataset.pagineMassime);
        let errore = '';
        if (stato.file.length > pagineMassime) {
            errore = `Al massimo ${pagineMassime} pagine.`;
        } else if (stato.file.some((f) => f.size > massimo)) {
            errore = `Un file è troppo grande: al massimo ${Math.round(massimo / 1024 / 1024)} MB.`;
        }
        campo.setCustomValidity(errore);
        const casellaErrore = document.querySelector(`[data-errore-di="${campo.id}"]`);
        if (casellaErrore) {
            casellaErrore.textContent = errore;
        }

        const anteprime = document.querySelector(`[data-anteprime-di="${campo.id}"]`);
        if (!anteprime) {
            return;
        }
        stato.url.forEach((u) => URL.revokeObjectURL(u));
        stato.url = [];
        anteprime.replaceChildren(...stato.file.map((file, indice) => {
            const scheda = document.createElement('div');
            scheda.className = 'anteprima';
            if (file.type.startsWith('image/')) {
                const img = document.createElement('img');
                const url = URL.createObjectURL(file);
                stato.url.push(url);
                img.src = url;
                img.alt = `Pagina ${indice + 1}`;
                scheda.append(img);
            } else {
                const pdf = document.createElement('div');
                pdf.className = 'pdf';
                pdf.innerHTML = '<i class="bi bi-file-earmark-pdf"></i>';
                scheda.append(pdf);
            }
            const didascalia = document.createElement('div');
            didascalia.className = 'didascalia';
            didascalia.textContent = `${indice + 1} · ${dimensione(file.size)}`;
            const togli = document.createElement('button');
            togli.type = 'button';
            togli.className = 'btn btn-sm btn-danger togli';
            togli.setAttribute('aria-label', `Togli la pagina ${indice + 1}`);
            togli.innerHTML = '<i class="bi bi-x"></i>';
            togli.addEventListener('click', () => {
                stato.file.splice(indice, 1);
                aggiorna(campo);
            });
            scheda.append(didascalia, togli);
            return scheda;
        }));
        if (stato.inCorso > 0) {
            const attesa = document.createElement('div');
            attesa.className = 'small text-body-secondary align-self-center';
            attesa.innerHTML = '<span class="spinner-border spinner-border-sm me-1"></span>Preparo le foto…';
            anteprime.append(attesa);
        }
    };

    document.addEventListener('change', async (evento) => {
        const campo = evento.target;
        if (!(campo instanceof HTMLInputElement) || !('giustificativo' in campo.dataset)) {
            return;
        }
        const stato = stati.get(campo) ?? { file: [], url: [], inCorso: 0 };
        stati.set(campo, stato);
        const nuovi = [...campo.files].filter((f) => !stato.file.includes(f));
        stato.inCorso += 1;
        aggiorna(campo);
        try {
            const compressi = await Promise.all(nuovi.map(comprimi));
            stato.file.push(...compressi);
        } finally {
            stato.inCorso -= 1;
            aggiorna(campo);
        }
    });

    // Non si salva mentre le foto sono ancora in preparazione, né con pagine non valide
    document.addEventListener('submit', (evento) => {
        for (const campo of evento.target.querySelectorAll('input[data-giustificativo]')) {
            const stato = stati.get(campo);
            if (stato?.inCorso > 0 || !campo.checkValidity()) {
                evento.preventDefault();
                document.querySelector(`[data-errore-di="${campo.id}"]`)?.scrollIntoView({ block: 'center' });
                if (stato?.inCorso > 0) {
                    const casella = document.querySelector(`[data-errore-di="${campo.id}"]`);
                    if (casella) {
                        casella.textContent = 'Attendi: sto ancora preparando le foto.';
                    }
                }
                return;
            }
        }
    }, true);
})();
