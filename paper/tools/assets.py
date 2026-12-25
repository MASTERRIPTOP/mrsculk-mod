import json,os,shutil,zipfile,hashlib,re,io,struct,gzip
from PIL import Image
G='/home/claude/mrsculk-mod/'; F=G+'src/main/resources/'; P=G+'paper/'; R=P+'src/main/resources/'
K='/tmp/pack/'; shutil.rmtree(K,ignore_errors=True); D=R+'datapack/'; shutil.rmtree(D,ignore_errors=True)
def J(p,o): os.makedirs(os.path.dirname(p),exist_ok=True); json.dump(o,open(p,'w'),ensure_ascii=False,indent=1)
A=K+'assets/mrsculk/'
J(K+'pack.mcmeta',{"pack":{"description":"MrSculk_M","min_format":75,"max_format":9999}})
def tex(src,name): os.makedirs(A+'textures/item',exist_ok=True); shutil.copy(F+'assets/mrsculk/textures/'+src,A+f'textures/item/{name}.png')
def item(n): J(A+f'items/{n}.json',{"model":{"type":"minecraft:model","model":f"mrsculk:item/{n}"}})
for n in('warden_core','soul_blade','soul_scythe','soul_maul','boss_spawn_egg','hunter_shotgun'):
    tex(f'item/{n}.png',n); item(n); shutil.copytree if 0 else None
    os.makedirs(A+'models/item',exist_ok=True); shutil.copy(F+f'assets/mrsculk/models/item/{n}.json',A+f'models/item/{n}.json')
tex('mob_effect/infection.png','skin'); item('skin'); J(A+'models/item/skin.json',{"parent":"minecraft:item/generated","textures":{"layer0":"mrsculk:item/skin"}})
os.makedirs(A+'textures/block',exist_ok=True)
for n in('infection_heart','implant_table_top','implant_table_side','implant_table_bottom'): shutil.copy(F+f'assets/mrsculk/textures/block/{n}.png',A+f'textures/block/{n}.png')
for n in('implant_table','infection_heart'):
    J(A+f'items/{n}.json',{"model":{"type":"minecraft:model","model":f"mrsculk:block/{n}"}})
    os.makedirs(A+'models/block',exist_ok=True)
J(A+'models/block/infection_heart.json',{"parent":"minecraft:block/cube_all","textures":{"all":"mrsculk:block/infection_heart"}})
# a full cube here: it has to hide the lodestone beneath it
J(A+'models/block/implant_table.json',{"parent":"minecraft:block/cube_bottom_top","textures":{"top":"mrsculk:block/implant_table_top","side":"mrsculk:block/implant_table_side","bottom":"mrsculk:block/implant_table_bottom"}})
for a,b in(('entity/boss.png','boss'),('entity/boss_glow.png','boss_glow'),('entity/sculk_skin.png','sculk_skin'),('entity/sculk_skin_glow.png','sculk_skin_glow'),('entity/growth.png','growth'),('entity/growth_glow.png','growth_glow')): tex(a,b)
def cube(x,y,z,w,h,d,u,v,t,grow=0,light=0):
    "limb space (y down) to an element, faces taken from Minecraft's box unwrap on a 64x64 sheet"
    q=lambda a,b,c,e:[round(k/4,4) for k in(a,b,c,e)]
    s=lambda a,b,ww,hh:q(a+ww,b+hh,a,b)
    o={"from":[round(8+k-grow,4) for k in(x,y,z)],"to":[round(8+k+grow,4) for k in(x+w,y+h,z+d)],"faces":{
      "west":{"uv":s(u,v+d,d,h)},"north":{"uv":s(u+d,v+d,w,h)},"east":{"uv":s(u+d+w,v+d,d,h)},"south":{"uv":s(u+2*d+w,v+d,w,h)},
      "down":{"uv":q(u+d,v,u+d+w,v+d)},"up":{"uv":q(u+d+w,v,u+d+2*w,v+d)}}}
    for f in o["faces"].values(): f["texture"]="#"+t
    if light: o["light_emission"]=15; o["shade"]=False
    return o
def model(n,tx,els):
    item(n); J(A+f'models/item/{n}.json',{"textures":{**{k:"mrsculk:item/"+v for k,v in tx.items()},"particle":"mrsculk:item/growth"},"elements":els})
T={"b":"boss","g":"boss_glow"}
def limb(n,box,uv,over):
    # MrSculk_M's own skin: second layer as on a player (0.5 on the head, 0.25 elsewhere), and what shines on it lit in place
    x,y,z,w,h,d=box; o=.5 if n=='boss_head' else .25
    model(n,T,[cube(x,y,z,w,h,d,*uv,"b"),cube(x,y,z,w,h,d,*over,"b",o),cube(x,y,z,w,h,d,*uv,"g",.02,1),cube(x,y,z,w,h,d,*over,"g",o+.02,1)])
limb('boss_head',(-4,-8,-4,8,8,8),(0,0),(32,0)); limb('boss_body',(-4,0,-2,8,12,4),(16,16),(16,32))
limb('boss_arm_r',(-2,-2,-2,3,12,4),(40,16),(40,32)); limb('boss_arm_l',(-1,-2,-2,3,12,4),(32,48),(48,48))
limb('boss_leg_r',(-2,0,-2,4,12,4),(0,16),(0,32)); limb('boss_leg_l',(-2,0,-2,4,12,4),(16,48),(0,48))
W={"b":"growth","g":"growth_glow"}
def both(*a): return [cube(*a,"b"),cube(*a,"g",.03,1)]
model('core',W,[cube(-1.5,-1.5,-1.5,3,3,3,0,0,"b",0,1)])
# ribs: four a side on one hinge, each stepping forward and in across the Core, bone growing paler to the tip
def door(sign):
    e=[]
    for y in (2.5,4.3,6.3,8.0):
        for x0,w,dy,h,z0,d,u in((0,1.5,0,1,-.9,1,32),(1.3,1.4,.1,.8,-1.5,.8,40),(2.5,1.2,.2,.6,-1.9,.6,48)):
            x=-(x0+w) if sign>0 else x0
            e.append(cube(x,y+dy,z0,w,h,d,u,16,"b"))
    return e
model('ribs_l',W,door(1)); model('ribs_r',W,door(-1))
def plane(x,y,z,w,h,u,v,t,flip=False,light=0):
    uv=[(u+w)/4,(v+h)/4,u/4,v/4]
    if flip: uv=[uv[2],uv[1],uv[0],uv[3]]
    back=[uv[2],uv[1],uv[0],uv[3]]
    o={"from":[8+x,8+y,8+z],"to":[8+x+w,8+y+h,8+z],"faces":{"north":{"uv":uv,"texture":"#"+t},"south":{"uv":back,"texture":"#"+t}}}
    if light:o["light_emission"]=15;o["shade"]=False
    return o
def sheet(x,y,w,h,u,v,tw,th,t,flip=False,light=0):
    "a flat sheet w by h showing tw by th texels"
    uv=[(u+tw)/4,(v+th)/4,u/4,v/4]
    if flip: uv=[uv[2],uv[1],uv[0],uv[3]]
    back=[uv[2],uv[1],uv[0],uv[3]]
    o={"from":[8+x,8+y,8],"to":[8+x+w,8+y+h,8],"faces":{"north":{"uv":uv,"texture":"#"+t},"south":{"uv":back,"texture":"#"+t}}}
    if light:o["light_emission"]=15;o["shade"]=False
    return o
# his antlers, six by six beside the head
model('ear_l',W,[sheet(0,-3.42,6,6,0,32,10,10,"b")])
model('ear_r',W,[sheet(-6,-3.42,6,6,0,32,10,10,"b",1)])
def seg(ear):
    e=both(-1,-1,0,2,2,5.3,0,8)
    if ear: e+=[plane(-3,-3.4,2,6,3,20,8,"b"),plane(-3,-3.4,1.98,6,3,20,8,"g",0,1),plane(-3,-3.4,2.02,6,3,20,8,"g",0,1)]
    return e
model('seg',W,seg(0)); model('seg_ear',W,seg(1))
model('echo_mark',W,[cube(-3,-7.5,-3,6,15,6,0,8,"b",0,1)])
# worn flesh: the top half of a skin sheet is exactly the classic armour sheet
sk=Image.open(F+'assets/mrsculk/textures/entity/sculk_skin.png').crop((0,0,64,32))
for l in('humanoid','humanoid_leggings'):
    os.makedirs(A+f'textures/entity/equipment/{l}',exist_ok=True); sk.save(A+f'textures/entity/equipment/{l}/sculk.png')
J(A+'equipment/sculk.json',{"layers":{l:[{"texture":"mrsculk:sculk"}] for l in('humanoid','humanoid_leggings')}})
def zipd(src,out):
    os.makedirs(os.path.dirname(out),exist_ok=True)
    with zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED) as z:
        for r,_,fs in sorted(os.walk(src)):
            for f in sorted(fs):
                p=os.path.join(r,f); i=zipfile.ZipInfo(os.path.relpath(p,src),(2026,1,1,0,0,0)); i.compress_type=zipfile.ZIP_DEFLATED; z.writestr(i,open(p,'rb').read())
PK=P+'pack/mrsculk-pack-2.zip'
zipd(K,PK); open(R+'pack.sha1','w').write(hashlib.sha1(open(PK,'rb').read()).hexdigest())
# datapack
J(D+'pack.mcmeta',{"pack":{"description":"MrSculk_M","min_format":94,"max_format":9999}})
def comp(id,name,rar):
    return {"type":"minecraft:item","name":"minecraft:echo_shard","functions":[{"function":"minecraft:set_components","components":{"minecraft:custom_data":{"PublicBukkitValues":{"mrsculk:id":id}},"minecraft:item_model":"mrsculk:"+id,"minecraft:item_name":name,"minecraft:rarity":rar,"minecraft:max_stack_size":1}}]}
def fix(o):
    if isinstance(o,list): return [fix(x) for x in o]
    if isinstance(o,dict):
        if o.get("name")=="mrsculk:warden_core": return {**comp("warden_core","Ядро Вардена","epic"),"weight":o.get("weight",1)}
        return {k:fix(v) for k,v in o.items()}
    return o
# a child of a vanilla root: this version refuses to start on a visible root that has no background
J(D+'data/mrsculk/advancement/masochist.json',{"parent":"minecraft:adventure/root","display":{"icon":{"id":"minecraft:cat_spawn_egg"},"title":"Мазохист","description":"Убить кошку на глазах у MrSculk_M","frame":"challenge","show_toast":True,"announce_to_chat":True,"hidden":True},"criteria":{"cat":{"trigger":"minecraft:impossible"}}})
LT='data/mrsculk/loot_table/chests/'
# journals and the Core are added by the plugin itself; the tables hold the rest
for n,skip in(('lab_journals',4),('lab_core',1),('hunt_supplies',0)):
    t=json.load(open(F+LT+n+'.json')); t['pools']=t['pools'][skip:]; J(D+LT+n+'.json',t)
for n in('worldgen/structure/lab.json','worldgen/structure_set/lab.json','worldgen/template_pool/lab.json'):
    os.makedirs(os.path.dirname(D+'data/mrsculk/'+n),exist_ok=True); shutil.copy(F+'data/mrsculk/'+n,D+'data/mrsculk/'+n)
# lab: same rooms, with the two modded blocks as vanilla blocks under displays
src=open(os.path.dirname(os.path.abspath(__file__))+'/lab.py').read(); a=src.index('# lab NBT'); b=src.index('# preview sheet'); lab=src[a:b]
lab=lab.replace("'mrsculk:implant_table'","'lodestone'").replace("'mrsculk:infection_heart'","'sculk_catalyst',{\"bloom\":\"false\"}").replace('"entities":[]','"entities":ENT')
lab=lab.replace("D+'structure","OUT+'structure")
lab=lab.replace("t,p=payload({\"DataVersion","""class Dbl(float): pass
class Flt(float): pass
_p=payload
def payload(v):
  if isinstance(v,Dbl): return 6,struct.pack('>d',v)
  if isinstance(v,Flt): return 5,struct.pack('>f',v)
  if isinstance(v,dict):
    o=b''
    for k,x in v.items(): t,q=payload(x); o+=bytes([t])+nstr(k)+q
    return 10,o+b'\\0'
  if isinstance(v,list) and v:
    ps=[payload(x) for x in v]; return 9,bytes([ps[0][0]])+struct.pack('>i',len(v))+b''.join(q for _,q in ps)
  return _p(v)
def ent(id,x,y,z):
  c=[Dbl(x+.5),Dbl(y+.5),Dbl(z+.5)]; s=Flt(1.004); o=Flt(0); i=Flt(1)
  return {"pos":c,"blockPos":[x,y,z],"nbt":{"id":"minecraft:item_display","Tags":["mrsculk_block_"+id],"item":{"id":"minecraft:echo_shard","count":1,"components":{"minecraft:item_model":"mrsculk:"+id}},"transformation":{"translation":[o,o,o],"left_rotation":[o,o,o,i],"scale":[s,s,s],"right_rotation":[o,o,o,i]},"brightness":{"sky":9,"block":9}}}
ENT=[ent('implant_table',8,1,7),ent('infection_heart',14,1,7)]
t,p=payload({"DataVersion""",1)
import random
OUT=D+'data/mrsculk/'
exec(lab)
print(os.path.getsize(PK),open(R+'pack.sha1').read())
