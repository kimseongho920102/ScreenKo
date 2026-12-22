import json,sys,unicodedata
from pathlib import Path

def normalized(text):
    return "".join(c for c in unicodedata.normalize("NFKC",text) if c.isalnum())

def distance(a,b):
    row=list(range(len(b)+1))
    for i,x in enumerate(a,1):
        prev,row=row,[i]
        for j,y in enumerate(b,1):
            row.append(min(prev[j]+1,row[-1]+1,prev[j-1]+(x!=y)))
    return row[-1]

ref=normalized(Path("results/reference.txt").read_text(encoding="utf-8-sig"))
for path in sys.argv[1:]:
    record=json.loads(Path(path).read_text(encoding="utf8"))
    errors=distance(ref,normalized(record["source"]))
    print(path,len(ref),errors,round(errors/len(ref)*100,2),record["info"])
