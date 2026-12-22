import runpy,os,time
from pathlib import Path
t=time.perf_counter
a=t()
e=runpy.run_path("dist/ScreenKo/engine.py")
for lang,sample,font in [('jpn','今日はいい天気です。','msgothic.ttc'),('jpn','駅はどこですか？','msgothic.ttc'),('eng','Where is the train station?', 'arial.ttf'),('eng','See you tomorrow.', 'arial.ttf')]:
    im=e['Image'].new('RGB',(480,65),'#202020')
    e['ImageDraw'].Draw(im).text((16,10),sample,font=e['ImageFont'].truetype('C:/Windows/Fonts/'+font,29),fill='white')
    b=t()
    source=e['recognize'](im,lang)
    c=t()
    ko=e['translate'](source,lang)
    d=t()
    print(os.getenv('SCREENKO_PROFILE','normal'),source,ko,round(c-b,2),round(d-c,2),round(d-b,2),flush=True)
    assert source and any('가'<=x<='힣' for x in ko)


