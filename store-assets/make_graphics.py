import re
from PIL import Image, ImageDraw, ImageFont
PATH="M12,1L3,5v6c0,5.55 3.84,10.74 9,12 5.16,-1.26 9,-6.45 9,-12V5L12,1zM10,17l-4,-4 1.41,-1.41L10,14.17l6.59,-6.59L18,9l-8,8z"
def parse(d):
    toks=re.findall(r'[A-Za-z]|-?\d*\.?\d+',d); i=0; cmd=None; subs=[]; cur=[]; x=y=0
    def num():
        nonlocal i; v=float(toks[i]); i+=1; return v
    while i<len(toks):
        if re.match('[A-Za-z]',toks[i]): cmd=toks[i]; i+=1
        if cmd in 'zZ':
            subs.append(cur); cur=[]; continue
        if cmd=='M': x,y=num(),num(); cur=[(x,y)]; cmd='L'
        elif cmd=='L': x,y=num(),num(); cur.append((x,y))
        elif cmd=='l': x+=num(); y+=num(); cur.append((x,y))
        elif cmd=='v': y+=num(); cur.append((x,y))
        elif cmd=='V': y=num(); cur.append((x,y))
        elif cmd=='c':
            p=[num() for _ in range(6)]; x0,y0=x,y
            c1=(x0+p[0],y0+p[1]); c2=(x0+p[2],y0+p[3]); e=(x0+p[4],y0+p[5])
            for k in range(1,25):
                t=k/24; mt=1-t
                cur.append((mt**3*x0+3*mt*mt*t*c1[0]+3*mt*t*t*c2[0]+t**3*e[0], mt**3*y0+3*mt*mt*t*c1[1]+3*mt*t*t*c2[1]+t**3*e[1]))
            x,y=e
    return subs
SUBS=parse(PATH)
def shield(size, color_bg):
    # returns RGBA shield of given px size (24-unit viewport), check knocked out
    S=4; im=Image.new('L',(size*S,size*S),0); d=ImageDraw.Draw(im); k=size*S/24
    d.polygon([(a*k,b*k) for a,b in SUBS[0]],fill=255); d.polygon([(a*k,b*k) for a,b in SUBS[1]],fill=0)
    m=im.resize((size,size),Image.LANCZOS); out=Image.new('RGBA',(size,size),(255,255,255,0)); out.putalpha(m)
    w=Image.new('RGBA',(size,size),(255,255,255,255)); w.putalpha(m); return w
ORANGE=(0xF3,0x80,0x20)
# Icon 512: full-bleed square, shield at adaptive-icon scale (60/108)
ic=Image.new('RGB',(512,512),ORANGE); s=round(512*60/108); sh=shield(s,ORANGE)
ic.paste(sh,((512-s)//2,(512-s)//2),sh); ic.save('icon-512.png')
# Feature graphic 1024x500
fg=Image.new('RGB',(1024,500)); px=fg.load()
a=(0xF6,0x9A,0x3C); b=(0xE0,0x60,0x10)
for X in range(1024):
    for Y in range(500):
        t=(X/1024*0.7+Y/500*0.3); px[X,Y]=tuple(int(a[i]+(b[i]-a[i])*t) for i in range(3))
sh=shield(300,ORANGE); fg.paste(sh,(70,100),sh)
d=ImageDraw.Draw(fg)
bold=ImageFont.truetype('C:/Windows/Fonts/segoeuib.ttf',92); reg=ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf',38)
d.text((420,135),"DNS Switch",font=bold,fill='white')
d.text((424,262),"Cloudflare 1.1.1.1 or your",font=reg,fill='white')
d.text((424,310),"network default, one tap away",font=reg,fill='white')
fg.save('feature-graphic-1024x500.png')
