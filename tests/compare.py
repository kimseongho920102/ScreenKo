import os,time,runpy,json,sys
from pathlib import Path
t=time.perf_counter
start=t()
e=runpy.run_path(sys.argv[1])
im=e["Image"].open(os.environ["SAMPLE"]).convert("RGB")
a=t()
s=e['recognize'](im,'jpn')
b=t()
ko=e['translate'](s,'jpn')
c=t()
info=dict(load=a-start,ocr=b-a,translation=c-b,total=c-start)
print(info,s,ko,sep='\n')
Path(sys.argv[2]).write_text(json.dumps(dict(info=info,source=s,translation=ko),ensure_ascii=False,indent=2),encoding='utf8')
