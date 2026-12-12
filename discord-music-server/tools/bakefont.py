# Bakes the Inter font into small anti-aliased glyph data for the tab pictures.
# Usage: python3 tools/bakefont.py [font folder]   (needs Pillow; writes tools/font.b64, then run node tools/build.mjs)
import struct, zlib, base64, sys, os
from PIL import Image, ImageDraw, ImageFont
D=(sys.argv[1] if len(sys.argv)>1 else '/usr/share/fonts/opentype/inter')+'/'
FONTS=[ # name, file, px, charset
 ('fret','Inter-Bold.otf',21,None),
 ('body','Inter-Medium.otf',16,None),
 ('bold','Inter-Bold.otf',16,None),
 ('small','Inter-Medium.otf',13,None),
 ('title','Inter-ExtraBold.otf',34,None),
 ('huge','Inter-ExtraBold.otf',52,list(' ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789&!?-/.')),
]
latin=[chr(c) for c in range(32,127)]+[chr(c) for c in range(0xC0,0x100)]+list('·•–—’‘“”…♯♭½×°')
out=bytearray()
out+=struct.pack('<B',len(FONTS))
for name,f,px,cs in FONTS:
    font=ImageFont.truetype(D+f,px)
    asc,desc=font.getmetrics()
    chars=[c for c in (cs or latin)]
    recs=bytearray()
    n=0
    for ch in chars:
        try:
            l,t,r,b=font.getbbox(ch,anchor='ls')
        except Exception: continue
        adv=round(font.getlength(ch))
        w,h=max(0,r-l),max(0,b-t)
        if ch!=' ' and (w==0 or h==0):
            continue
        img=Image.new('L',(max(w,1),max(h,1)),0)
        ImageDraw.Draw(img).text((-l,-t),ch,font=font,fill=255,anchor='ls')
        px_=img.tobytes()
        nib=bytearray((w*h+1)//2)
        for k in range(w*h):
            v=(px_[k]*15+127)//255
            if k&1: nib[k>>1]|=v<<4
            else: nib[k>>1]|=v
        recs+=struct.pack('<HBBbbB',ord(ch),w,h,l,t,adv)+nib
        n+=1
    nm=name.encode()
    out+=struct.pack('<B',len(nm))+nm+struct.pack('<BBBH',px,asc,desc,n)+recs
    print(name,n,len(recs),file=sys.stderr)
comp=zlib.compress(bytes(out),9)[2:-4]  # raw deflate
b=base64.b64encode(comp).decode()
print(len(out),len(comp),len(b),file=sys.stderr)
open(os.path.join(os.path.dirname(os.path.abspath(__file__)),'font.b64'),'w').write(b)
