"""Konkan after dark: the day's two layers under a moon. The sun's ring turns to moonlight, the lighthouse and the windows light up."""
import numpy as np
from PIL import Image, ImageDraw, ImageFilter
import colorsys
S='/tmp/claude-0/s/437461141179/scratchpad'; R='/home/user/Car-Interface/app/src/main/res/drawable-nodpi'
def load(n):
    return np.asarray(Image.open(f'{S}/art/_big_konkan_{n}.png').convert('RGBA')).astype(float)/255
def parts(a):
    rgb=a[...,:3]; mx=rgb.max(-1); mn=rgb.min(-1); sat=(mx-mn)/np.maximum(mx,1e-4); lum=rgb@[.2126,.7152,.0722]
    d=np.maximum(mx-mn,1e-4); r,g,b=rgb[...,0],rgb[...,1],rgb[...,2]
    h=np.where(mx==r,((g-b)/d)%6,np.where(mx==g,(b-r)/d+2,(r-g)/d+4))*60
    return rgb,sat,lum,h
def smooth(x,a,b): t=np.clip((x-a)/(b-a),0,1); return t*t*(3-2*t)
def out(rgb,alpha,n,q=88):
    im=np.dstack([np.clip(rgb,0,1),alpha]); im=Image.fromarray((im*255).round().astype('uint8'),'RGBA')
    im=im.resize((1600,1000),3) if im.size!=(1600,1000) else im
    if n=='back': im=im.convert('RGB')
    im.save(f'{R}/kk_{n}_night.webp',quality=q,method=6); return im
# --- behind
a=load('back'); rgb,sat,lum,h=parts(a); H,W=lum.shape; k=W/1600
c=(lum**1.35)[...,None]
night=np.array([.038,.090,.150])+c*np.array([.070,.130,.175])                 # beige sky and sea -> ink blue
warm=smooth(sat,.45,.7)*(h<40)                                                   # laterite: still red, just
night=night*(1-warm[...,None])+(rgb*np.array([.34,.30,.42]))*warm[...,None]
sun=smooth(sat,.45,.68)*smooth(h,36,41)*(1-smooth(h,54,60))*smooth(lum,.42,.6)
yy,xx=np.mgrid[0:H,0:W]; X=xx/k*.8; Y=yy/k*.8                                    # design px
ring=smooth(np.hypot(X-974,Y-254),193,197)*(1-smooth(np.hypot(X-974,Y-254),250,262)); sun=sun*ring
night=night*(1-sun[...,None])+(np.array([.80,.85,.80])*(.55+.45*lum[...,None]))*sun[...,None]
halo=np.clip(1-(np.hypot(X-974,Y-254)-200)/330,0,1)**2.2*(np.hypot(X-974,Y-254)>190)
night+=halo[...,None]*np.array([.10,.15,.16])
# the lighthouse beam and its lamp
L=Image.new('L',(W,H),0); d=ImageDraw.Draw(L); q=lambda x,y:(x/.8*k,y/.8*k); lx,ly=LAMP=(659.5,68.5)
d.polygon([q(lx,ly-2),q(200,-60),q(120,70),q(lx,ly+2)],fill=150)
beam=np.asarray(L.filter(ImageFilter.GaussianBlur(9*k))).astype(float)/255*np.clip(1-(lx-X)/520,0,1)**1.2*(X<lx+2)
night+=beam[...,None]*np.array([.62,.58,.38])
lamp=np.exp(-(np.hypot(X-lx,Y-ly)/7)**2); night+=lamp[...,None]*np.array([1,.86,.5])+np.exp(-(np.hypot(X-lx,Y-ly)/30)**2)[...,None]*np.array([.4,.33,.16])
B=out(night,np.ones_like(lum),'back')
# --- before it: the bird by moonlight from the dial's side
a=load('fore'); rgb,sat,lum,h=parts(a)
moon=np.array([.055,.100,.160])*(1-lum[...,None])*.6+(lum**1.12)[...,None]*np.array([.62,.74,.80])
side=np.clip((X-230)/560,.0,1)[...,None]*.30+.74; moon*=side
col=np.maximum(smooth(sat,.30,.62),smooth(sat,.10,.30)*(h>14)*(h<62)*(Y>370))[...,None]; keep=rgb*np.array([.58,.52,.60])*side
n=moon*(1-col)+keep*col
eye=np.exp(-((X-614)**2+(Y-240)**2)/17**2)*smooth(sat,.5,.75)*(h<62)
n=n*(1-eye[...,None])+np.clip(rgb*1.12,0,1)*eye[...,None]
F=out(n,a[...,3],'fore')
B=B.convert('RGBA'); B.alpha_composite(F); B.convert('RGB').save(f'{S}/kknight.png'); print(lum.shape)
