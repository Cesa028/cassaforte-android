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
- **Rete**: solo (1) icone dei siti, scaricate dal sito stesso, solo HTTPS, solo indirizzi pubblici anche dopo i reindirizzamenti (controllo uno per uno), dimensioni massime, immagine sempre ridecodificata e ridotta a PNG 64 px, salvate **dentro l'archivio cifrato**; (2) controllo aggiornamenti su `api.github.com` a ogni apertura (al massimo ogni 5 minuti), con User-Agent fisso e senza dati dell'utente. La notifica che ne deriva contiene solo il numero di versione, mai dati dell'archivio; il permesso per le notifiche (Android 13+) serve solo a questo. Nessuna analisi d'uso. Il traffico in chiaro è vietato dalla configurazione di rete.

## Aggiornamenti
Si accetta solo una release più recente (mai un downgrade), non bozza né pre-release, con un file chiamato esattamente `Cassaforte-X.Y.Z.apk` all'indirizzo atteso di `github.com/Cesa028/cassaforte-android`. Reindirizzamenti solo verso HTTPS su host di GitHub. Prima di passare il file all'installer si controllano dimensione e SHA-256 pubblicati da GitHub. Android verifica inoltre che la firma coincida con quella dell'app installata.

**Limite noto:** la fiducia poggia su HTTPS, sull'account GitHub `Cesa028` e sul keystore di firma. Chi prendesse il controllo dell'account *e* del keystore potrebbe pubblicare un aggiornamento malevolo. Proteggi l'account con l'autenticazione a due fattori e conserva il keystore fuori dal repository.

## Limiti noti (cosa Cassaforte non può fare)
- Non protegge da un telefono già compromesso (malware con accessibilità, root, accesso alla memoria).
- Kotlin/JVM non permette di azzerare con certezza le stringhe: master password e password aperte possono restare in RAM fino al riuso della memoria.
- Gli appunti si svuotano con un timer dell'app: se Android chiude il processo prima dei 30 s, il timer non scatta e il testo resta finché non lo sostituisci. Gestori degli appunti di terze parti (tastiere, cronologie dei produttori) possono ignorare il flag «sensibile».
- Un file esportato o un backup restano cifrati con la master password di quel momento; chi ha il file e la password (o la chiave di recupero) apre tutto.
- Archivi del formato 1 (molto vecchi) vanno prima aperti con Cassaforte per Windows, che li aggiorna.

## Segnalare un problema
Apri una segnalazione privata su GitHub (Security › Report a vulnerability) oppure una issue per bug non sensibili.
