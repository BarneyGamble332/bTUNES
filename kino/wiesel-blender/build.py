# Wiesel für den bTUNES-Kino-Modus – Version 2: ein durchgehend modellierter Körper nach dem Vorbild eines Hermelins/Mauswiesels.
# Die Form entsteht aus weich verschmolzenen Muskel- und Knochenformen (Distanzfeld), daraus wird das Netz berechnet.
# Beim Modellieren sind die Arme abgespreizt, damit Achseln und Gewichte sauber werden; danach kommen sie in die Ruhehaltung.
import bpy, math, sys
import numpy as np
from mathutils import Vector, Matrix
from skimage import measure
bpy.ops.wm.read_factory_settings(use_empty=True)
sc=bpy.context.scene
V=Vector
A3=lambda *p:np.array(p,float)
# ---------- Gelenke (Ruhehaltung) ----------
J={'hip':A3(.044,.014,.236),'kn':A3(.080,-.060,.150),'an':A3(.072,.044,.052),'ball':A3(.074,-.038,.018),'toe':A3(.076,-.078,.016),
   'sh':A3(.050,-.030,.625),'el':A3(.090,-.070,.528),'wr':A3(.090,-.128,.470),'pw':A3(.089,-.152,.452)}
mir=lambda p,x:np.array([p[0]*x,p[1],p[2]])
# Arme zum Modellieren abspreizen (Drehung um die Schulter, Achse vorn-hinten)
ABD=math.radians(48)
def rotY(p,c,a):
  q=p-c;ca,sa=math.cos(a),math.sin(a)
  return np.stack([q[...,0]*ca+q[...,2]*sa,q[...,1],-q[...,0]*sa+q[...,2]*ca],-1)+c
def spread(p,x):return rotY(np.asarray(p,float),mir(J['sh'],x),-x*ABD)
def unspread(p,x):return rotY(np.asarray(p,float),mir(J['sh'],x),x*ABD)
# ---------- Distanzfeld ----------
VOX=.0036
lo=A3(-.24,-.235,-.012);hi=A3(.24,.43,.965)
ax=[np.arange(lo[i],hi[i],VOX,dtype=np.float32) for i in range(3)]
G=np.stack(np.meshgrid(*ax,indexing='ij'),-1)
F=np.full(G.shape[:3],1.0,np.float32)
def box(c0,c1,pad):
  a=np.minimum(c0,c1)-pad;b=np.maximum(c0,c1)+pad
  return tuple(slice(max(0,int((a[i]-lo[i])/VOX)),max(1,int((b[i]-lo[i])/VOX)+2)) for i in range(3))
def smin(a,b,k):
  h=np.maximum(k-np.abs(a-b),0)/k;return np.minimum(a,b)-h*h*k*.25
def add(d,sl,k):F[sl]=smin(F[sl],d.astype(np.float32),k)
def cut(d,sl,k):F[sl]=-smin(-F[sl],d.astype(np.float32),k)
def cone(a,b,ra,rb,P,flat=None):
  # Kegelstumpf mit runden Enden; flat=(Richtung,Faktor): in dieser Richtung schmaler/breiter
  a=np.asarray(a,float);b=np.asarray(b,float);ab=b-a;t=np.clip(((P-a)@ab)/max(ab@ab,1e-9),0,1)
  q=P-(a+t[...,None]*ab);r=ra+(rb-ra)*t
  if flat:
    n=np.asarray(flat[0],float);n=n/np.linalg.norm(n);c=q@n;q=q+(c*(1/flat[1]-1))[...,None]*n
  return np.linalg.norm(q,axis=-1)-r
def acone(a,b,ra,rb,k,flat=None):
  a=np.asarray(a,float);b=np.asarray(b,float);sl=box(a,b,max(ra,rb)*1.5+k+.01);add(cone(a,b,ra,rb,G[sl],flat),sl,k)
def rotM(rx=0,ry=0,rz=0):
  return np.array(Matrix.Rotation(math.radians(rz),3,'Z')@Matrix.Rotation(math.radians(ry),3,'Y')@Matrix.Rotation(math.radians(rx),3,'X'))
def ell(c,r,P,M=None):
  q=P-np.asarray(c,float)
  if M is not None:q=q@M
  r=np.asarray(r,float);k0=np.linalg.norm(q/r,axis=-1);k1=np.linalg.norm(q/(r*r),axis=-1);return k0*(k0-1)/np.maximum(k1,1e-6)
def aell(c,r,k,M=None):
  c=np.asarray(c,float);sl=box(c,c,max(r)+k+.01);add(ell(c,r,G[sl],M),sl,k)
def cell(c,r,k,M=None):
  c=np.asarray(c,float);sl=box(c,c,max(r)+k+.01);cut(ell(c,r,G[sl],M),sl,k)
X=(1,0,0)
# --- Rumpf: lang und schlank, Brustkorb und Becken leicht betont, Hals fast so dick wie der Kopf ---
SP=[((0,.024,.200),.050),((0,.020,.250),.069),((0,.006,.330),.071),((0,-.006,.415),.065),((0,-.014,.500),.058),((0,-.020,.570),.063),((0,-.026,.630),.060),((0,-.030,.690),.054),((0,-.034,.750),.0495),((0,-.038,.810),.048),((0,-.043,.855),.046)]
for (a,ra),(b,rb) in zip(SP,SP[1:]):acone(a,b,ra,rb,.03,(X,.93))
aell((0,-.016,.325),(.060,.066,.080),.04)                 # Bauch
aell((0,-.036,.60),(.048,.050,.062),.04)                 # Brust
for x in (1,-1):
  aell((x*.036,.004,.60),(.034,.036,.052),.035)          # Schulterblatt
  aell((x*.036,.034,.240),(.046,.050,.058),.035)         # Gesäßmuskel
# --- Kopf: flach, keilförmig, breite Kaumuskeln, kurze Schnauze ---
aell((0,-.052,.872),(.055,.070,.042),.022,rotM(6))
for x in (1,-1):
  aell((x*.031,-.066,.856),(.030,.046,.031),.020)        # Kaumuskel/Wange
  aell((x*.022,-.108,.884),(.020,.026,.013),.016,rotM(14,0,x*-12))   # Augenbraue
acone((0,-.100,.863),(0,-.166,.856),.036,.0195,.024,((0,0,1),.86))      # Schnauze
aell((0,-.135,.873),(.014,.040,.012),.016,rotM(10))                    # Nasenrücken
for x in (1,-1):aell((x*.0125,-.164,.849),(.0145,.020,.0125),.009)      # Schnurrhaarkissen
acone((0,-.085,.838),(0,-.150,.8375),.026,.0105,.012)                  # Unterkiefer
# --- Schwanz ---
TL=[(0,.052,.232),(0,.100,.204),(0,.160,.190),(0,.215,.190),(0,.262,.203),(0,.306,.245),(0,.338,.300),(0,.356,.352)]
TR=[.036,.024,.0185,.0165,.0155,.0145,.013,.010]
for i in range(len(TL)-1):acone(TL[i],TL[i+1],TR[i],TR[i+1],.03 if i==0 else .012)
# --- Beine ---
for x in (1,-1):
  m=lambda n:mir(J[n],x)
  hip,kn,an,ball,toe=m('hip'),m('kn'),m('an'),m('ball'),m('toe')
  acone(hip+A3(x*.006,.010,.004),kn+A3(0,.012,.010),.060,.040,.036)     # Keule
  aell((hip+kn)/2+A3(x*.004,.022,-.004),(.038,.046,.052),.03)             # hinterer Oberschenkel
  acone(kn,kn*.45+an*.55,.032,.0255,.02)                              # Wade
  acone(kn*.45+an*.55,an,.0255,.0175,.014)
  acone(an+A3(0,.004,0),an*A3(1,1,0)+A3(0,.004,.021),.0155,.0165,.012)    # Ferse
  acone(an*A3(1,1,0)+A3(0,.002,.020),ball,.0155,.0165,.012,((0,0,1),.85)) # Mittelfuß
  for i,o in enumerate((-1.5,-.5,.5,1.5)):                             # vier Zehen mit Ballen
    l=.030 if abs(o)<1 else .022
    p0=ball+A3(o*.0090,-.004,-.001);p1=ball+A3(o*.0118,-l,-.0035);p2=ball+A3(o*.0125,-l-.012,-.0070)
    acone(p0,p1,.0088,.0082,.006);acone(p1,p2,.0082,.0070,.004)
# --- Arme (abgespreizt modelliert) ---
  sh,el,wr,pw=[spread(mir(J[n],x),x) for n in('sh','el','wr','pw')]
  S=lambda p:spread(mir(np.asarray(p,float),x),x)
  acone(sh,el,.031,.0215,.030)
  acone(el,el*.55+wr*.45,.0215,.0190,.012);acone(el*.55+wr*.45,wr,.0190,.0135,.010)
  d=(J['pw']-J['wr'])/np.linalg.norm(J['pw']-J['wr'])
  acone(wr,S(J['wr']+d*.020),.0135,.0165,.010)
  for o in(-1.5,-.5,.5,1.5):                                           # Finger, leicht gekrümmt
    l=.026 if abs(o)<1 else .019
    p0=J['wr']+d*.020+A3(o*.0078,0,0);p1=p0+d*l*.75+A3(o*.0030,0,.002);p2=p1+d*l*.45+A3(o*.001,.002,-.006)
    acone(S(p0),S(p1),.0078,.0072,.005);acone(S(p1),S(p2),.0072,.0060,.004)
# --- Ohren: kurz, rund, seitlich angesetzt, vorne hohl ---
EAR=[]
for x in (1,-1):
  c=A3(x*.0515,-.028,.900);M=rotM(-12,x*30,x*38);EAR.append((c,M))
  aell(c,(.0210,.0085,.0185),.010,M)
  cell(c+M@A3(0,-.0085,.0025),(.0138,.0085,.0120),.004,M)
# --- Augenhöhlen, Maulspalte, Nasenlöcher ---
EYE=[]
for x in (1,-1):
  e=A3(x*.0355,-.1165,.8745);EYE.append(e);cell(e+A3(x*.004,-.003,0),(.0125,.0125,.0112),.006)
  sl=box(A3(0,-.17,.84),A3(x*.035,-.09,.85),.01)
  cut(cone(A3(x*.002,-.172,.8425),A3(x*.0265,-.112,.8435),.0016,.0010,G[sl]),sl,.0035)
v,f,_,_=measure.marching_cubes(F,0.0,spacing=(VOX,)*3);v=v+lo
me=bpy.data.meshes.new('wiesel');me.from_pydata(v.tolist(),[],f[:,::-1].tolist());me.update();me.validate()
body=bpy.data.objects.new('Wiesel',me);sc.collection.objects.link(body)
def only(o):
  bpy.ops.object.select_all(action='DESELECT');o.select_set(True);bpy.context.view_layer.objects.active=o
only(body)
# nur den Hauptkörper behalten, Normalen prüfen, Treppen glätten, Dreiecke dort lassen wo Details sind
bpy.ops.object.mode_set(mode='EDIT');bpy.ops.mesh.select_all(action='SELECT');bpy.ops.mesh.normals_make_consistent(inside=False);bpy.ops.object.mode_set(mode='OBJECT')
md=body.modifiers.new('g','LAPLACIANSMOOTH');md.iterations=2;md.lambda_factor=.25;bpy.ops.object.modifier_apply(modifier='g')
TRI=int(next((a.split('=')[1] for a in sys.argv if a.startswith('tri=')),'9000'))
md=body.modifiers.new('d','DECIMATE');md.ratio=TRI/len(me.polygons);bpy.ops.object.modifier_apply(modifier='d')
# ---------- Gewichte in der Modellierhaltung ----------
nv=len(me.vertices);co=np.empty(nv*3);me.vertices.foreach_get('co',co);co=co.reshape(-1,3)
def segd(P,a,b):
  a=np.asarray(a,float);b=np.asarray(b,float);ab=b-a;t=np.clip(((P-a)@ab)/(ab@ab),0,1);return np.linalg.norm(P-(a+t[:,None]*ab),axis=1)
SEG=[('root',(0,.022,.200),(0,.002,.360),.066),('spine',(0,-.002,.430),(0,-.026,.630),.060),('neck',(0,-.028,.680),(0,-.040,.800),.046),
     ('head',(0,-.050,.868),(0,-.180,.855),.046),('tail1',(0,.088,.212),(0,.150,.192),.022),('tail2',(0,.175,.196),(0,.250,.198),.017),('tail3',(0,.280,.218),(0,.356,.352),.014)]
for s,x in (('L',1),('R',-1)):
  q={n:mir(J[n],x) for n in J};a={n:spread(q[n],x) for n in('sh','el','wr','pw')}
  SEG+=[('arm.'+s,a['sh']*.7+a['el']*.3,a['el'],.024),('fore.'+s,a['el']*.85+a['wr']*.15,a['pw'],.017),
        ('thigh.'+s,q['hip']*.75+q['kn']*.25,q['kn'],.040),('shin.'+s,q['kn']*.85+q['an']*.15,q['an'],.022),('foot.'+s,q['an']*A3(1,1,.45),q['toe'],.015)]
D=np.stack([segd(co,a,b)/r for _,a,b,r in SEG],1)
W=1/np.maximum(D,.35)**5
for i,(n,*_) in enumerate(SEG):                                         # linke Seite bewegt nur links
  if n.endswith('.L'):W[co[:,0]<-.004,i]=0
  if n.endswith('.R'):W[co[:,0]>.004,i]=0
W/=W.sum(1,keepdims=True)
ed=np.empty(len(me.edges)*2,int);me.edges.foreach_get('vertices',ed);ed=ed.reshape(-1,2)
deg=np.bincount(ed.ravel(),minlength=nv)[:,None]
for _ in range(7):                                                      # Übergänge weichzeichnen
  N=np.zeros_like(W);np.add.at(N,ed[:,0],W[ed[:,1]]);np.add.at(N,ed[:,1],W[ed[:,0]]);W=W*.4+N/deg*.6
rigid=(co[:,2]>.835);W[rigid]=np.where(np.arange(len(SEG))==3,1,0)*np.clip((co[rigid,2:3]-.835)/.02,0,1)+W[rigid]*(1-np.clip((co[rigid,2:3]-.835)/.02,0,1))
W[W<.02]=0
for i in range(nv):                                                     # höchstens 4 Knochen je Punkt
  o=np.argsort(W[i])[:-4];W[i,o]=0
W/=W.sum(1,keepdims=True)
# Arme in die Ruhehaltung zurückdrehen (Umkehrung der Haut-Verformung, damit die Tänze exakt passen)
wa={x:W[:,[i for i,(n,*_) in enumerate(SEG) if n in('arm.'+s,'fore.'+s)]].sum(1) for s,x in(('L',1),('R',-1))}
rest=co.copy()
for x in(1,-1):
  ca,sa=math.cos(-x*ABD),math.sin(-x*ABD);Rm=np.array([[ca,0,sa],[0,1,0],[-sa,0,ca]]);c=mir(J['sh'],x)
  idx=np.where(wa[x]>0)[0]
  for i in idx:
    w=wa[x][i];M=Rm*w+np.eye(3)*(1-w);t=(c-Rm@c)*w;rest[i]=np.linalg.solve(M,co[i]-t)
# ---------- Fell: Farbe, Länge, Strichrichtung (in der Modellierhaltung bestimmt) ----------
nor=np.empty(nv*3);me.vertices.foreach_get('normal',nor);nor=nor.reshape(-1,3)
from scipy.ndimage import map_coordinates
occ=np.zeros(nv)
for h,wg in((.010,.30),(.022,.28),(.042,.24),(.070,.18)):
  q=(co+nor*h-lo)/VOX;occ+=wg*np.clip((h-map_coordinates(F,q.T,order=1,mode='nearest'))/h,0,1)
for _ in range(3):
  N=np.zeros(nv);np.add.at(N,ed[:,0],occ[ed[:,1]]);np.add.at(N,ed[:,1],occ[ed[:,0]]);occ=occ*.4+N/deg[:,0]*.6
del F
def ss(a,b,x):t=np.clip((x-a)/(b-a),0,1);return t*t*(3-2*t)
x_,y_,z_=co.T;axx=np.abs(x_)
I={n:i for i,(n,*_) in enumerate(SEG)}
warm=W[:,I['arm.L']]+W[:,I['arm.R']];wfore=W[:,I['fore.L']]+W[:,I['fore.R']];wleg=W[:,I['thigh.L']]+W[:,I['thigh.R']]+W[:,I['shin.L']]+W[:,I['shin.R']];wfoot=W[:,I['foot.L']]+W[:,I['foot.R']]
wtail=W[:,I['tail1']]+W[:,I['tail2']]+W[:,I['tail3']];whead=ss(.832,.850,z_)*(co[:,1]<.03)
wob=.004*np.sin(z_*61+1.3)+.003*np.sin(z_*137+np.sign(x_)*1.7)            # Farbgrenze leicht unregelmäßig
bk=ss(-.15,-.45,nor[:,1])*ss(.004,-.006,axx+wob-np.interp(z_,[.16,.24,.32,.60,.80],[.020,.034,.045,.042,.040]))*ss(.165,.215,z_)            # Bauch, Brust, Kehle
hl=np.interp(-y_,[-.02,.03,.075,.12,.17,.2],[.826,.832,.846,.8515,.8535,.8535])  # Farbgrenze am Kopf: Oberlippe bis unters Ohr
hk=ss(.003,-.003,z_-hl)
belly=np.where(z_>.80,np.maximum(hk*ss(-.022,-.052,y_+wob),bk*ss(.86,.835,z_)),bk)*(1-np.clip(warm+wfore,0,1)*.9)*(1-wtail)
paw=np.clip(wfore*ss(.55,.95,wfore),0,1);dpaw=np.zeros(nv)
for x in(1,-1):dpaw=np.maximum(dpaw,ss(.036,.012,np.linalg.norm(co-spread(mir(J['pw'],x),x),axis=1)))
foot=wfoot*ss(-.035,-.060,y_)
inner=np.clip(warm+wfore,0,1)*ss(-.2,-.7,nor[:,2])*.75                      # Arm-Innenseite heller
light=np.clip(np.maximum.reduce([belly,dpaw*.95,foot*.9,inner]),0,1)
tip=ss(.235,.285,z_)*ss(.285,.315,y_)
BR=A3(.150,.056,.017);BD=A3(.070,.026,.010);CR=A3(.80,.72,.565);DK=A3(.020,.012,.009);PK=A3(.42,.20,.15)
back=ss(-.2,.8,nor[:,1])*(1-whead)+whead*ss(.2,.9,nor[:,2])
col=BR*(1-back[:,None]*.55)+BD*back[:,None]*.55
col=col*(1-light[:,None])+CR*light[:,None];col=col*(1-tip[:,None])+DK*tip[:,None]
flen=np.full(nv,.0135)
flen+=.004*bk;flen=flen*(1-whead)+.0062*whead
flen*=1-.45*np.clip(warm,0,1);flen=flen*(1-np.clip(wfore+wfoot,0,1))+.0052*np.clip(wfore+wfoot,0,1);flen*=1-.25*np.clip(wleg,0,1)
flen=flen*(1-wtail)+(.016+.012*tip)*wtail
face=whead*ss(-.105,-.165,y_);flen=flen*(1-face)+.0030*face
eye=np.zeros(nv);ear=np.zeros(nv);inear=np.zeros(nv)
for e in EYE:eye=np.maximum(eye,ss(.0185,.0125,np.linalg.norm(co-e,axis=1)))
for c,M in EAR:
  q=(co-c)@M;r=np.sqrt((q[:,0]/.0235)**2+(q[:,2]/.0215)**2+(q[:,1]/.014)**2);ear=np.maximum(ear,ss(1.15,.9,r)*(q[:,2]>-.014));inear=np.maximum(inear,ss(.0165,.012,np.hypot(q[:,0],q[:,2]))*(nor@M[:,1]<-.2)*(np.abs(q[:,1])<.012))
flen=flen*(1-ear)+.0034*ear;flen=flen*(1-inear)+.0016*inear;flen*=1-eye
col=col*(1-inear[:,None]*.5)+PK*inear[:,None]*.5;col=col*(1-eye[:,None])+A3(.02,.012,.010)*eye[:,None]
pad=np.clip(wfoot,0,1)*ss(-.5,-.85,nor[:,2]);flen*=1-pad;col=col*(1-pad[:,None])+PK*.6*pad[:,None]
nd=np.linalg.norm((co-A3(0,-.183,.858))/A3(1.25,1,1),axis=1);nk=ss(.016,.010,nd);flen*=1-nk
occ*=1-.75*np.clip((warm+wfore)*1.6,0,1)                              # Achseln nicht zu dunkel, sonst fleckig bei gehobenen Armen
col=col*(1-np.clip(occ*1.25,0,.72))[:,None]
# Strich: am Rumpf nach unten, am Kopf nach hinten, an Gliedmaßen und Schwanz zur Spitze
comb=np.zeros((nv,3));comb+=A3(0,.25,-1)*(1-whead)[:,None];comb+=A3(0,1,.12)*whead[:,None]
for i,(n,a,b,_) in enumerate(SEG):
  if n[:4] in('arm.','fore','thig','shin','foot','tail'):
    d=np.asarray(b,float)-np.asarray(a,float);d/=np.linalg.norm(d);comb=comb*(1-W[:,i:i+1])+d*W[:,i:i+1]
for x in(1,-1):                                                         # Richtung mit den Armen zurückdrehen
  w=wa[x][:,None];comb=comb*(1-w)+rotY(comb,np.zeros(3),x*ABD)*w
me.vertices.foreach_set('co',rest.ravel());me.update()
me.vertices.foreach_get('normal',(tmp:=np.empty(nv*3)));nor2=tmp.reshape(-1,3)
comb-=nor2*(comb*nor2).sum(1,keepdims=True);comb/=np.maximum(np.linalg.norm(comb,axis=1,keepdims=True),.3)
def attrs(m,colr,fl,cb):
  ca=m.color_attributes.new('Col','FLOAT_COLOR','POINT');ca.data.foreach_set('color',np.c_[colr,np.ones(len(colr))].astype(np.float32).ravel())
  a=m.attributes.new('_FUR','FLOAT_VECTOR','POINT');a.data.foreach_set('vector',np.asarray(cb,np.float32).ravel())
  b=m.attributes.new('_FLEN','FLOAT','POINT');b.data.foreach_set('value',np.asarray(fl,np.float32))
comb=np.c_[comb[:,0],comb[:,2],-comb[:,1]]                              # Achsen wie im GLB (y nach oben)
attrs(me,col,flen,comb)
for i,(n,*_) in enumerate(SEG):
  g=body.vertex_groups.new(name=n)
  for j in np.where(W[:,i]>0)[0]:g.add([int(j)],float(W[j,i]),'REPLACE')
def mat(n,c,rough=.7,vc=False):
  m=bpy.data.materials.new(n);m.use_nodes=True;b=m.node_tree.nodes['Principled BSDF'];b.inputs['Base Color'].default_value=(*c,1);b.inputs['Roughness'].default_value=rough
  if vc:
    cn=m.node_tree.nodes.new('ShaderNodeVertexColor');cn.layer_name='Col';m.node_tree.links.new(cn.outputs['Color'],b.inputs['Base Color'])
  return m
me.materials.append(mat('Fell',BR,.8,True))
# ---------- Augen, Nase, Krallen, Schnurrhaare ----------
objs=[body]
def finish(o,m,bone):
  o.data.materials.append(m);g=o.vertex_groups.new(name=bone);g.add(list(range(len(o.data.vertices))),1.0,'REPLACE')
  n=len(o.data.vertices);attrs(o.data,np.ones((n,3)),np.zeros(n),np.zeros((n,3)));only(o);bpy.ops.object.shade_smooth();objs.append(o)
def ball(c,r,m,bone,seg=16,M=None):
  bpy.ops.mesh.primitive_uv_sphere_add(segments=seg,ring_count=seg//2,radius=1,location=(0,0,0));o=bpy.context.active_object
  T=Matrix.Translation(V(c))@(Matrix(M).to_4x4() if M is not None else Matrix())@Matrix.Diagonal((*r,1));o.data.transform(T);finish(o,m,bone);return o
def spike(pts,rs,m,bone,n=5):
  vs=[];fs=[]
  for i,(p,r) in enumerate(zip(pts,rs)):
    p=np.asarray(p,float);d=np.asarray(pts[min(i+1,len(pts)-1)],float)-np.asarray(pts[max(i-1,0)],float);d/=np.linalg.norm(d)
    u=np.cross(d,A3(0,0,1) if abs(d[2])<.9 else A3(1,0,0));u/=np.linalg.norm(u);w=np.cross(d,u)
    vs+=[(p+r*(u*math.cos(2*math.pi*k/n)+w*math.sin(2*math.pi*k/n))).tolist() for k in range(n)]
  for i in range(len(pts)-1):
    for k in range(n):fs.append((i*n+k,i*n+(k+1)%n,(i+1)*n+(k+1)%n,(i+1)*n+k))
  ms=bpy.data.meshes.new('spike');ms.from_pydata(vs,[],fs);ms.update();o=bpy.data.objects.new('spike',ms);sc.collection.objects.link(o)
  only(o);bpy.ops.object.mode_set(mode='EDIT');bpy.ops.mesh.select_all(action='SELECT');bpy.ops.mesh.normals_make_consistent(inside=False);bpy.ops.object.mode_set(mode='OBJECT');finish(o,m,bone)
auge=mat('Auge',(.012,.007,.005),.08);glanz=mat('Glanz',(1,1,1),.2);nase=mat('Nase',(.16,.060,.048),.35);loch=mat('Nasenloch',(.02,.008,.008),.6);kralle=mat('Kralle',(.34,.24,.17),.4);haar=mat('Schnurrhaar',(.85,.80,.72),.5)
for x,e in zip((1,-1),EYE):
  ball(e+A3(-x*.0012,.0006,0),(.0108,.0108,.0106),auge,'head',20)
  ball(e+A3(x*.0042,-.0086,.0052),(.0021,.0017,.0021),glanz,'head',8)
  ball((x*.0052,-.1905,.8575),(.0022,.0022,.0026),loch,'head',8)
ball((0,-.1835,.8590),(.0112,.0088,.0082),nase,'head',14)
rng=np.random.default_rng(4)
for s,x in (('L',1),('R',-1)):
  for r in range(3):
    for k in range(4):
      p=A3(x*(.0205-.0012*k),-.170+.0075*k,.8445+.0052*r);L=.050+.010*k+rng.uniform(-.006,.006)
      d=A3(x*(.86),-.18+.16*k,-.34+.24*r);d/=np.linalg.norm(d)
      spike([p,p+d*L*.5+A3(0,.002,-.001),p+d*L+A3(0,.010,-.007)],[.00055,.0004,.0001],haar,'head',3)
  ball_=mir(J['ball'],x)
  for o in(-1.5,-.5,.5,1.5):
    l=.030 if abs(o)<1 else .022;p=ball_+A3(o*.0125,-l-.016,-.0060)
    spike([p,p+A3(0,-.007,-.0005),p+A3(0,-.0125,-.0055)],[.0026,.0019,.0004],kralle,'foot.'+s)
  d=(J['pw']-J['wr'])/np.linalg.norm(J['pw']-J['wr'])
  for o in(-1.5,-.5,.5,1.5):
    l=.026 if abs(o)<1 else .019;p=J['wr']+d*.020+A3(o*.0118,0,.002)+d*l*1.2+A3(0,-.002,-.007);p=mir(p,x)
    spike([p,p+A3(0,-.005,-.005),p+A3(0,-.0065,-.0120)],[.0023,.0017,.0004],kralle,'fore.'+s)
bpy.ops.object.select_all(action='DESELECT')
for o in objs:o.select_set(True)
bpy.context.view_layer.objects.active=body;bpy.ops.object.join();body=bpy.context.active_object;body.name='Wiesel';bpy.ops.object.shade_smooth()
# ---------- Skelett (gleiche Knochennamen wie bisher, damit alle Tänze passen) ----------
arm=bpy.data.armatures.new('Skelett');rig=bpy.data.objects.new('Rig',arm);sc.collection.objects.link(rig);only(rig)
bpy.ops.object.mode_set(mode='EDIT')
B={}
def bone(n,h,t,par=None,deform=True):
  b=arm.edit_bones.new(n);b.head=V(h);b.tail=V(t);b.use_deform=deform
  if par:b.parent=B[par];b.use_connect=(V(B[par].tail)-V(h)).length<1e-4
  B[n]=b;return b
bone('root',(0,0.010,.26),(0,-.002,.40));bone('spine',(0,-.002,.40),(0,-.028,.650),'root');bone('neck',(0,-.028,.650),(0,-.042,.830),'spine');bone('head',(0,-.042,.830),(0,-.17,.86),'neck')
bone('tail1',(0,.060,.228),(0,.16,.190),'root');bone('tail2',(0,.16,.190),(0,.262,.203),'tail1');bone('tail3',(0,.262,.203),(0,.356,.352),'tail2')
for s,x in (('L',1),('R',-1)):
  q={n:tuple(mir(J[n],x)) for n in J}
  bone('arm.'+s,q['sh'],q['el'],'spine');bone('fore.'+s,q['el'],q['pw'],'arm.'+s)
  bone('thigh.'+s,q['hip'],q['kn'],'root');bone('shin.'+s,q['kn'],q['an'],'thigh.'+s);bone('foot.'+s,q['an'],q['toe'],'shin.'+s)
  bone('ik.'+s,q['an'],(q['an'][0],q['an'][1],0.0),None,False);bone('pole.'+s,(x*.10,-.40,.17),(x*.10,-.40,.12),None,False)
for s in 'LR':B['foot.'+s].use_connect=False;B['foot.'+s].parent=B['ik.'+s]
for b in arm.edit_bones:
  d=V(b.tail)-V(b.head);b.align_roll(V((0,0,1)) if abs(d.z)<abs(d.y)*0.8 else V((0,-1,0)))
bpy.ops.object.mode_set(mode='POSE')
for pb in rig.pose.bones:pb.rotation_mode='XYZ'
dg=lambda:bpy.context.evaluated_depsgraph_get().update() or bpy.context.view_layer.update()
for s in 'LR':
  c=rig.pose.bones['shin.'+s].constraints.new('IK');c.target=rig;c.subtarget='ik.'+s;c.pole_target=rig;c.pole_subtarget='pole.'+s;c.chain_count=2
  want=V(arm.bones['shin.'+s].head_local);best=None
  for a in range(-180,180,3):                                           # Kniewinkel so einstellen, dass die Ruhehaltung unverändert bleibt
    c.pole_angle=math.radians(a);bpy.context.view_layer.update();e=(rig.pose.bones['shin.'+s].head-want).length
    if best is None or e<best[0]:best=(e,a)
  c.pole_angle=math.radians(best[1]);print('Knie',s,best)
bpy.ops.object.mode_set(mode='OBJECT')
mod=body.modifiers.new('rig','ARMATURE');mod.object=rig;body.parent=rig
def ss(a,b,x):t=max(0,min(1,(x-a)/(b-a)));return t*t*(3-2*t)
# ---------- Tänze (24 Bilder/s, 12 Bilder = 1 Schlag bei 120 BPM) ----------
from mathutils import Euler
sc.render.fps=24
P=rig.pose.bones;R=math.radians;pi=math.pi
sin,cos=math.sin,math.cos
_prev={}
def _basis(bn,Q):                                    # Drehung im Raum -> Drehung des Knochens (ohne Sprünge)
  M=arm.bones[bn].matrix_local.to_3x3();e=(M.inverted()@Q@M).to_euler('XYZ',_prev.get(bn,Euler((0,0,0))));_prev[bn]=e;return tuple(e)
def _rot(rx,ry,rz):return Matrix.Rotation(R(rz),3,'Z')@Matrix.Rotation(R(ry),3,'Y')@Matrix.Rotation(R(rx),3,'X')
class Pose:
  """Haltung in anschaulichen Größen: rx = nach vorn beugen, ry = zur linken Seite neigen, rz = drehen (Grad); Strecken in Metern der Figur"""
  def __init__(s):
    s.h=[0,0,0];s.r={n:(0,0,0) for n in('root','spine','neck','head','tail1','tail2','tail3','ik.L','ik.R')};s.r['root']=(3,0,0)
    s.f={'L':[0,0,0],'R':[0,0,0]};s.a={'L':(55,10,60),'R':(55,10,60)};s.o=[0,0,0];s.yaw=0;s.flip=0
  def hips(s,dx=0,dy=0,dz=0):s.h=[dx,dy,dz]
  def rot(s,n,rx=0,ry=0,rz=0):s.r[n]=(rx,ry,rz)
  def foot(s,k,dx=0,dy=0,dz=0,pitch=0,yaw=0):       # pitch>0: auf den Zehen, <0: auf der Ferse; Drehpunkt ist der Ballen bzw. die Ferse
    o=V((0,-.088,-.044)) if pitch>=0 else V((0,.012,-.046));c=o-_rot(pitch,0,yaw)@o
    s.f[k]=[dx+c.x,dy+c.y,dz+c.z];s.r['ik.'+k]=(pitch,0,yaw)
  def arm(s,k,hoch,aus,beuge):s.a[k]=(hoch,aus,beuge)      # hoch: 0 hängt, 90 vorn, 180 oben; aus: 0 vorn, 90 seitlich
  def tail(s,ph,w=24,up=0,v=0):
    for i,n in enumerate(('tail1','tail2','tail3')):s.r[n]=(-up+v*sin(2*ph-.7*i),0,w*(.8+.25*i)*sin(ph-.75*i))
  def key(s,f):
    def k(bn,at,v):
      setattr(P[bn],at,v);P[bn].keyframe_insert(at,frame=f)
    L=lambda bn,v:tuple(arm.bones[bn].matrix_local.to_3x3().inverted()@V(v))
    k('root','location',L('root',s.h))
    for n,r in s.r.items():k(n,'rotation_euler',_basis(n,_rot(*r)))
    for q in 'LR':
      k('ik.'+q,'location',L('ik.'+q,s.f[q]));k('pole.'+q,'location',L('pole.'+q,(s.f[q][0]*.8+s.h[0]*.3,0,0)))
      x=1 if q=='L' else -1;e,o,b=s.a[q];e=max(-75,min(176,e));e,o=R(e),R(o)
      d=V((x*sin(e)*sin(o)+x*.10,-sin(e)*cos(o),-cos(e))).normalized();bn='arm.'+q;bo=arm.bones[bn]
      k(bn,'rotation_euler',_basis(bn,(bo.tail_local-bo.head_local).normalized().rotation_difference(d).to_matrix()));k('fore.'+q,'rotation_euler',(R(b),0,0))
    c=V((0,0,.42));m=Matrix.Rotation(R(s.yaw),3,'Z')@Matrix.Rotation(R(s.flip),3,'X');rig.location=c-m@c+V(s.o);rig.rotation_euler=(R(s.flip),0,R(s.yaw))
    rig.keyframe_insert('location',frame=f);rig.keyframe_insert('rotation_euler',frame=f)
rig.rotation_mode='XYZ'
acts=[]
def tanz(name,beats):
  def deko(fn):
    rig.animation_data_create();act=bpy.data.actions.new(name);act.use_fake_user=True;rig.animation_data.action=act;_prev.clear()
    for f in range(beats*12+1):
      p=Pose();fn(p,f/12);p.key(f)
    acts.append(act);return fn
  return deko
def puls(b,s=1.6):return (.5+.5*cos(2*pi*b))**s                 # 1 genau auf dem Schlag
def rast(b,t=.3):                                              # läuft je Schlag schnell zur nächsten Zahl und hält dann
  i=math.floor(b);return i+ss(0,t,b-i)
def pend(b,t=.35):                                             # -1/+1 im Wechsel je Schlag, knackig statt sinusförmig
  i=math.floor(b);v=1 if i%2 else -1;return -v+2*v*ss(0,t,b-i)
GEG={'L':'R','R':'L'}
# 1 Groove: Seitschritt mit Antippen, Schultern gehen mit
@tanz('wippen',4)
def wippen(p,b):
  s=sin(pi*b/2+pi/4);s=max(-1,min(1,s*1.5));w=puls(b)
  p.hips(.040*s,0,-.034*w-.004);p.rot('root',4+4*w,-9*s,12*s);p.rot('spine',7*w-2,17*s,-16*s);p.rot('neck',-5*w,-11*s,0);p.rot('head',13*w-3,-7*s,12*s)
  for q,x in(('L',1),('R',-1)):
    frei=ss(.2,1,-s*x);hub=sin(pi*min(1,max(0,(abs(s)*0+frei))))*.018
    p.foot(q,-x*.030*frei+x*.012,-.01*frei,hub+.010*frei,22*frei)
    p.arm(q,58+16*s*x-8*w,16,72+14*w)
  p.tail(pi*b/2,26,6,5)
# 2 Twist: auf den Ballen drehen, Hüfte gegen Schultern
@tanz('twist',4)
def twist(p,b):
  t=sin(pi*b*2);tief=.5-.5*cos(pi*b/2)
  p.hips(.012*sin(pi*b),-.006,-.022-.034*tief);p.rot('root',8+8*tief,0,26*t);p.rot('spine',2,4*sin(pi*b),-44*t);p.rot('neck',-6-5*tief,0,10*t);p.rot('head',-3,5*sin(pi*b),7*t)
  for q,x in(('L',1),('R',-1)):
    p.foot(q,x*.012+.012*t,0,.014,20,-34*t);p.arm(q,62+34*t*x,28,78)
  p.tail(2*pi*b,30,8)
# 3 Moonwalk: seitlich zum Publikum, die Füße gleiten rückwärts
@tanz('moonwalk',4)
def moonwalk(p,b):
  p.yaw=-68
  for q,o in(('L',0),('R',1)):
    u=((b+o)%2)/2                                             # 0..,5 gleitet flach zurück, ,5..1 steht auf den Zehen und schiebt vor
    if u<.5:k=ss(0,.5,u);p.foot(q,0,-.062+.124*k,0,0)
    else:k=ss(.5,1,u);z=sin(pi*k)**.6;p.foot(q,0,.062-.124*k,.030*z,46*z)
    p.arm(q,16+26*sin(pi*b+(0 if q=='L' else pi)),8,38)
  p.hips(0,.004,-.014-.006*cos(2*pi*b));p.rot('root',1,0,7*sin(pi*b));p.rot('spine',-3+6*puls(b),0,-13*sin(pi*b))
  nick=puls(b);p.rot('neck',4-10*nick,0,0);p.rot('head',4+12*nick,0,16);p.tail(pi*b,14,16,5)
# 4 Running Man: Knie hoch, Standbein rutscht zurück, Arme pumpen
@tanz('running',2)
def running(p,b):
  p.yaw=-28
  for q,o in(('L',0),('R',1)):
    u=((b+o)%2)/2
    if u<.5:z=sin(pi*u*2);p.foot(q,0,.055*cos(pi*u*2)-.075*z,.128*z**1.2,24*z)
    else:k=ss(.5,1,u);p.foot(q,0,-.055+.110*k,0,14*k)
    s=cos(2*pi*(u-.25));p.arm(q,52-52*s,6,88)
  w=abs(sin(pi*b));p.hips(0,0,-.020+.016*w);p.rot('root',12,0,7*cos(pi*b));p.rot('spine',7-5*w,0,-15*cos(pi*b));p.rot('neck',-6,0,5*cos(pi*b));p.rot('head',-3+7*(1-w),0,0);p.tail(pi*b,18,14,9)
# 5 Charleston: Kicks nach vorn und hinten, Arme schlenkern dagegen
@tanz('charleston',4)
def charleston(p,b):
  p.yaw=-24;u=b%4
  k=lambda c,br=.62:max(0,cos(max(-pi/2,min(pi/2,((u-c+2)%4-2)/br*pi/2))))   # Bewegung mit Höhepunkt bei Schlag c
  vor,rueck=k(1),k(3);p.foot('L',0,-.160*vor+.012,.135*vor,-44*vor);p.foot('R',0,.120*rueck-.012,.110*rueck,66*rueck)
  s=sin(pi*(b)/2);p.hips(.016*(rueck-vor),.012*vor-.012*rueck,-.020-.012*puls(b));p.rot('root',5-9*vor+14*rueck,0,10*s);p.rot('spine',3,0,-20*s);p.rot('neck',-3,0,6*s);p.rot('head',5*puls(b),6*s,4*s)
  p.arm('L',48-62*s,14,34);p.arm('R',48+62*s,14,34);p.tail(pi*b/2,22,12,8)
# 6 Zahnseide: gestreckte Arme schwingen neben die Hüfte, Hüfte geht dagegen
@tanz('floss',4)
def floss(p,b):
  s=pend(b*2,.75)
  vorn=1 if math.floor(b*2)%4<2 else -1
  p.hips(-.046*s,0,-.024);p.rot('root',5,13*s,-5*s);p.rot('spine',2,-24*s,10*s);p.rot('neck',0,10*s,-4*s);p.rot('head',2,3*s,-5*s)
  p.foot('L',.016,0,0);p.foot('R',-.016,0,0)
  p.arm('L',38+vorn*4,62*s+14,8);p.arm('R',38-vorn*4,-62*s+14,8);p.tail(2*pi*b,30,6)
# 7 Disco: Arm schräg nach oben, dann quer nach unten zur Hüfte
@tanz('zeigen',8)
def zeigen(p,b):
  q='R' if b%8<4 else 'L';x=1 if q=='L' else -1;u=b%4;n=math.floor(u);hoch=1-abs((u%2)-1);auf=ss(.15,.85,hoch if n%2==0 or True else 0)
  ein=ss(0,.35,u)*ss(4,3.65,u);auf*=ein;w=puls(b)
  p.hips(x*(.030*auf-.020*(1-auf)*ein),0,-.018*w-.008);p.rot('root',4,x*(9*auf-5*(1-auf)*ein),x*-6*auf);p.rot('spine',2+7*(1-auf)*ein,x*(5*auf-8*(1-auf)*ein),x*(10*auf-22*(1-auf)*ein))
  p.rot('neck',-5*auf,0,x*6*auf);p.rot('head',-9*auf+8*(1-auf)*ein,0,x*(18*auf-8*(1-auf)*ein))
  tief=(1-auf)*ein;p.arm(q,60*(1-ein)+165*auf+48*tief,10*(1-ein)+62*auf-58*tief,60*(1-ein)+2*auf+12*tief);p.arm(GEG[q],34,46,104)
  p.foot(q,x*(.014+.016*auf),0,.012*auf,24*auf);p.foot(GEG[q],-x*.014,0,0);p.tail(pi*b/2,26,8,5)
# 8 Welle: läuft von einer Pfote durch den Körper in die andere
@tanz('welle',4)
def welle(p,b):
  W=lambda d:sin(pi*b/2*2-d)
  p.arm('L',88+30*W(1.7),80,18+34*(.5+.5*W(.9)));p.arm('R',88+30*W(3.3),80,18+34*(.5+.5*W(4.1)))
  p.hips(.022*W(3.0),0,-.020+.012*W(2.5));p.rot('root',4+9*W(3.3),9*W(2.8),0);p.rot('spine',4+17*W(2.7),-15*W(2.5),0);p.rot('neck',-6*W(2.1),4*W(2.4),0);p.rot('head',2-9*W(1.7),7*W(2.5),10*W(2.5));p.foot('L',.016,0,0);p.foot('R',-.016,0,0);p.tail(pi*b,30,14,10)
# 9 Luftgitarre: breiter Stand, Headbanging, schrammeln
@tanz('gitarre',4)
def gitarre(p,b):
  w=puls(b,1.2);sway=sin(pi*b/2)
  p.foot('L',.036,-.018,0,0,16);p.foot('R',-.034,.022,0,0,-16);p.hips(.018*sway,-.006,-.040-.012*w);p.rot('root',2,4*sway,10);p.rot('spine',-6+22*w,5*sway,8);p.rot('neck',-8+20*w,0,0);p.rot('head',-14+30*w,0,8*sway)
  p.arm('L',84+9*sway,58,34+16*sin(pi*b));p.arm('R',42,-14,82+30*sin(4*pi*b));p.tail(pi*b,34,10,6)
# 10 Roboter: jede Bewegung ruckt ein und steht
ROB=[((88,60,92),(20,30,90),24,0,0),((20,30,90),(88,60,92),-24,0,0),((92,4,2),(92,4,2),0,14,0),((140,72,82),(22,72,86),14,0,10),((22,72,86),(140,72,82),-14,0,-10),((88,84,0),(88,84,0),0,-6,0),((88,84,88),(88,84,-0),18,0,6),((88,84,0),(88,84,88),-18,0,-6)]
@tanz('roboter',8)
def roboter(p,b):
  i=int(math.floor(b));q=ss(0,.22,b-i);z=.05*sin((b-i)*38)*math.exp(-(b-i)*9);A,Z=ROB[(i-1)%8],ROB[i%8];m=lambda u,v:u+(v-u)*(q+z)
  p.arm('L',*[m(u,v) for u,v in zip(A[0],Z[0])]);p.arm('R',*[m(u,v) for u,v in zip(A[1],Z[1])])
  p.rot('root',2,0,m(A[2],Z[2])*.5);p.rot('spine',m(A[3],Z[3]),m(A[4],Z[4]),m(A[2],Z[2])*.6);p.rot('neck',-m(A[3],Z[3])*.5,0,0);p.rot('head',0,-m(A[4],Z[4])*1.4,-m(A[2],Z[2])*1.5)
  p.hips(m(A[4],Z[4])*.0022,0,-.012);tz=m(A[2],Z[2])
  for n in('tail1','tail2','tail3'):p.rot(n,-6,0,tz*.8)
# 11 Party: auf jeden Schlag hochspringen, Pfoten in die Luft
@tanz('huepfen',2)
def huepfen(p,b):
  u=b%1;fl=max(0,sin(pi*max(0,min(1,(u-.22)/.62))));j=fl*.105;ho=max(0,cos(pi*(u-.03)*1.9))**2 if u<.3 or u>.86 else 0;s=1 if b%2<1 else -1
  p.hips(0,0,j-.045*ho);p.rot('root',5+9*ho,0,6*s*fl);p.rot('spine',6*ho-5*fl,5*s*fl,0);p.rot('neck',-4*ho,0,0);p.rot('head',10*ho-10*fl,6*s*fl,0)
  for q,x in(('L',1),('R',-1)):p.foot(q,x*.022*fl,.030*fl,j*.92+.012*fl,40*fl);p.arm(q,84+82*max(fl,.35),30+20*fl,46-34*fl)
  p.tail(pi*b,14,8+26*fl,0)
# 12 Pirouette: ausholen, zwei schnelle Drehungen, Pose
@tanz('drehen',8)
def drehen(p,b):
  hol=ss(0,1,b)*ss(1.7,1.2,b);d=ss(1.15,3.9,b);p.yaw=-32*hol+720*d;sp=ss(1.2,1.7,b)*ss(4.1,3.5,b);po=ss(3.8,4.3,b)*ss(7.6,7,b);w=puls(b)*(1-sp)
  p.hips(.028*po,0,-.040*hol+.018*sp-.014*w);p.rot('root',4+6*hol,5*po,0);p.rot('spine',2-6*po,7*po,-26*hol-10*po);p.rot('neck',-4*po,0,8*po);p.rot('head',-8*po+6*w,-6*po,22*hol+12*po)
  p.foot('L',.004,0,.030*sp,52*sp);p.foot('R',.030*sp-.030*po,-.010*sp-.020*po,.105*sp+.012*po,24*sp+20*po)
  r=1-max(hol,sp,po);p.arm('L',55*r+80*hol+168*sp+158*po,10*r+80*hol+20*sp+60*po,60*r+10*hol+40*sp+4*po);p.arm('R',55*r+70*hol+168*sp+40*po,10*r-20*hol+20*sp+60*po,60*r+40*hol+40*sp+104*po);p.tail(pi*b,20,10+16*sp)
# Knopf drücken
@tanz('druecken',2)
def druecken(p,b):
  f=b*12;k=ss(0,10,f)*ss(24,14,f);aus=ss(0,5,f)*ss(10,6,f)
  p.hips(0,-.012*k,-.022*k);p.rot('root',4+24*k-5*aus,0,0);p.rot('spine',24*k-10*aus,0,0);p.rot('neck',-18*k,0,0);p.rot('head',-8*k,0,0)
  for q in 'LR':p.arm(q,55+25*k+50*aus,8-6*k,60-48*k)
  p.tail(pi*b,12,10*k)
# SPEZIAL Trucker: lenken, in die Kurve legen, zweimal Hupe ziehen
@tanz('trucker',8)
def trucker(p,b):
  if b<4:
    w=sin(pi*b/2);p.hips(.016*w,0,-.046-.008*puls(b*2));p.rot('root',2,7*w,0);p.rot('spine',5,9*w,-8*w);p.rot('neck',0,-6*w,0);p.rot('head',4*puls(b),-6*w,-16*w)
    p.arm('L',84-26*w,20,42+12*w);p.arm('R',84+26*w,20,42-12*w)
  else:
    g=b-4;auf=ss(0,.45,g)*ss(4,3.6,g);z=(max(0,sin(pi*(g-.6)))**.7 if .6<g<1.6 else 0)+(max(0,sin(pi*(g-2.1)/1.2))**.7 if 2.1<g<3.3 else 0)
    p.hips(0,0,-.046-.022*z);p.rot('root',2,-4*auf,0);p.rot('spine',4+6*z,-6*auf,6*auf);p.rot('neck',-5*auf,0,0);p.rot('head',-10*auf+20*z,-8*auf,-10*auf)
    p.arm('R',84+(88-44*z)*auf,20+26*auf,42-34*auf+66*z);p.arm('L',84,20,42)
  p.foot('L',.026,-.006,0,0,10);p.foot('R',-.026,-.006,0,0,-10);p.tail(pi*b/2,24,8,6)
# SPEZIAL Salto rückwärts: Anlauf nehmen, abspringen, landen, Pose
@tanz('salto',8)
def salto(p,b):
  ho=ss(.4,1.3,b)*ss(1.85,1.6,b);t=max(0,min(1,(b-1.65)/1.75));fl=4*t*(1-t) if 0<t<1 else 0;kl=ss(.05,.3,t)*ss(.95,.7,t);la=ss(3.3,3.5,b)*ss(4.6,3.9,b);po=ss(4.2,4.8,b)*ss(7.7,7.1,b);w=puls(b)*po
  p.o=[0,0,.40*fl];p.flip=-360*ss(.02,.98,t)
  p.hips(0,.012*ho,-.062*ho-.070*la-.012*w+.012*kl);p.rot('root',4+24*ho+20*la-4*po,0,0);p.rot('spine',14*ho+44*kl+16*la-10*po,0,0);p.rot('neck',-14*ho+20*kl-8*la,0,0);p.rot('head',-8*ho+16*kl-8*po+8*w,0,12*sin(pi*b)*po)
  for q,x in(('L',1),('R',-1)):
    r=1-max(ho,kl,la,po,fl);p.arm(q,55*r-50*ho+165*fl*(1-kl)+62*kl+70*la+160*po,10*r+20*ho+10*kl+70*la+54*po,60*r+8*ho+84*kl+20*la+6*po-6*w)
    p.foot(q,x*(.012*la+.018*po),-.050*kl,.095*kl+.012*fl,30*fl)
  p.tail(pi*b,20*po,26*fl+10*la+16*po)
# SPEZIAL Wieseltanz: wildes Hüpfen mit Buckel und Zickzack, wie es echte Wiesel machen
@tanz('wieseltanz',8)
def wieseltanz(p,b):
  g=ss(0,.5,b)*ss(8,7.4,b);u=(b*2)%1;n=int(b*2);fl=sin(pi*u)*g;s=1 if n%2 else -1;xs=[0,1,0,-1,0,1,-1,0,1,0,-1,1,-1,0,1,-1,0];zx=xs[n%17]+(xs[(n+1)%17]-xs[n%17])*ss(0,1,u)
  p.o=[.085*zx*g,0,.085*fl];p.yaw=(xs[(n+1)%17]-xs[n%17])*44*fl+(360*ss(5,6.5,b));bu=(.5+.5*cos(2*pi*b))*g
  p.hips(0,.014*bu,-.030*(1-fl)*g+.004);p.rot('root',10+20*g*bu,9*s*fl,0);p.rot('spine',46*bu-20*g*(1-bu),-14*s*fl,18*s*fl);p.rot('neck',-34*bu+4,0,0);p.rot('head',-12*bu-16*g*(1-bu),18*s*fl,-22*s*fl)
  for q,x in(('L',1),('R',-1)):p.foot(q,x*.018*fl,.036*fl*s*x,.034*fl,44*fl);p.arm(q,60+58*fl*(1 if s*x>0 else .35),20+44*fl,52-24*fl)
  p.tail(2*pi*b,44*g,26*g,14)
'''Ende der Tänze'''
# Ruhe-Haltung als Standard
rig.animation_data.action=acts[0]
bpy.ops.wm.save_as_mainfile(filepath='/home/claude/wiesel/wiesel.blend')
print('ok',len(body.data.polygons),'Flächen')
