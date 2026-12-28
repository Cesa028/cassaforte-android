# Cassaforte per Android

Gestore di password e carte per Android: cifrato, **solo sul tuo telefono**, nessun account e nessun cloud.
Usa lo **stesso file archivio** di [Cassaforte per Windows](https://github.com/Cesa028/cassaforte): `cassaforte.vault` si apre su entrambi, con la stessa master password.

## Cosa fa
- Sblocco con **master password** e, se vuoi, con **impronta o volto** (la password resta cifrata nel Keystore di Android).
- Elenco con **ricerca** e **categorie**; i siti con più account sono una **cartella espandibile**.
- Dettaglio con **copia** di utente, password e **codici di recupero** (segnabili come usati).
- **Interfaccia in stile iOS** (dalla 1.3.0): barra a schede in basso (Password, Carte, Generatore, Impostazioni), titoli grandi, liste raggruppate, tema chiaro e scuro.
- **Effetto vetro** (dalla 1.4.0, Android 12+): barra a schede sfocata con leggera lente sui bordi, pannelli e pulsanti traslucidi con bordo di luce. Si spegne in Impostazioni › Aspetto (colori pieni) e si spegne da solo con il «testo ad alto contrasto» di Android.
- **Carte** di credito, di debito e bancomat (dalla 1.1.0, come Cassaforte per Windows 1.6): numero, intestatario, scadenza, CVC, PIN e Key6. Dalla 1.3.0 hanno una scheda tutta loro, **Carte**, dove sono disegnate una sotto l'altra come in Wallet; nel dettaglio la carta è disegnata con il numero nascosto salvo le ultime 4 cifre, e numero, CVC, PIN e Key6 si mostrano con l'occhio. La ricerca trova nome, intestatario, banca e tipo, **mai il numero**.
- Aggiungi (password o carta), modifica, elimina (con *Annulla*), preferiti, **generatore** di password con indicatore di robustezza.
- **Blocco automatico** (inattività e uscita dall'app); **appunti svuotati dopo 30 s** e marcati come sensibili; **niente screenshot** né anteprime nelle app recenti; nessuna finestra di altre app sopra la Cassaforte. Importare un archivio chiede conferma e quello sostituito resta ripristinabile.
- **Importa / esporta / backup** con il selettore file di Android. Il file è sempre cifrato.
- **Trasferisci tra dispositivi** (dalla 1.5.0, Impostazioni › Archivio): apri la stessa schermata sul PC o sull'altro telefono nella stessa rete, scegli il dispositivo e conferma lo stesso codice su tutti e due. Chi riceve decide se **aggiungere solo le novità** (tra due password diverse resta la più recente) o **sostituire tutto**.
- **Password dimenticata?** si riapre con la **chiave di recupero** (30 caratteri, mostrata una sola volta alla creazione).
- **Icone dei siti**: scaricate dal sito stesso (solo HTTPS, solo indirizzi pubblici) e salvate cifrate dentro l'archivio. Si disattivano nelle Impostazioni.
- Tema chiaro e scuro (segue il sistema), in italiano, accessibile con TalkBack.
- Nessuna analisi d'uso. Rete solo per le icone, per il trasferimento tra dispositivi (quando lo apri tu) e per cercare aggiornamenti su GitHub (a ogni apertura, con notifica se c'è una versione nuova; si disattiva nelle Impostazioni).

## Installazione
1. Scarica `Cassaforte-X.Y.Z.apk` dalla [pagina delle release](https://github.com/Cesa028/cassaforte-android/releases) e controlla l'impronta SHA-256 riportata accanto al file.
2. Aprilo dal telefono e consenti l'installazione da questa fonte quando Android lo chiede.
3. Per portare l'archivio dal PC: *Ricevi da un altro dispositivo*, con il PC nella stessa rete. In alternativa copia `cassaforte.vault` sul telefono, poi *Importa l'archivio dal PC* (o Impostazioni › Archivio › Importa).

**Dalla 1.4.1 o precedenti alla 1.5.0** (una volta sola): la chiave di firma è cambiata, quindi *Scarica e installa* non riesce e l'app va reinstallata. **Disinstallarla cancella l'archivio dal telefono**, quindi:
1. Impostazioni › Archivio › *Esporta l'archivio*, in una cartella come Download, e copialo anche fuori dal telefono.
2. Controlla che la copia si apra con la tua master password (per esempio con Cassaforte per Windows).
3. Disinstalla Cassaforte, installa `Cassaforte-1.5.0.apk`, poi *Importa da un file*.

Impronta SHA-256 del certificato di firma dalla 1.5.0: `18aa5713655dbec5ab3fc6c292b0373f21edc73ebee9983227849a4e57cc2a86`

Aggiornamenti (come su Windows): a ogni apertura l'app controlla le release su GitHub (al massimo una volta ogni 5 minuti) e, se c'è una versione nuova, mostra un avviso e una **notifica**; toccandola si apre *Informazioni*, dove *Scarica e installa* scarica l'APK, verifica HTTPS, nome file atteso e SHA-256, poi passa il file all'installer di Android (che accetta solo APK firmati con la stessa chiave).

## Compatibilità con il desktop
Formato 2: JSON `{format, app, wraps:{master, recovery}, nonce, data}`. Chiave dati casuale da 256 bit avvolta con AES-256-GCM da una chiave derivata con scrypt (N=2^16, r=8, p=1, sale da 16 byte) dalla master password e dalla chiave di recupero; dati cifrati con AES-256-GCM. I test aprono archivi creati dal vero `vault.py` del desktop e viceversa, e confrontano le voci campo per campo. Le carte sono voci con `kind: "card"`, `accounts: []` e un oggetto `card` `{type, bank, number, holder, expiry, cvc, key6, pin}` (`type`: `credit`, `debit` o `bancomat`); le voci senza `kind` sono password. I campi sconosciuti scritti da versioni future vengono conservati, anche dentro `card`.

## Sviluppo
Serve JDK 17+ e l'Android SDK (piattaforma 35). Nessun IDE obbligatorio.
```
./gradlew testDebugUnitTest      # test (compatibilità col desktop inclusa)
./gradlew assembleDebug          # APK di prova (schermate consentite: solo debug)
./gradlew assembleRelease        # APK firmato (serve il keystore, vedi sotto)
```
I test di compatibilità «dal vivo» usano il sorgente del desktop in `C:\progetti\Cassaforte` (o la cartella in `CASSAFORTE_DESKTOP`) e Python con `cryptography`; senza di essi restano comunque i test sull'archivio d'esempio committato (dati finti).

**Firma**: il keystore NON è nel repository. Il build legge `~/.cassaforte-android/keystore.properties` (o il percorso in `CASSAFORTE_KEYSTORE_PROPS`) con `storeFile`, `storePassword`, `keyAlias`, `keyPassword`. Conserva il keystore e fanne un backup: se lo perdi non potrai più pubblicare aggiornamenti installabili sopra le versioni esistenti.

## Licenza
© 2026 Cesa028 — Licenza MIT (`LICENSE.txt`). Componenti di terze parti: `licenses/THIRD-PARTY-NOTICES.txt`.
