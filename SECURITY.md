# Sicurezza di Cassaforte per Android

## Come funziona
- **Cifratura**: AES-256-GCM (autenticata: qualsiasi modifica al file viene rilevata). Stesso formato 2 dell'app per Windows.
- **Chiavi**: una chiave dati casuale da 256 bit cifra l'archivio. Questa chiave è a sua volta cifrata due volte: con la master password e con la chiave di recupero (scrypt N=2^16, r=8, p=1, sale casuale da 16 byte ciascuna; scrypt è implementato in codice proprio e verificato con i vettori di prova dell'RFC 7914 e con archivi del desktop). Né la master password né la chiave dati sono scritte su disco. Cambiare master o chiave di recupero rigenera la chiave dati.
- **Parametri del file**: N potenza di 2 tra 2^14 e 2^18, r 1–8, p 1–2, sale ≥ 8 byte; un file manipolato con valori diversi viene rifiutato (non può esaurire la memoria).
- **Dati**: restano nella memoria privata dell'app (`filesDir`). `allowBackup=false` e regole di estrazione vuote: **nessuna copia nel cloud di Google né trasferimento automatico** del file. Nessun account.
- **Carte**: numero, CVC, PIN e Key6 stanno nell'archivio cifrato come le password; non sono mai scritti nei log (anche la rappresentazione testuale degli oggetti in memoria è mascherata) e il numero non è usato dalla ricerca. Nel dettaglio sono nascosti finché non premi l'occhio; il disegno della carta mostra solo le ultime 4 cifre.
- **Appunti**: ciò che copi (anche numero, CVC e PIN delle carte) è marcato come sensibile (Android 13+ non lo mostra nelle anteprime) e viene svuotato dopo 30 s (configurabile) e al blocco.
- **Schermo**: `FLAG_SECURE`: niente screenshot, niente registrazione dello schermo, niente anteprima nelle app recenti (solo le build di debug, usate per sviluppo, lo disattivano).
- **Blocco**: per inattività e quando esci dall'app (subito o dopo un tempo a scelta). Alla chiusura la chiave in memoria viene azzerata (best effort).
- **Sblocco biometrico (facoltativo, impronta o volto)**: la master password è cifrata con una chiave AES-GCM dello Android Keystore (mai esportabile). Il livello dipende dal telefono:
  - **Biometria forte** (impronta e i sistemi di riconoscimento del volto certificati «Classe 3»): la chiave è legata all'autenticazione, Android la sblocca solo dopo un riconoscimento riuscito ed è invalidata se cambi impronte o volti registrati. È la protezione piena.
  - **Biometria debole** (molti sblocchi col volto basati sulla sola fotocamera, «Classe 2»): Android non consente di legare la chiave a questi sensori. La chiave resta nel Keystore, ma il controllo del volto è fatto dall'app: protegge da chi prende in mano il telefono sbloccato, non da un telefono con root o malware.
  
  Se il telefono ha sia l'impronta sia il volto puoi scegliere: con «impronta» si usa la protezione piena; con «volto» si accetta anche la biometria debole, quindi vale il secondo caso. Lo sblocco col volto compare solo se il telefono lo mette a disposizione delle app. Se disattivi la funzione, il blob viene cancellato. Dopo il riconoscimento l'app verifica comunque la master password con scrypt, quindi impiega lo stesso tempo dello sblocco con password.
- **Rete**: solo (1) icone dei siti, scaricate dal sito stesso, solo HTTPS, solo indirizzi pubblici anche dopo i reindirizzamenti (controllo uno per uno), dimensioni massime, immagine sempre ridecodificata e ridotta a PNG 64 px, salvate **dentro l'archivio cifrato**; (2) trasferimento tra dispositivi, solo nella rete locale e solo a schermata aperta (vedi sotto); (3) controllo aggiornamenti su `api.github.com` a ogni apertura (al massimo ogni 5 minuti), con User-Agent fisso e senza dati dell'utente. La notifica che ne deriva contiene solo il numero di versione, mai dati dell'archivio; il permesso per le notifiche (Android 13+) serve solo a questo. Nessuna analisi d'uso. Il traffico in chiaro è vietato dalla configurazione di rete.

- **Sovrapposizioni (tapjacking)**: da Android 12 l'app nasconde le finestre di altre app sopra di sé (`HIDE_OVERLAY_WINDOWS`); sulle versioni precedenti scarta i tocchi coperti da un'altra finestra.
- **Effetto vetro (1.4)**: è solo grafica. La sfocatura della barra lavora su ciò che l'app ha già disegnato nella sua finestra, senza copie su disco; `FLAG_SECURE` resta invariato.

## Trasferimento tra dispositivi (1.5.0)

- Il dispositivo si annuncia in rete e accetta collegamenti **solo mentre la schermata «Trasferisci tra dispositivi» è aperta**, e solo da indirizzi della rete locale. In quel momento chi è nella stessa rete vede il nome del dispositivo e se ha un archivio.
- Chiavi usa e getta (ECDH P-384) e AES-256-GCM. Il codice a 6 cifre uguale sui due schermi esclude che qualcuno sia in mezzo: **se è diverso, annulla**. Senza la conferma su tutti e due i dispositivi non parte niente.
- L'archivio viaggia comunque già cifrato con la sua master password, che non viene mai inviata.
- Quello di prima resta in `cassaforte.vault.replaced`, cifrato con la master password di allora, anche se poi la cambi. Viene sovrascritto dal trasferimento successivo.
- Unendo due archivi, una voce eliminata su un solo dispositivo ritorna. Protocollo e regole: [docs/trasferimento.md](https://github.com/Cesa028/cassaforte/blob/main/docs/trasferimento.md) nel progetto per Windows.

## Aggiornamenti
Si accetta solo una release più recente (mai un downgrade), non bozza né pre-release, con un file chiamato esattamente `Cassaforte-X.Y.Z.apk` all'indirizzo atteso di `github.com/Cesa028/cassaforte-android`. Reindirizzamenti solo verso HTTPS su host di GitHub. Prima di passare il file all'installer si controllano dimensione e SHA-256 pubblicati da GitHub. Android verifica inoltre che la firma coincida con quella dell'app installata.

**Limite noto:** la fiducia poggia su HTTPS, sull'account GitHub `Cesa028` e sul keystore di firma. Chi prendesse il controllo dell'account *e* del keystore potrebbe pubblicare un aggiornamento malevolo. Proteggi l'account con l'autenticazione a due fattori e conserva il keystore fuori dal repository.

## Limiti noti (cosa Cassaforte non può fare)
- Non protegge da un telefono già compromesso (malware con accessibilità, root, accesso alla memoria).
- Kotlin/JVM non permette di azzerare con certezza le stringhe: master password e password aperte possono restare in RAM fino al riuso della memoria.
- Gli appunti si svuotano con un timer dell'app: se Android chiude il processo prima dei 30 s, il timer non scatta e il testo resta finché non lo sostituisci. Gestori degli appunti di terze parti (tastiere, cronologie dei produttori) possono ignorare il flag «sensibile».
- Un file esportato o un backup restano cifrati con la master password di quel momento; chi ha il file e la password (o la chiave di recupero) apre tutto.
- Archivi del formato 1 (molto vecchi) vanno prima aperti con Cassaforte per Windows, che li aggiorna.

## Revisione di sicurezza 1.4.0 (dicembre 2026)
Revisione completa del codice (crittografia e formato, Keystore e biometria, appunti, log, backup, FileProvider, aggiornamenti, manifest, rete, import/export, memoria). Cosa è emerso e cosa è stato fatto:

| # | Problema | Gravità | Stato |
|---|---|---|---|
| M1 | Il blocco poteva avvenire mentre un salvataggio era in corso su un altro thread: in casi rari si poteva scrivere un archivio senza la chiave cifrata con la master. | Media | **Corretto**: tutte le operazioni dell'archivio sono sotto lo stesso lucchetto; il salvataggio si rifiuta se l'archivio è bloccato. Test di corsa blocco/salvataggio. |
| M2 | «Importa un altro archivio» nella schermata di blocco sostituiva l'archivio senza conferma (chi ha in mano il telefono poteva cancellarlo di fatto). | Media | **Corretto**: serve una conferma e l'archivio sostituito resta da parte, ripristinabile dalla stessa schermata. |
| M3 | Con una finestra di sistema aperta dall'app (selettore file, impostazioni) il blocco automatico si sospendeva senza limite. | Media | **Corretto**: l'uscita è sempre registrata; la tolleranza per le finestre di sistema ha un tetto di 5 minuti. |
| M4 | Su alcuni telefoni l'impronta finiva, senza avviso, sulla chiave non legata alla biometria. | Media | **Corretto**: l'app lo dice al momento dell'attivazione; la chiave non legata è inutilizzabile a telefono bloccato (Android 9+). |
| B1 | Un'icona enorme ma leggera poteva esaurire la memoria in decodifica. | Bassa | **Corretto**: decodifica ridotta (`inSampleSize`) e gestione dell'esaurimento memoria. Test. |
| B2 | Mancavano alcuni prefissi IPv6 che contengono indirizzi IPv4 (NAT64 `64:ff9b::/96`, 6to4 `2002::/16`). | Bassa | **Corretto**, con test. Resta il limite teorico del DNS rebinding tra controllo e connessione (impatto basso: si scaricano solo immagini, ridecodificate). |
| B3 | Alcuni buffer di derivazione (chiave di recupero, stato interno di scrypt, password in byte) non venivano azzerati. | Bassa | **Corretto** (best effort, vedi limiti della JVM). |
| B4 | La rappresentazione testuale di un account conteneva la password (rischio in log o messaggi d'errore). | Bassa | **Corretto**: ora mostra solo l'identificativo. Test. |
| B5 | Nessuna protezione contro le finestre sovrapposte. | Bassa | **Corretto** (vedi sopra). |
| I1 | Messaggi di log di diagnostica anche nella build pubblicata. | Info | **Corretto**: rimossi in compilazione (R8) dalla build release. |
| I2 | Gli APK di aggiornamento scaricati restavano nella cache. | Info | **Corretto**: eliminati all'avvio dopo 24 ore. |

**Non cambiato, di proposito**
- Lo SHA-256 dell'aggiornamento arriva dallo stesso canale dell'APK (GitHub): protegge dagli errori di trasferimento, non da un account compromesso. La garanzia vera è la firma dell'APK, che Android confronta con quella installata.
- Un archivio importato può chiedere fino a ~256 MB di memoria a scrypt (parametri massimi accettati): è un limite voluto per restare compatibili col PC.
- La regola R8 che mantiene tutte le classi dell'app (`-keep`) resta: serve alla compatibilità della serializzazione e non ha effetti sulla sicurezza.
- La tastiera può imparare le parole dei campi non segreti (titolo, utente, note); i campi password usano il tipo «password».

**Verificato e in ordine**: AES-256-GCM con nonce casuale da 96 bit e dati associati distinti per ogni uso; chiave dati casuale ruotata al cambio di master o chiave di recupero; scrypt conforme all'RFC 7914 con limiti sui parametri; chiave di recupero da 150 bit confrontata a tempo costante; ritardo crescente dopo tentativi errati; master di almeno 10 caratteri; biometria forte con `BIOMETRIC_STRONG`, `CryptoObject` e invalidazione al cambio delle impronte; appunti sensibili e svuotati; `FLAG_SECURE`; `allowBackup=false` e nessuna estrazione dati; FileProvider non esportato e limitato a `cache/update`; aggiornamenti solo HTTPS su host GitHub controllati a ogni reindirizzamento, niente downgrade né pre-release, nome e indirizzo esatti, limite di 150 MB, SHA-256 verificato prima di rinominare il file; solo l'attività principale esportata; PendingIntent immutabili; traffico in chiaro e certificati utente non accettati; import con limite di dimensione e validazione prima di scrivere, scrittura atomica; nessun segreto nel repository.

## Segnalare un problema
Apri una segnalazione privata su GitHub (Security › Report a vulnerability) oppure una issue per bug non sensibili.
