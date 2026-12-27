import json,math,gzip,urllib.request,urllib.parse,concurrent.futures as cf,collections
UA={'User-Agent':'AvtoJournal-Android (size check)','Accept-Encoding':'gzip'}
B='https://tiles.openfreemap.org'
def get(u):
    try:
        with urllib.request.urlopen(urllib.request.Request(u,headers=UA),timeout=30) as r: return r.status,r.read(),dict(r.headers)
    except urllib.error.HTTPError as e: return e.code,b'',dict(e.headers)
def un(b): return gzip.decompress(b) if b[:2]==b'\x1f\x8b' else b
tj=None
for st in ('liberty','dark'):
    c,b,h=get(f'{B}/styles/{st}'); s=json.loads(un(b))
    print(st,c,len(un(b)),'sprite',s.get('sprite'),'glyphs',s.get('glyphs'),'sources',json.dumps(s['sources'])[:600])
    fonts=set()
    def walk(x):
        if isinstance(x,list):
            if x and all(isinstance(i,str) and 'Sans' in i for i in x): fonts.add(','.join(x))
            for i in x: walk(i)
        elif isinstance(x,dict):
            for i in x.values(): walk(i)
    walk(s['layers']); print('  fonts',fonts)
    print('  textfield', [l['layout'].get('text-field') for l in s['layers'] if 'text-field' in l.get('layout',{})][:6])
    for f in sorted(fonts):
        for r in ('0-255','1024-1279'):
            u=s['glyphs'].replace('{fontstack}',urllib.parse.quote(f)).replace('{range}',r); c,b,h=get(u); print('  ',c,len(b),u)
    if s.get('sprite'):
        sp=s['sprite'] if isinstance(s['sprite'],str) else s['sprite'][0]['url']
        for e in ('.json','.png','@2x.json','@2x.png'): c,b,h=get(sp+e); print('  sprite',e,c,len(b))
c,b,h=get(B+'/planet'); tj=json.loads(un(b)); print('tilejson',tj['tiles'],tj.get('minzoom'),tj.get('maxzoom'),{k:v for k,v in h.items() if k.lower() in('cache-control','expires','etag')})
T=tj['tiles'][0]
def rng(la,lo,km,z):
    dla=km/111.32; dlo=km/(111.32*math.cos(math.radians(la))); n=2**z
    X=lambda l:int((l+180)/360*n); Y=lambda a:int((1-math.asinh(math.tan(math.radians(a)))/math.pi)/2*n)
    return [(z,x,y) for x in range(X(lo-dlo),X(lo+dlo)+1) for y in range(Y(la+dla),Y(la-dla)+1)]
def run(name,la,lo,km,zs,step=1):
    tot=cnt=0; codes=collections.Counter(); by={}
    ts=[t for z in zs for t in rng(la,lo,km,z)][::step]
    with cf.ThreadPoolExecutor(4) as ex:
        for t,(c,b,h) in zip(ts,ex.map(lambda t:get(T.format(z=t[0],x=t[1],y=t[2])),ts)):
            codes[c]+=1; tot+=len(b); cnt+=1; by[t[0]]=by.get(t[0],0)+len(b)
    print(name,km,'км: штук',cnt,'МБ',round(tot*step/1e6,2),dict(codes),{z:round(v/1e3) for z,v in by.items()},flush=True)
run('Izmail',45.3517,28.8365,30,range(0,15))
run('Izmail',45.3517,28.8365,10,range(14,15))
run('Kyiv выборка 1/12',50.4501,30.5234,30,range(12,15),12)
c,b,h=get(T.format(z=14,x=0,y=0)); print('пустой',c,len(b)); print({k:v for k,v in h.items()})
