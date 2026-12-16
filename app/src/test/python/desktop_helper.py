"""Aiuto per i test di compatibilità: usa il VERO vault.py dell'app per Windows, solo su cartelle temporanee e dati finti.

  make  <desktop_dir> <file> <master>   crea un archivio finto e stampa {recovery_key, entries, icons} in JSON
  check <desktop_dir> <file> <master>   apre un archivio con vault.py e stampa {recovery_key, entries, icons} in JSON
  checkrk <desktop_dir> <file> <rk> <nuova_master>  recupero con chiave di recupero (modifica il file!)
"""
import json
import os
import sys

sys.stdout.reconfigure(encoding="utf-8")
desktop, cmd = sys.argv[2], sys.argv[1]


def arg(i):
    """Un argomento che inizia con @ è il percorso di un file UTF-8 con il valore (per password non ASCII)."""
    a = sys.argv[i]
    return open(a[1:], encoding="utf-8").read() if a.startswith("@") else a

sys.path.insert(0, desktop)
from vault import Vault, new_entry, new_account, new_card  # noqa: E402


def dump(v):
    return json.dumps({"recovery_key": v.recovery_key, "entries": v.entries, "icons": v.icons}, ensure_ascii=False)


if cmd == "make":
    path, master = sys.argv[3], arg(4)
    v = Vault(path)
    v.create(master)
    v.add(new_entry(title="Esempio Banca", url="https://banca.example", category="Banca", fav=True, notes="Note con àccènti e 日本語 €",
                    accounts=[new_account(label="Personale", username="mario.rossi", password="P@ss-è-1",
                                          codes=[dict(code="1111-2222", used=False), dict(code="3333-4444", used=True)]),
                              new_account(label="Aziendale", username="mario@azienda.example", password="Altra/Pass\"1")]))
    v.add(new_entry(title="Sito singolo", url="https://singolo.example", username="utente", password="pw-singola"))
    # carta finta (numero di prova Visa, mai una carta vera); i campi "futuro_*" simulano versioni successive
    card = new_card(type="debit", bank="Banca Finta", number="4111111111111111", holder="Mario Rossi",
                    expiry="09/28", cvc="123", key6="654321", pin="24680")
    card["futuro_carta"] = "da conservare"
    v.add(new_entry(kind="card", title="Carta di debito •••• 1111", notes="carta finta", fav=True, accounts=[], card=card,
                    futuro_voce={"x": 1}))
    v.icons["banca.example"] = dict(png="iVBORw0KGgo=", t=1700000000)
    v.save()
    print(dump(v))
elif cmd == "check":
    v = Vault(sys.argv[3])
    v.unlock(arg(4))
    print(dump(v))
elif cmd == "checkrk":
    v = Vault(sys.argv[3])
    v.reset_with_recovery(arg(4), arg(5))
    print(dump(v))
