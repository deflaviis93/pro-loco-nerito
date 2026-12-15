# Pro Loco Nerito APS

Web app "ProLocoNerito" (PWA, mobile first), gestionale della Pro Loco Nerito APS:
la cassa è la prima funzionalità (con il punto incontro a parte), poi soci, documenti, verbali. Associazione
(Nerito di Crognaleto, TE), di promozione sociale iscritta al RUNTS.
Package Java `it.proloconerito`, un
sotto-package per funzionalità (`sicurezza`, `cassa`, `puntoincontro`, poi `soci`, ...). Lingua del progetto: italiano
(codice, tabelle, UI e commenti in italiano).

## Stack

- Java + Spring Boot (monolite), Spring Security, Thymeleaf (HTML5), HTMX
- Bootstrap 5.3 via WebJars (niente build JavaScript)
- PostgreSQL 16, migrazioni con Flyway (`src/main/resources/db/migration`)
- Test con Testcontainers (Postgres vero, mai H2)
- Docker / Docker Compose; immagine dal `Dockerfile` multi-stage (niente buildpack).
  Locale: `docker compose up -d db` (app da IDE, il profilo `dev` legge `.env`)
  oppure `docker compose up -d --build` (tutto). Su Fedora il bind mount richiede `:z` (SELinux).
- Deploy su VM Oracle Cloud Always Free (ARM → immagini `linux/arm64`),
  app esposta solo con Cloudflare Tunnel (nessuna porta web aperta). SSH diretto
  sulla 22, solo chiavi, niente root; `unattended-upgrades`.
- Dominio della Pro Loco registrato su Aruba (hosting Basic solo PHP: lì resta
  il sito vetrina e la posta). Nameserver da spostare su Cloudflare;
  `cassa.<dominio>` → tunnel. Email dell'app via SMTP Aruba (`smtps.aruba.it:465`,
  casella `noreply@`).
- Backup: `pg_dump` giornaliero, cifrato, copiato su Cloudflare R2.
- File caricati (documenti, poi giustificativi): bucket **privati** su Oracle Object Storage
  (Always Free 20 GB, API S3, stessa regione della VM), uno per ambiente (`proloco-staging`,
  `proloco-prod`), utente IAM dedicato con Customer Secret Key limitato ai due bucket.
  Variabili `ARCHIVIO_S3_*` nel `.env` della VM. Da fare: copia giornaliera del bucket di
  produzione su R2 (`rclone copy`, non `sync`), perché VM e file stanno sullo stesso account Oracle.

## Git e ambienti

- Rami: `main` (produzione), `develop` (staging), `feature/*` da `develop`,
  `hotfix/*` da `main`. Niente push diretti su `main` e `develop`: solo PR con test verdi.
- Profili Spring: `dev`, `staging`, `prod`. Segreti solo in variabili d'ambiente / `.env` (in `.gitignore`).
- GitHub Actions (`.github/workflows/ci.yml`): job `test` (`./mvnw verify` con Testcontainers)
  e `dockerfile` (build di prova `linux/arm64` su runner ARM) su ogni PR e push.
  Sono i check obbligatori dei ruleset `main-rules` e `develop-rules` (PR obbligatoria,
  0 approvazioni, niente force push né cancellazione): se rinomini i job, aggiorna i ruleset.
  `develop` richiede il ramo aggiornato; `main` no (altrimenti le release si bloccano).
- Ramo di default su GitHub: `develop` (le PR puntano lì; verso `main` solo le release).
- Dependabot settimanale verso `develop` (Maven, actions, Docker; Postgres resta sulla 16).
- Versioni: **ogni merge su `main` è una release**, numerata in **CalVer automatico**
  `AAAA.M.N` (es. 2027.1.0, 2027.1.1, 2027.3.0: N riparte da 0 ogni mese), calcolata dalla CI
  dall'ultimo tag. Per ogni release: immagine `:AAAA.M.N` + `:latest`, tag git `vAAAA.M.N`,
  GitHub Release con note generate dalle PR. La release **promuove** l'immagine `:sha-<commit>`
  già costruita e testata (nessuna nuova build): la versione è il tag dell'immagine, non sta nel pom.
  PR verso `main`: solo merge commit (imposto dal ruleset). Verso `develop`: squash per
  le feature, merge commit solo per riallineare `main` → `develop` dopo un hotfix.
- Deploy da GitHub Actions via SSH con l'utente `deploy` della VM: la sua chiave ha una
  forced command in `authorized_keys` (può solo lanciare `deploy.sh staging|prod`, niente
  shell né tunnel); host key fissata nei segreti; segreti negli environment GitHub
  `staging` e `prod`. `deploy.sh`: backup → pull → up → health check; se fallisce
  NON fa rollback automatico (lo schema Flyway è già cambiato): job rosso, ripristino a mano.
  - staging: automatico a ogni push su `develop` (immagine `:staging`);
  - produzione: dopo la release su `main`, attende l'approvazione con un clic
    sull'environment `prod` (revisore obbligatorio: per non riavviare durante una serata).
    Job `release` (CalVer, tag dell'immagine e GitHub Release, note raggruppate da
    `.github/release.yml`) e `deploy-prod` (`proloco-deploy prod AAAA.M.N`). Segreti
    dell'environment `prod`: gli stessi dello staging, con una chiave SSH propria.
- Staging e produzione sulla **stessa VM**: due progetti compose (`proloco-staging`,
  `proloco-prod`), due database distinti, due hostname nel tunnel, limiti di memoria per
  container. Account Oracle da passare a Pay As You Go (evita il recupero delle istanze
  Always Free inattive). Nello staging solo dati inventati, mai dati reali.
- Immagine **pubblica** su GHCR (`ghcr.io/deflaviis93/pro-loco-nerito`): la VM fa pull
  senza credenziali. Pulizia settimanale (`.github/workflows/pulizia-ghcr.yml`): immagini senza
  tag e tag `sha-*` più vecchi di 30 giorni; le release, `:staging` e `:latest` restano.
- Deploy: `deploy/compose.yaml` e `deploy/proloco-deploy`, copiati a mano sulla VM
  (`/opt/proloco-<ambiente>/` e `/usr/local/bin/`): niente clone del repo sulla VM.
  Porte locali: prod 8091, staging 8092. Il job `dockerfile` pubblica
  `:sha-<commit>` sui push; `deploy-staging` (dopo test e build verdi, push su `develop`)
  aggiunge `:staging` e lancia via SSH `proloco-deploy staging sha-<commit>`.
  Segreti dell'environment `staging`: `DEPLOY_SSH_KEY`, `VM_HOST`, `VM_KNOWN_HOSTS`,
  `VM_SSH_PORT` (host nei segreti per non comparire nei log pubblici).
  Una chiave SSH per ambiente; `deploy` non è nel gruppo docker, sudo solo per lo script.
- La VM è condivisa con altri progetti: niente operazioni globali su Docker (niente
  `docker image prune -a`), solo sulle risorse `proloco-*`.
- Profilo `staging`: fascia "Ambiente di prova" (proprietà `proloco.avviso-ambiente`).

## Repository pubblico

Il repository è e resta **pubblico**. Mai dati veri nel repo: niente nomi di soci, importi
reali, documenti o verbali dell'associazione, nemmeno nei test, nei dati iniziali delle
migrazioni o negli esempi. Segreti solo in `.env` / variabili d'ambiente / segreti GitHub.
Niente informazioni di sicurezza fisica (dove e quanti contanti, chi li custodisce): i dettagli
operativi stanno in `CLAUDE.local.md`, che non va nel repository. Commit con l'email noreply
di GitHub (impostata in `git config --local user.email`).

## Modello dei dati (bozza in docs/bozze-sql, da portare in migrazioni un pezzo alla volta)

- **conti** = DOVE sono i soldi. Sono **due, fissi** (`codice`, V3, V5 e V6): `CASSA` (contanti
  del tesoriere) e `BANCA` (conto corrente). Il punto incontro NON è un conto (V6: il vecchio conto
  è eliminato, i suoi giroconti con la Cassa sono diventati entrate/spese). Niente conti dismessi
  (nessuna colonna `attivo`): non si creano, non si cancellano. Hanno `saldo_iniziale` +
  `data_saldo_iniziale` (il "saldo di partenza", vedi **correzioni_partenza**) e un
  `permesso` ciascuno.
- **eventi** = per sapere quanto ha **incassato** e quanto è **costato** ogni evento (V4, V6):
  entrate e spese registrate con l'evento. Niente fondi vincolati né riporti tra anni: la pagina
  dell'evento mostra il totale di sempre (incassato, speso, risultato), per voce, e i movimenti.
  Movimento senza evento = attività generale. **voci_evento** = parti
  dell'evento (carretto bevande, fuoco...), ognuna con entrate e spese; la categoria resta quella
  generale. Giroconti e conteggi senza evento. Evento e voce si correggono sul movimento (non su
  storni e stornati); eventi e voci non si cancellano, si archiviano. Contributi registrati
  quando arrivano i soldi (rendiconto per cassa). Da fare: preventivo per voce.
- **categorie** = tipo di entrata/uscita (in futuro: voce del Modello D del rendiconto per cassa).
- **movimenti**: entrata (`conto_da` NULL), uscita (`conto_a` NULL),
  giroconto (entrambi valorizzati, categoria NULL). `importo > 0`, `client_uuid`
  generato dal client (idempotenza per la coda offline), `storno_di` per le correzioni.
  **Non si cancellano e non si modificano data/importo/conti: si storna** (V2: trigger + permessi).
  Va controllato nel service Java che la categoria sia coerente col tipo di movimento.
- **cassetti** + **serate** (V5, package `puntoincontro`): il cassetto del bar (oggi solo il punto
  incontro, `codice = PUNTO_INCONTRO`) con `contanti_iniziali` + `data_inizio`,
  `conto_versamento_id` (la Cassa) e `permesso`. Una serata = un conteggio di chiusura (`inizio`,
  `banconote`, `monete`, `versato`; generati `contato`, `incasso` = contato − inizio, anche negativo,
  `resta` = contato − versato). Una per serata, in ordine di data; `inizio` = `resta` della serata
  prima. Il `versato` entra nella Cassa come entrata "Incasso bar" (`serate.movimento_id`): è
  l'unico collegamento con la cassa. Immutabili tranne la nota. La tabella ammette più cassetti
  solo per isolare i test.
- **giustificativi** + **giustificativi_file** (V10, package `cassa`): scontrini/fatture/ricevute
  di entrate e spese (non giroconti né storni, lo controlla un trigger), **facoltativi**: con la
  spesa (stesso modulo, una transazione) o dopo, dalla pagina del movimento `/cassa/movimenti/{id}`.
  Più pagine (max 10, 20 MB l'una), `numero_prog` da scrivere a penna sull'originale. Foto ridotte
  nel browser (`app.js`: lato lungo 2000 px, JPEG 0,8, EXIF e GPS tolti), PDF com'è; tipo
  riconosciuto dai primi byte (`archivio/FileRicevuto`, usato anche dai documenti). File
  nell'archivio (`giustificativi/<uuid>`). Non si cancellano: si annullano (`annullato_il`).
  `movimenti.motivo_senza_documento` per le spese senza documento. Vista `v_uscite_da_completare`:
  spese senza giustificativo né motivo (non stornate), avviso nella pagina dei conti e
  `/cassa/conti/da-completare` (`?conto=` per un conto solo). Vedono con la lettura del conto, aggiungono/annullano con il
  permesso del conto da cui si registra. Elenco "Scontrini e fatture" (`/cassa/giustificativi`,
  per mese della data del movimento, `?conto=` per un conto solo): nella cassa, non tra i
  documenti (i soci non vedono il dettaglio della cassa).
- **utenti**, **ruoli**, **permessi**, **ruoli_permessi**, **utenti_ruoli** (V1). Il primo
  amministratore lo crea l'app al primo avvio dalle variabili `PROLOCO_ADMIN_*` (solo se
  `utenti` è vuota): niente dati personali nelle migrazioni. Login con username o email.
- **Soci = righe di `utenti`** (V7, package `soci`): anagrafica (codice fiscale con carattere di
  controllo, nascita, residenza, telefono, `data_ammissione`, `data_cessazione`, note) e account
  insieme. `data_ammissione` NULL = solo account, non socio. Username ed email facoltativi (i soci
  entrano con l'email). Non si cancellano (niente DELETE per `proloco_app`): cessazione, che
  toglie anche l'accesso. Accesso: `attivo` + `password_hash` (NULL finché l'invito non è accettato).
- **token_utente** (V7): inviti (7 giorni) e reset password (1 ora), monouso, solo l'hash SHA-256;
  un nuovo token annulla i precedenti dello stesso tipo. Servizio `sicurezza/Accessi`, pagine
  pubbliche `/accesso/attiva`, `/accesso/reimposta`, `/accesso/password-dimenticata`.
- **persistent_logins** (V8): "Ricordami" di Spring (`JdbcTokenRepositoryImpl`, cookie `ricordami`,
  30 giorni dall'ultimo uso, token che cambia a ogni uso). I file statici hanno una catena di filtri
  a parte senza ricordami (richieste parallele = falso furto di cookie). Cambio di password, email o
  abilitazione cancella i dispositivi (`TokenUtenti.chiudiTutti`); dal profilo "Esci da tutti i dispositivi".
- **documenti** (V9, package `documenti`): statuto, bilanci, verbali... Categoria fissa
  (enum `CategoriaDocumento`), titolo, data, descrizione, `visibilita` (`SOCI` o `DIRETTIVO`),
  `archiviato`. Un file per documento (PDF, JPEG o PNG, max 20 MB, tipo riconosciuto dai primi
  byte), nel database solo `chiave_file`, nome, tipo, dimensione e SHA-256. Il file non si cambia e
  i documenti non si cancellano (permessi di colonna per `proloco_app`): per correggere si carica
  un nuovo documento e si archivia il vecchio. I file passano sempre dall'app (niente URL firmati).
- **Archivio dei file** (`archivio/ArchivioFile`): `ArchivioS3` (staging/produzione, predefinito)
  o `ArchivioSuDisco` (profilo `dev`: `dati/archivio`, nei test `target/archivio-test`), scelto con
  `proloco.archivio.tipo`. Chiavi generate dall'app (`documenti/<uuid>`). Senza `ARCHIVIO_S3_*`
  l'app parte e caricamento/download danno un errore chiaro. Test S3 con `adobe/s3mock`
  (le immagini MinIO non sono più pubbliche).
- **correzioni_partenza** (V11): saldo di partenza dei conti e contanti di partenza del cassetto
  si impostano solo con le funzioni `fn_imposta_partenza_conto` e
  `fn_imposta_partenza_cassetto` (SECURITY DEFINER: `proloco_app` non ha UPDATE su quelle colonne),
  che scrivono lo storico (prima, dopo, motivo, chi, quando). Dopo la prima registrazione (o serata)
  il motivo è obbligatorio; la data di partenza non può venire dopo la prima registrazione.
  **L'app li imposta una volta sola** (`/cassa/conti/{id}/partenza`, `/punto-incontro/{id}/partenza`:
  solo importo e data; dopo, 404): finché non sono impostati (niente storico né registrazioni) la
  pagina dei conti e quella del punto incontro li chiedono. Le correzioni le fa solo chi ha accesso
  al database, chiamando la funzione con il motivo (i saldi si ricalcolano; nel cassetto cambiano
  `inizio` e `incasso` della prima serata). Niente "movimenti di rettifica": falserebbero il
  rendiconto. I nomi dei due conti non si cambiano dall'app.
- **registro_attivita** (V13, package `registro`): chi ha fatto cosa, e quando, per ciò che non ha già
  `registrato_da`/`caricato_da` nella sua tabella (soci, accessi, inviti, password, ruoli, eventi e voci,
  modifiche e archiviazione dei documenti, motivo senza documento). Sola aggiunta (niente UPDATE/DELETE
  per `proloco_app`); `RegistroAttivita.annota` vuole una transazione in corso (`MANDATORY`: si annota
  insieme all'operazione, di solito con `TransactionTemplate`) e scrive la stessa riga nel log. Nei
  dettagli solo codici e **nomi** dei campi cambiati (`CampiCambiati`), mai i valori. Niente riga se
  non cambia nulla. Per ora si consulta solo dal database (nessuna pagina).
- Viste: `v_saldi`, `v_bilancio_eventi`, `v_uscite_da_completare`.
- Utenti Postgres: `proloco_owner` (solo Flyway) e `proloco_app` (runtime, senza DELETE su
  conti, movimenti, cassetti, serate, documenti e giustificativi, né UPDATE/DELETE su
  `registro_attivita`; su conti e cassetti UPDATE solo del nome, V11). Placeholder Flyway `${app_user}`. Script `docker/01-crea-utenti.sh`.

## Regole di dominio

- La **cassa** ha solo Cassa contanti e Conto corrente. Il **punto incontro** (il bar) è una
  funzionalità a parte (menu "Punto incontro", `/punto-incontro`): i contanti del cassetto NON
  sono nei saldi dei conti.
- Il **conteggio di chiusura** (banconote + monete) dà l'incasso della serata (al netto: le spese
  pagate dal cassetto non si registrano). Nel riepilogo si sceglie quanto portare in cassa
  (nessuna proposta automatica, niente fondo cassa nell'app): quell'importo
  entra nella Cassa come entrata "Incasso bar", con la data della serata.
- I contanti dati al bar dalla Cassa si registrano come spesa "Fondo cassa punto incontro".
- Nessun inventario delle consumazioni: scelta voluta, troppo oneroso.
- Registrazione utenti NON aperta: chi gestisce i soci li inserisce e manda l'invito via email
  (stesso meccanismo del reset password); chi non ha ruoli riceve SOCIO.
- Email dell'app: interfaccia `email/InvioEmail` (SMTP con `spring.mail.*`; nei test `EmailDiProva`).
  In locale Mailpit (`docker compose up -d mailpit`, http://localhost:8025). Variabili `MAIL_*`,
  `PROLOCO_EMAIL_MITTENTE`, `PROLOCO_EMAIL_URL_BASE` (indirizzo fisso dei link, mai preso dalla richiesta).
- Soldi: `BigDecimal` in Java, `numeric(12,2)` nel DB, mai `double`.
- Log (console → `docker logs`, a rotazione in `deploy/compose.yaml`): id dell'utente in ogni riga
  (`web/UtenteNeiLog`, MDC `utente`), accessi riusciti/falliti e uscite (`sicurezza/EventiAccesso`, mai il
  nome digitato), accessi negati (`AccessoNegatoNeiLog`), registrazioni di cassa e serate con id e conto,
  errori imprevisti del database (`ErroriDatabase`). **Mai importi, descrizioni o dati personali nei log**:
  solo id e codici.

## Ruoli (V12)

Usare permessi (`CASSA_LETTURA`, `CONTO_CASSA`, `SOCI_LETTURA`, `DOCUMENTI_CARICA`, ...)
assegnati ai ruoli, non controlli sui ruoli nel codice (nemmeno per l'ordine: colonna `ruoli.ordine`).
Cassa: **un permesso per conto** (`CONTO_CASSA`, `CONTO_BANCA`, colonna `conti.permesso`,
controllato da `AccessoConti`): chi lo ha registra entrate, spese e giroconti **in uscita** da quel
conto e ne imposta il saldo di partenza. `PUNTO_INCONTRO` (colonna `cassetti.permesso`, `AccessoPuntoIncontro`)
conta le serate e imposta i contanti iniziali; la sua entrata in Cassa non richiede `CONTO_CASSA`.
`CASSA_LETTURA` consulta tutti i conti, il punto incontro e gli eventi; `EVENTI_GESTIONE` crea e
modifica eventi e voci.
Soci: `SOCI_LETTURA` consulta, `SOCI_SCRITTURA` inserisce, modifica e invita. Regola anti-scalata
(`AccessoSoci`): per chi ha ruoli diversi da SOCIO email, cessazione e accesso li cambia solo
`UTENTI_GESTIONE`, che è anche l'unico ad assegnare i ruoli (`/utenti/{id}/ruoli`; deve restare
almeno un utente con `UTENTI_GESTIONE`, nessuno se lo toglie da solo).
Documenti: `DOCUMENTI_LETTURA` consulta quelli per tutti i soci, `DOCUMENTI_RISERVATI` (V9) anche
quelli del direttivo, `DOCUMENTI_CARICA` carica, modifica e archivia (`AccessoDocumenti`). Un
riservato per chi non può vederlo risponde 404; solo chi ha `DOCUMENTI_RISERVATI` rende riservato
un documento.
Profilo (`/profilo`, package `profilo`, per tutti): ognuno vede i propri dati, corregge solo telefono e
residenza e cambia la password (con quella attuale). Il resto del libro soci, email compresa, lo
cambia chi gestisce i soci.
Ruoli statutari più uno tecnico; ognuno è completo da solo (chi è nel direttivo non ha bisogno
anche di SOCIO). `RuoliTest.ogniRuoloHaIPermessiDecisi` fissa la tabella.
- PRESIDENTE e AMMINISTRATORE (tecnico, lo sviluppatore; primo utente da `PROLOCO_ADMIN_*`): tutti i permessi.
- TESORIERE: `CASSA_LETTURA`, `CONTO_CASSA`, `CONTO_BANCA`, `PUNTO_INCONTRO`, `EVENTI_GESTIONE`,
  `SOCI_LETTURA`, `DOCUMENTI_LETTURA`, `DOCUMENTI_RISERVATI`.
- VICEPRESIDENTE e CONSIGLIERE: solo consultazione (`CASSA_LETTURA`, `SOCI_LETTURA`,
  `DOCUMENTI_LETTURA`, `DOCUMENTI_RISERVATI`).
- SEGRETARIO: la stessa consultazione più `SOCI_SCRITTURA` (inserisce, modifica e invita i soci) e
  `DOCUMENTI_CARICA` (carica, modifica e archivia i documenti).
- SOCIO: `DOCUMENTI_LETTURA` (non riservati) e il proprio profilo.
Niente `VERBALI_SCRITTURA` finché non ci sono i verbali.

## UI

- Mobile first, pochi tocchi. Menu da `web/Navigazione` (`@ControllerAdvice`, `${nav}`: voci dai
  permessi e voce della pagina aperta, `aria-current`). Telefono: **barra in basso** con Home + le prime 3
  sezioni visibili + "Altro" (pannello `offcanvas-bottom` con le altre sezioni, Profilo ed Esci); si
  nasconde quando un campo ha il focus (tastiera). Da tablet/PC (≥ lg): barra fissa a sinistra con tutte le voci.
- **Home con azioni rapide** (`web/HomeController`): conteggio di chiusura, spesa, entrata, giroconto
  (solo per chi può), avvisi (partenze da impostare, spese senza giustificativo), totale dei conti e
  contanti nel cassetto; chi non ha la cassa vede le sue sezioni.
- Niente titolo in cima alle pagine (la sezione la dice il menu): `<h1 class="visually-hidden">`
  per i lettori di schermo. Il titolo resta visibile solo dove è un dato (nome del socio,
  dell'evento, titolo del documento, descrizione del movimento).
  Pagine di dettaglio: freccia indietro in cima (`<a class="indietro">`, area di tocco 44 px).
  **Niente gesti di swipe** (tolti: indietro = tasto di sistema o freccia).
- Tema (`static/css/tema.css`, sopra Bootstrap) dal sito della Pro Loco: blu `#2f55a8`, giallo,
  verde, rosso del logo, sfondo carta `#fbf8f2`, notte blu in modalità scura, striscia a quattro
  colori in cima, pulsanti a pillola, font Fraunces (titoli) e Plus Jakarta Sans (testo) ospitati
  in `static/fonts` (licenza OFL, niente Google Fonts). Verde e rosso del testo un tono più scuri
  del sito per il contrasto 4,5:1.
- Colori dal logo: nero (testo), blu (azioni, giroconti), verde (entrate), rosso (uscite, avvisi).
  Importi sempre col segno (+85,00 / −120,00). Modalità scura automatica.
- Componenti ripetuti in frammenti Thymeleaf (`componenti.html`).
- PWA: `static/manifest.webmanifest` (pubblico, tipo `application/manifest+json` impostato da
  `web/TipiFile`), icone col logo in `static/img/` (`icon-180` apple-touch, `icon-192`/`icon-512`,
  `icon-maskable-512` = logo ridotto all'80% per il ritaglio di Android). Ancora niente service worker (offline: punto 5).
- Pagina dei conti (`/cassa/conti`): Cassa e Conto corrente visti **insieme**. In alto il totale
  della Pro Loco e sotto il saldo di ogni conto visibile, i pulsanti Spesa / Entrata / Giroconto, l'avviso delle spese senza
  giustificativo, gli ultimi 10 movimenti. Il conto si sceglie **nel form**
  (`/cassa/conti/{spesa|entrata|giroconto}`, tra quelli di cui si ha il permesso; con uno solo
  non si sceglie); il giroconto si sceglie come "da → a" (campo `direzione`).
- Movimenti (`/cassa/conti/movimenti`): un solo elenco per mese (dal primo saldo iniziale al mese
  corrente) con i totali, raggruppati per giorno, filtro Tutti / un conto (`?conto=`). Visti
  insieme, un giroconto tra due conti mostrati è una riga sola "Cassa → Banca" e non cambia il
  saldo. `/cassa/conti/{id}` (vecchio indirizzo) rimanda all'elenco filtrato.
- Punto incontro: stessa navigazione per mese, una riga per serata
  (banconote e monete contate, incasso) che si apre sui dettagli (a inizio serata, portato in
  cassa, rimasto nel cassetto). Banconote e monete comprendono il fondo di partenza: l'incasso
  c'è solo come totale.
- Niente paginazione numerata.

## Roadmap

1. ADESSO: scaffold, Flyway V1-V4, login form, registrazione movimenti, saldi,
   conteggio di chiusura, deploy su staging. Obiettivo: registrare l'incasso di una serata dal telefono.
2. Storni, giustificativi con foto, remember me, inviti via email.
3. Produzione, backup su R2, nameserver su Cloudflare. Avvio ufficiale: 1° gennaio 2027.
4. Poi: soci e tesseramenti, chiusura esercizio, voce Modello D sulle categorie.
5. Poi: PWA (Workbox, coda offline con IndexedDB), passkey, notifiche push,
   documenti e verbali con PDF (Thymeleaf + OpenHTMLtoPDF `io.github.openhtmltopdf`).
