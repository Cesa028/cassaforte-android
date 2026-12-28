"""Un «PC» vero (transfer.py e vault.py dell'app per Windows, su una cartella temporanea) che conferma da solo il codice.

  transfer_helper.py <desktop_dir> <file> <master>   crea l'archivio se manca, stampa la porta e poi un evento per riga
"""
import os
import sys

sys.stdout.reconfigure(encoding="utf-8", line_buffering=True)
desktop, path, master = sys.argv[1:4]
sys.path.insert(0, desktop)
from transfer import Transfer  # noqa: E402
from vault import Vault, new_entry  # noqa: E402

v = Vault(path)
if v.exists:
    v.unlock(master)
else:
    v.create(master)
    v.add(new_entry(title="Dal PC", username="u", password="p"))


def event(kind, *args):
    if kind == "code":
        print("code", args[0].code)
        args[0].confirm()
    elif kind == "done":
        print("done", args[1], "|".join(e["title"] for e in v.entries))
    elif kind == "failed":
        print("failed", args[0])


t = Transfer("PC di prova", True, v.file_bytes, v.replace_with, event)
print("port", t.port)
sys.stdin.read()                 # resta aperto finché il test non chiude
os._exit(0)
