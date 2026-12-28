"""merge_helper.py <desktop_dir> <in.json> <out.json>: unisce ogni coppia di elenchi di voci con il vero merge.py."""
import json
import os
import sys
import tempfile

os.environ["CASSAFORTE_HOME"] = tempfile.mkdtemp(prefix="cassaforte-test-")      # common.py non tocca la cartella vera
sys.path.insert(0, sys.argv[1])
from merge import merge_entries  # noqa: E402

with open(sys.argv[2], encoding="utf-8") as f:
    cases = json.load(f)
with open(sys.argv[3], "w", encoding="utf-8") as f:
    json.dump([merge_entries(a, b) for a, b in cases], f)
