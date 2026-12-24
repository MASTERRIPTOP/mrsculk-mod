import json,os,random,math,gzip,struct,io
from PIL import Image
R='/home/claude/mrsculk-mod/src/main/resources/'
A=R+'assets/mrsculk/';D=R+'data/mrsculk/'
def J(p,o):
    os.makedirs(os.path.dirname(p),exist_ok=True); json.dump(o,open(p,'w'),ensure_ascii=False,indent=2)
def S(im,p):
    p=A+'textures/'+p; os.makedirs(os.path.dirname(p),exist_ok=True); im.save(p)
rnd=random.Random(7)
DARK=[(5,14,20),(7,20,28),(9,28,36),(12,38,46),(13,50,58)]
GL=[(16,120,132),(41,223,235),(160,250,250)]
def noise(w,h,cell=1,seed=0):
    r=random.Random(seed); g=[[r.random() for _ in range(w//cell+2)] for _ in range(h//cell+2)]
    return lambda x,y:g[y//cell][x//cell]
def sculk(x,y,n1,n2):
    v=n1(x,y)*.6+n2(x,y)*.4
    return DARK[min(4,int(v*5))]
# player skin patches, 64x64 layout
im=Image.new('RGBA',(64,64)); gl=Image.new('RGBA',(64,64))
n1=noise(64,64,1,1);n2=noise(64,64,3,2);cov=noise(64,64,2,3);cov2=noise(64,64,5,4)
def patch(x0,y0,w,h,density):
    for y in range(y0,y0+h):
        for x in range(x0,x0+w):
            v=cov(x,y)*.55+cov2(x,y)*.45
            d=density(x-x0,y-y0) if callable(density) else density
            if v<d:
                im.putpixel((x,y),sculk(x,y,n1,n2)+(255,))
                if rnd.random()<.07: 
                    c=rnd.choice(GL); im.putpixel((x,y),c+(255,)); gl.putpixel((x,y),c+(255,))
# base layer only: head, body, arms, legs. The face (8..16, 8..16) stays clear for the player's own skin.
patch(8,0,16,8,.5); patch(0,8,8,8,.42); patch(16,8,16,8,.42)
patch(20,16,16,4,.5); patch(16,20,4,12,.45); patch(28,20,4,12,.45); patch(32,20,8,12,.62)
patch(20,20,8,12,lambda x,y:.75 if abs(x-3.5)+abs(y-5)<4.5 else .3)
for ax,ay in ((40,16),(32,48)): patch(ax,ay+4,16,12,lambda x,y:.25+y*.045)
for ax,ay in ((0,16),(16,48)): patch(ax,ay+4,16,12,lambda x,y:.2+y*.04)
S(im,'entity/sculk_skin.png'); S(gl,'entity/sculk_skin_glow.png')
# growth sheet
im=Image.new('RGBA',(64,64)); gl=Image.new('RGBA',(64,64))
def P(x,y,c,g=False):
    im.putpixel((x,y),c+(255,)); 
    if g: gl.putpixel((x,y),c+(255,))
for y in range(6):
    for x in range(12):
        P(x,y,rnd.choice([(41,223,235),(120,245,248),(20,160,175),(200,255,255)]),True)
for y in range(8,20):
    for x in range(0,18):
        P(x,y,sculk(x,y,n1,n2)); 
        if rnd.random()<.09: P(x,y,rnd.choice(GL[:2]),True)
for y in range(8,12):
    for x in range(20,30):
        if (x%3!=0) and y>=8+(x%2): P(x,y,rnd.choice([(18,110,120),(41,180,190)]),y==8+(x%2))
for y in range(0,10):
    for x in range(32,50):
        P(x,y,rnd.choice([(176,184,150),(150,160,130),(120,132,112)]))
# sensor ears: branching plume
ear=["......A.","...A..B.",".A.B..BA",".B.BA.BB",".BABB.CB","ABBCBACB","BBCCBBC.",".BCCCCC.","..CCCCB.","..CCCB..",".DCCB...","DDC....."]
for y,row in enumerate(ear):
    for x,ch in enumerate(row):
        c={'A':(120,245,248),'B':(20,140,150),'C':(12,72,82),'D':(9,40,48)}.get(ch)
        if c: P(x,32+y,c,ch in 'AB')
for y in range(12):
    for x in range(8):
        if im.getpixel((x,32+y))[3]: im.putpixel((8+x,32+y),im.getpixel((x,32+y))); gl.putpixel((8+x,32+y),gl.getpixel((x,32+y)))
S(im,'entity/growth.png'); S(gl,'entity/growth_glow.png')
# blocks
def blk(f):
    i=Image.new('RGBA',(16,16)); [i.putpixel((x,y),f(x,y)+(255,)) for x in range(16) for y in range(16)]; return i
b1=noise(16,16,1,11);b2=noise(16,16,2,12)
def heart(x,y):
    d=math.hypot(x-7.5,y-7.5)
    if d<2.2: return (200,255,255)
    if d<3.6: return (41,223,235)
    if d<4.6: return (16,120,132)
    a=math.atan2(y-7.5,x-7.5)
    if abs(math.sin(a*3+d*.6))<.2 and d<8: return (20,150,162)
    return sculk(x,y,b1,b2)
S(blk(heart),'block/infection_heart.png')
def tile(x,y):
    v=int(b1(x,y)*10); return (44+v,44+v,50+v) if x%8 and y%8 else (28,28,32)
def side(x,y):
    if y<3: return (70+int(b1(x,y)*12),)*2+(82,)
    if y>12 and b2(x,y)>.35: return sculk(x,y,b1,b2)
    if 5<=y<=8 and x in(4,11): return (41,223,235)
    return tile(x,y)
def top(x,y):
    if x in(0,15) or y in(0,15): return (74,74,84)
    d=math.hypot(x-7.5,y-7.5)
    if d<2.6: return (6,22,30)
    if d<3.5: return (41,223,235)
    if (abs(x-7.5)<1 or abs(y-7.5)<1): return (120,40,44) if b1(x,y)>.45 else (84,26,30)
    return (96+int(b1(x,y)*14),)*2+(110,)
S(blk(side),'block/implant_table_side.png');S(blk(top),'block/implant_table_top.png');S(blk(tile),'block/implant_table_bottom.png')
# items
def art(rows,pal,p):
    i=Image.new('RGBA',(16,16))
    for y,r in enumerate(rows):
        for x,c in enumerate(r):
            if c in pal: i.putpixel((x,y),pal[c]+(255,))
    S(i,'item/'+p)
pal={'k':(5,14,20),'d':(9,34,42),'m':(12,62,72),'t':(16,120,132),'c':(41,223,235),'w':(200,255,255),'b':(150,160,130),'h':(60,66,58)}
art(["................",".....kk..kk.....","....kddkkddk....","...kdmtddtmdk...","..kdmtcttctmdk..","..kdtccwwcctdk..",".bkdtcwwwwctdkb.",".bkmtcwwwwctmkb.","..kdtccwwcctdk..",".bkdmtccccctdkb.",".bbkdmtcctmdkbb.","..bbkdmttmdkbb..","....bkdmmdkb....",".....bkddkb.....","......bkkb......","................"],pal,'warden_core.png')
def line(i,pts):
    for x,y,c in pts:
        if 0<=x<16 and 0<=y<16: i.putpixel((x,y),pal[c]+(255,))
i=Image.new('RGBA',(16,16))
for k in range(10):
    x,y=5+k,10-k; line(i,[(x-1,y-1,'k'),(x,y-1,'t'),(x,y,'c' if k%3 else 'w'),(x+1,y,'m'),(x+1,y+1,'k')])
line(i,[(3,8,'b'),(4,9,'b'),(5,10,'t'),(6,11,'b'),(7,12,'b'),(4,11,'h'),(3,12,'h'),(2,13,'d'),(1,14,'c'),(2,14,'k'),(1,13,'k')])
S(i,'item/soul_blade.png')
i=Image.new('RGBA',(16,16))
for k in range(12): line(i,[(1+k,14-k,'h'),(2+k,14-k,'k')])
for a in range(60):
    t=a/59; ang=math.radians(-35-165*t); r=8.2; x=9+math.cos(ang)*r*.95; y=9+math.sin(ang)*r; w=3*(1-t)+.6
    for q in range(int(w*2)+1):
        o=q/2; xx=round(x-math.cos(ang)*o); yy=round(y-math.sin(ang)*o); line(i,[(xx,yy,'w' if o==0 and a%4==0 else 'c' if o<.6 else 't' if o<1.6 else 'd')])
S(i,'item/soul_scythe.png')
i=Image.new('RGBA',(16,16))
for k in range(9): line(i,[(1+k,14-k,'h'),(2+k,14-k,'k')])
for y in range(16):
    for x in range(16):
        u=(x+ (15-y))/2-0; v=(x-(15-y))
        if 8.5<=u<=13.2 and abs(v)<=6:
            e=u<9.2 or u>12.6 or abs(v)>5
            line(i,[(x,y,'k' if e else rnd.choice('dmdmt') if abs(v)>1.5 else 'c' if (x+y)%2 else 'w')])
S(i,'item/soul_maul.png')
i=Image.new('RGBA',(18,18))
for y in range(18):
    for x in range(18):
        d=math.hypot(x-8.5,y-8.5)
        if d<7.5: i.putpixel((x,y),(sculk(x%16,y%16,b1,b2) if (d>2.5 and abs(math.sin(math.atan2(y-8.5,x-8.5)*2.5+d*.5))>.35) else (41,223,235))+(255,))
S(i,'mob_effect/infection.png')
# boss skin, painted after the friend's own character
bs=Image.new('RGBA',(64,64)); gw=Image.new('RGBA',(64,64)); q=random.Random(21)
def R_(x,y,w,h,f):
    for yy in range(h):
        for xx in range(w):
            c=f(xx,yy) if callable(f) else f
            if c: bs.putpixel((x+xx,y+yy),c+(255,))
def shade(c,j=8):
    d=q.randint(-j,j); return tuple(max(0,min(255,v+d)) for v in c)
HAIR=[(18,54,62),(18,60,68),(20,38,46),(16,30,38)]
hair=lambda x,y:q.choice(HAIR); BLK=(12,12,14); G=(90,116,92); GD=(72,94,76); RD=(128,60,62); PL=(74,14,20); PD=(42,10,14); PR=(100,32,38)
R_(8,0,8,8,hair); R_(16,0,8,8,lambda x,y:shade((10,16,22),3)); R_(0,8,32,8,hair)
R_(8,8,8,8,lambda x,y: hair(x,y) if y<4 or x in(0,7) or (y==5 and x==4) else BLK)
for x,c in((1,(130,196,255)),(2,(150,250,255)),(5,(150,250,255)),(6,(130,196,255))):
    bs.putpixel((8+x,12),c+(255,)); gw.putpixel((8+x,12),c+(255,))
R_(40,0,8,8,lambda x,y:q.choice(HAIR) if q.random()<.6 else None); R_(32,8,32,4,lambda x,y:q.choice(HAIR) if q.random()<.55 else None)
R_(16,16,24,16,lambda x,y:shade(G,5)); R_(16,30,24,2,lambda x,y:shade(GD,4))
scarf=lambda x,y:(166,46,54) if (x//1)%2==0 else (240,236,230)
R_(20,16,8,4,scarf); R_(16,20,24,2,scarf)
logo=["..bb....",".bbbb...","..bkbr..","..bbbb..","...b....","..bbb...","..bbb...","..b.b..."]
for y,row in enumerate(logo):
    for x,ch in enumerate(row):
        c={'b':(124,96,84),'k':(48,46,44),'r':(136,62,62)}.get(ch)
        if c: bs.putpixel((20+x,23+y),c+(255,))
def sleeve(x,y):
    if y in(3,8): return shade(RD,4)
    if y in(5,6) and (x+y)%2==0: return (236,236,236)
    return shade(G,5)
for ax,ay in((40,16),(32,48)): R_(ax+4,ay,8,4,lambda x,y:shade(G,5)); R_(ax,ay+4,16,12,sleeve)
def trouser(x,y):
    if y==0: return shade(GD,4)
    if y==11: return (190,184,184) if 4<=x<8 else shade(PR,4)
    return shade(PR if x%4==0 and y%4 in(1,2) else PD if (y//2)%2 else PL,3)
for ax,ay in((0,16),(16,48)): R_(ax+4,ay,8,4,lambda x,y:shade(PD,3)); R_(ax,ay+4,16,12,trouser)
S(bs,'entity/boss.png')
sg=Image.open(A+'textures/entity/sculk_skin_glow.png'); sg.paste(gw,(0,0),gw)
S(sg,'entity/boss_glow.png')
i=Image.new('RGBA',(16,16))
for y in range(16):
    for x in range(16):
        d=math.hypot((x-7.5)/5.2,(y-8.5)/(6.8 if y<9 else 5.8))
        if d<1: i.putpixel((x,y),((41,223,235) if rnd.random()<.12 else sculk(x,y,b1,b2) if d<.86 else (5,14,20))+(255,))
for x in(5,6,9,10): i.putpixel((x,8),(150,250,255,255))
S(i,'item/boss_spawn_egg.png')
# models
for n in ('warden_core','soul_blade','soul_scythe','soul_maul','boss_spawn_egg'):
    J(A+f'items/{n}.json',{"model":{"type":"minecraft:model","model":f"mrsculk:item/{n}"}})
    m={"parent":"minecraft:item/generated" if n in('warden_core','boss_spawn_egg') else "minecraft:item/handheld","textures":{"layer0":f"mrsculk:item/{n}"}}
    if n in('soul_scythe','soul_maul'):
        s=1.35
        m["display"]={"thirdperson_righthand":{"rotation":[0,-90,55],"translation":[0,6.5,1],"scale":[s,s,s]},"thirdperson_lefthand":{"rotation":[0,90,-55],"translation":[0,6.5,1],"scale":[s,s,s]}}
    J(A+f'models/item/{n}.json',m)
for n in ('implant_table','infection_heart'):
    J(A+f'items/{n}.json',{"model":{"type":"minecraft:model","model":f"mrsculk:block/{n}"}})
    J(A+f'blockstates/{n}.json',{"variants":{"":{"model":f"mrsculk:block/{n}"}}})
J(A+'models/block/infection_heart.json',{"parent":"minecraft:block/cube_all","textures":{"all":"mrsculk:block/infection_heart"}})
def el(f,t,faces): return {"from":f,"to":t,"faces":{k:{"texture":v,"uv":uv} for k,(v,uv) in faces.items()}}
J(A+'models/block/implant_table.json',{"parent":"minecraft:block/block","textures":{"top":"mrsculk:block/implant_table_top","side":"mrsculk:block/implant_table_side","bottom":"mrsculk:block/implant_table_bottom","particle":"mrsculk:block/implant_table_side"},"elements":[
 el([0,10,0],[16,13,16],{"up":("#top",[0,0,16,16]),"down":("#bottom",[0,0,16,16]),**{s:("#side",[0,0,16,3]) for s in("north","south","east","west")}}),
 el([2,0,2],[14,10,14],{"down":("#bottom",[2,2,14,14]),**{s:("#side",[2,5,14,15]) for s in("north","south","east","west")}})]})
# lang
ru={"itemGroup.mrsculk":"MrSculk_M","item.mrsculk.warden_core":"Ядро Вардена","item.mrsculk.warden_core.hint1":"Вживи его на столе, и человек исчезнет.","item.mrsculk.warden_core.hint2":"Скалк-существу Ядро возвращает прочность.",
"item.mrsculk.soul_blade":"Клинок душ","item.mrsculk.soul_blade.hint":"Удар лечит хозяина","item.mrsculk.soul_scythe":"Коса душ","item.mrsculk.soul_scythe.hint":"Удар задевает всех рядом с целью","item.mrsculk.soul_maul":"Молот тишины","item.mrsculk.soul_maul.hint":"Подбрасывает цель в воздух",
"block.mrsculk.implant_table":"Стол вживления","block.mrsculk.infection_heart":"Сердце заражения","effect.mrsculk.infection":"Скалк-заражение",
"key.category.mrsculk.main":"MrSculk_M","key.mrsculk.0":"Щупальца","key.mrsculk.1":"Эхолокация","key.mrsculk.2":"Звуковой удар","key.mrsculk.3":"Масса","key.mrsculk.4":"Оружие душ","key.mrsculk.5":"Заражение",
"hud.mrsculk.core":"Ядро","hud.mrsculk.exposed":"ЯДРО ОТКРЫТО %s","hud.mrsculk.souls":"Души: %s","hud.mrsculk.mass":"Масса: %s",
"msg.mrsculk.table":"Нужно Ядро Вардена","msg.mrsculk.no_souls":"Не хватает душ, нужно %s","msg.mrsculk.core_full":"Ядро и так цело","msg.mrsculk.core_healed":"Ядро снова цело","msg.mrsculk.rejected":"Ядро отвергает твоё тело",
"msg.mrsculk.become":"§3Сердце остановилось. Вместо него бьётся Ядро. Ты больше не человек.","msg.mrsculk.exposed":"§cЯдро открыто!","msg.mrsculk.shattered":"§3Ядро %s разбито. Наступила тишина.","msg.mrsculk.rise":"§3Глубина возвращает тебя","msg.mrsculk.echo":"Услышано живых: %s","msg.mrsculk.free_hand":"Освободи руку","msg.mrsculk.infection_off":"Заражение мира выключено на этом сервере","msg.mrsculk.no_target":"Некого заражать","msg.mrsculk.too_strong":"Слишком силён для заражения","msg.mrsculk.weaken":"Сначала ослабь цель до половины здоровья","msg.mrsculk.max_allies":"Больше союзников не удержать",
"cmd.mrsculk.on":"%s теперь скалк-существо","cmd.mrsculk.off":"%s снова человек","cmd.mrsculk.souls":"Душ у %s: %s"}
en={"itemGroup.mrsculk":"MrSculk_M","item.mrsculk.warden_core":"Warden Core","item.mrsculk.warden_core.hint1":"Implant it at the table, and the human is gone.","item.mrsculk.warden_core.hint2":"Restores a sculk being's Core.",
"item.mrsculk.soul_blade":"Soul Blade","item.mrsculk.soul_blade.hint":"Hits heal the wielder","item.mrsculk.soul_scythe":"Soul Scythe","item.mrsculk.soul_scythe.hint":"Hits reach everyone near the target","item.mrsculk.soul_maul":"Maul of Silence","item.mrsculk.soul_maul.hint":"Launches the target upward",
"block.mrsculk.implant_table":"Implant Table","block.mrsculk.infection_heart":"Infection Heart","effect.mrsculk.infection":"Sculk Infection",
"key.category.mrsculk.main":"MrSculk_M","key.mrsculk.0":"Tentacles","key.mrsculk.1":"Echolocation","key.mrsculk.2":"Sonic boom","key.mrsculk.3":"Mass","key.mrsculk.4":"Soul weapon","key.mrsculk.5":"Infect",
"hud.mrsculk.core":"Core","hud.mrsculk.exposed":"CORE EXPOSED %s","hud.mrsculk.souls":"Souls: %s","hud.mrsculk.mass":"Mass: %s",
"msg.mrsculk.table":"A Warden Core is needed","msg.mrsculk.no_souls":"Not enough souls, %s needed","msg.mrsculk.core_full":"The Core is already whole","msg.mrsculk.core_healed":"The Core is whole again","msg.mrsculk.rejected":"The Core rejects your body",
"msg.mrsculk.become":"§3Your heart has stopped. The Core beats in its place. You are no longer human.","msg.mrsculk.exposed":"§cYour Core is exposed!","msg.mrsculk.shattered":"§3The Core of %s is shattered. Silence falls.","msg.mrsculk.rise":"§3The deep returns you","msg.mrsculk.echo":"Living things heard: %s","msg.mrsculk.free_hand":"Empty your hand first","msg.mrsculk.infection_off":"World infection is off on this server","msg.mrsculk.no_target":"Nobody to infect","msg.mrsculk.too_strong":"Too strong to infect","msg.mrsculk.weaken":"Weaken the target to half health first","msg.mrsculk.max_allies":"You cannot hold more allies",
"cmd.mrsculk.on":"%s is now a sculk being","cmd.mrsculk.off":"%s is human again","cmd.mrsculk.souls":"Souls of %s: %s"}
ru.update({"hud.mrsculk.bar":"Ядро   Души: %s   Масса: %s","hud.mrsculk.bar_exposed":"ЯДРО ОТКРЫТО %s   Души: %s   Масса: %s","msg.mrsculk.cooldown":"%s: ещё %s с","msg.mrsculk.keys":"Клавиши: %s щупальца, %s эхолокация, %s звуковой удар, %s масса, %s оружие душ, %s заражение, %s шторм. Меняются в настройках управления.","msg.mrsculk.totem":"§3Тотем не признаёт в тебе живого","key.mrsculk.6":"Шторм щупалец","entity.mrsculk.boss":"MrSculk_M, порождение тишины","entity.mrsculk.minion":"Заражённый","item.mrsculk.boss_spawn_egg":"Яйцо призыва MrSculk_M",
"msg.mrsculk.phase1":"§3«Ты режешь меня. Я учусь.»","msg.mrsculk.phase2":"§4«Тишина. Для всех.»",
"hunt.mrsculk.open_boss":"§3Охота на MrSculk_M!%s Сбор: %s сек.","hunt.mrsculk.open_player":"§3Охота! Монстр: %s. Сбор: %s сек.","hunt.mrsculk.join_button":"[ВСТУПИТЬ]","hunt.mrsculk.no_lobby":"Сейчас набора на охоту нет","hunt.mrsculk.you_are_prey":"Ты сегодня монстр","hunt.mrsculk.joined":"%s идёт на охоту (охотников: %s)","hunt.mrsculk.nobody":"Охота отменена: не хватает игроков","hunt.mrsculk.building":"Из глубины поднимается мёртвый город...","hunt.mrsculk.stopped":"Охота остановлена","hunt.mrsculk.busy":"Охота уже идёт",
"hunt.mrsculk.title_hunter":"§bНайди и разбей Ядро","hunt.mrsculk.title_monster":"§4Они пришли за тобой","hunt.mrsculk.timer":"Охотников: %s   Осталось %s","hunt.mrsculk.seen":"§cМонстр выдал себя!","hunt.mrsculk.fell":"§7%s выбывает. Осталось охотников: %s","hunt.mrsculk.won":"§bПобеда","hunt.mrsculk.lost":"§4Поражение","hunt.mrsculk.end_hunters":"§bОхотники победили: Ядро разбито","hunt.mrsculk.end_monster":"§4Монстр победил: город снова молчит"})
en.update({"hud.mrsculk.bar":"Core   Souls: %s   Mass: %s","hud.mrsculk.bar_exposed":"CORE EXPOSED %s   Souls: %s   Mass: %s","msg.mrsculk.cooldown":"%s: %s s left","msg.mrsculk.keys":"Keys: %s tentacles, %s echolocation, %s sonic boom, %s mass, %s soul weapon, %s infect, %s storm. Change them in Controls.","msg.mrsculk.totem":"§3The totem sees nothing alive in you","key.mrsculk.6":"Tentacle storm","entity.mrsculk.boss":"MrSculk_M, Spawn of Silence","entity.mrsculk.minion":"Infected","item.mrsculk.boss_spawn_egg":"MrSculk_M Spawn Egg",
"msg.mrsculk.phase1":"§3\"You cut me. I learn.\"","msg.mrsculk.phase2":"§4\"Silence. For everyone.\"",
"hunt.mrsculk.open_boss":"§3The hunt for MrSculk_M!%s Gathering: %s s.","hunt.mrsculk.open_player":"§3The hunt! Monster: %s. Gathering: %s s.","hunt.mrsculk.join_button":"[JOIN]","hunt.mrsculk.no_lobby":"No hunt is gathering now","hunt.mrsculk.you_are_prey":"You are the monster this time","hunt.mrsculk.joined":"%s joins the hunt (hunters: %s)","hunt.mrsculk.nobody":"Hunt cancelled: not enough players","hunt.mrsculk.building":"A dead city rises from the deep...","hunt.mrsculk.stopped":"The hunt was stopped","hunt.mrsculk.busy":"A hunt is already on",
"hunt.mrsculk.title_hunter":"§bFind and break the Core","hunt.mrsculk.title_monster":"§4They came for you","hunt.mrsculk.timer":"Hunters: %s   Left %s","hunt.mrsculk.seen":"§cThe monster gave itself away!","hunt.mrsculk.fell":"§7%s is out. Hunters left: %s","hunt.mrsculk.won":"§bVictory","hunt.mrsculk.lost":"§4Defeat","hunt.mrsculk.end_hunters":"§bThe hunters won: the Core is broken","hunt.mrsculk.end_monster":"§4The monster won: the city is silent again"})
assert ru.keys()==en.keys()
J(A+'lang/ru_ru.json',ru);J(A+'lang/en_us.json',en)
# recipes, drops, tags
def rec(n,pat,key): J(D+f'recipe/{n}.json',{"type":"minecraft:crafting_shaped","category":"misc","pattern":pat,"key":key,"result":{"count":1,"id":f"mrsculk:{n}"}})
rec('warden_core',["ECE","CHC","ECE"],{"E":"minecraft:echo_shard","C":"minecraft:sculk_catalyst","H":"minecraft:heart_of_the_sea"})
rec('implant_table',["III","SDS","DDD"],{"I":"minecraft:iron_ingot","S":"minecraft:sculk","D":"minecraft:deepslate_tiles"})
rec('infection_heart',["SSS","SCS","SSS"],{"S":"minecraft:sculk","C":"minecraft:sculk_catalyst"})
for n in('implant_table','infection_heart'):
    J(D+f'loot_table/blocks/{n}.json',{"type":"minecraft:block","pools":[{"rolls":1,"entries":[{"type":"minecraft:item","name":f"mrsculk:{n}"}],"conditions":[{"condition":"minecraft:survives_explosion"}]}]})
J(R+'data/minecraft/tags/block/mineable/pickaxe.json',{"values":["mrsculk:implant_table"]})
J(R+'data/minecraft/tags/block/mineable/hoe.json',{"values":["mrsculk:infection_heart"]})
J(R+'data/minecraft/tags/item/swords.json',{"values":["mrsculk:soul_blade","mrsculk:soul_scythe","mrsculk:soul_maul"]})
# journals
books=[("Журнал I: Сифт",["Запись 1.\n\nРазлом, который пиглины зовут Сифтом, снова открылся. Мы подняли из него первую пробу.\n\nОна тёплая. И она слушает.","Запись 4.\n\nВещество растёт на всём, что когда-то жило. Оно не ест плоть, оно запоминает её.\n\nНазвали скалком."]),
("Журнал II: Пленник",["Запись 11.\n\nДля опытов нужен живой образец. Стража привела шпиона с поверхности. Имени он не назвал.\n\nТеперь оно ему и не понадобится.","Запись 13.\n\nСовет разрешил главное: сердце заменим Ядром Стража. Стол готов."]),
("Журнал III: Вживление",["Запись 17.\n\nЯдро прижилось за минуту. Сердце мы вынули, а он продолжал дышать.\n\nПотом перестал дышать. И продолжал смотреть.","Запись 18.\n\nОторванная рука отросла к утру. Вторая рана того же рода уже почти не вредит ему.\n\nОн учится."]),
("Журнал IV: Тишина",["Запись 23.\n\nРазум разрушен. Опыт признан провальным, лабораторию закрываем. Образец оставим в темноте.","Запись последняя.\n\nСвет погас. Я слышу стук. Если кто-то это читает: бей только в грудь, когда Ядро открыто. Всё остальное он переживёт."])]
def book(t,p): return {"type":"minecraft:item","name":"minecraft:written_book","functions":[{"function":"minecraft:set_components","components":{"minecraft:written_book_content":{"title":{"raw":t},"author":"Учёный Древнего Города","pages":[{"raw":x} for x in p]}}}]}
ent=[book(*b) for b in books]
def it(n,a=1,b=1,w=1):
    e={"type":"minecraft:item","name":n,"weight":w}
    if b>1: e["functions"]=[{"function":"minecraft:set_count","count":{"type":"minecraft:uniform","min":a,"max":b}}]
    return e
J(D+'loot_table/chests/lab_journals.json',{"type":"minecraft:chest","pools":[{"rolls":1,"entries":[e]} for e in ent]+[{"rolls":2,"entries":[it("minecraft:echo_shard",1,3),it("minecraft:sculk",4,12),it("minecraft:candle",1,4)]}]})
J(D+'loot_table/chests/lab_core.json',{"type":"minecraft:chest","pools":[{"rolls":1,"entries":[it("mrsculk:warden_core")]},{"rolls":3,"entries":[it("minecraft:echo_shard",1,4,3),it("minecraft:diamond",1,3),it("minecraft:sculk_catalyst"),it("minecraft:experience_bottle",3,8,2)]}]})
J(D+'loot_table/inject/ancient_city.json',{"type":"minecraft:chest","pools":[{"rolls":1,"entries":[{**e,"weight":3} for e in ent]+[{"type":"minecraft:item","name":"mrsculk:warden_core","weight":1},{"type":"minecraft:empty","weight":40}]}]})
J(D+'loot_table/entities/boss.json',{"type":"minecraft:entity","pools":[{"rolls":1,"entries":[it("mrsculk:warden_core")]},{"rolls":1,"entries":[it("minecraft:echo_shard",8,16)]},{"rolls":1,"entries":[it("minecraft:netherite_ingot",1,3)]},{"rolls":2,"entries":[it("minecraft:diamond",4,9,2),it("minecraft:enchanted_golden_apple"),it("mrsculk:infection_heart",1,1,2)]}]})
J(D+'loot_table/chests/hunt_supplies.json',{"type":"minecraft:chest","pools":[{"rolls":{"type":"minecraft:uniform","min":2,"max":3},"entries":[it("minecraft:iron_sword",w=2),it("minecraft:iron_chestplate"),it("minecraft:iron_helmet"),it("minecraft:iron_leggings"),it("minecraft:iron_boots"),it("minecraft:bow",w=2),it("minecraft:shield",w=2)]},{"rolls":4,"entries":[it("minecraft:arrow",12,32,3),it("minecraft:golden_carrot",3,8,3),it("minecraft:golden_apple",1,2,2),it("minecraft:ender_pearl",1,3),it("minecraft:snowball",4,12),it("minecraft:cobweb",1,4)]}]})
# hunting ground
J(D+'dimension_type/depths.json',{"ambient_light":0.34,"attributes":{"minecraft:audio/ambient_sounds":{"mood":{"block_search_extent":8,"offset":2.0,"sound":"minecraft:ambient.cave","tick_delay":2400}},"minecraft:gameplay/bed_rule":{"can_set_spawn":"never","can_sleep":"never","explodes":False},"minecraft:gameplay/respawn_anchor_works":False,"minecraft:visual/fog_color":"#12404a","minecraft:visual/sky_color":"#0a2a33"},"coordinate_scale":1.0,"has_ceiling":False,"has_fixed_time":True,"has_skylight":False,"height":256,"infiniburn":"#minecraft:infiniburn_overworld","logical_height":256,"min_y":0,"monster_spawn_block_light_limit":0,"monster_spawn_light_level":0,"skybox":"none"})
J(D+'dimension/depths.json',{"type":"mrsculk:depths","generator":{"type":"minecraft:flat","settings":{"biome":"minecraft:deep_dark","features":False,"lakes":False,"layers":[{"block":"minecraft:air","height":1}],"structure_overrides":[]}}})
# worldgen
J(D+'worldgen/structure/lab.json',{"type":"minecraft:jigsaw","biomes":["minecraft:deep_dark"],"max_distance_from_center":40,"size":1,"spawn_overrides":{},"start_height":{"absolute":-40},"start_pool":"mrsculk:lab","step":"underground_decoration","terrain_adaptation":"beard_box","use_expansion_hack":False})
J(D+'worldgen/structure_set/lab.json',{"placement":{"type":"minecraft:random_spread","salt":710239417,"spacing":16,"separation":6},"structures":[{"structure":"mrsculk:lab","weight":1}]})
J(D+'worldgen/template_pool/lab.json',{"fallback":"minecraft:empty","elements":[{"weight":1,"element":{"element_type":"minecraft:single_pool_element","location":"mrsculk:lab","processors":"minecraft:empty","projection":"rigid"}}]})
# lab NBT
W,H,L=17,8,15
B={}
def put(x,y,z,n,p=None,nbt=None): B[(x,y,z)]=(n,p or {},nbt)
r=random.Random(5)
for x in range(W):
  for y in range(H):
    for z in range(L):
      edge=x in(0,W-1) or z in(0,L-1) or y in(0,H-1)
      if not edge: put(x,y,z,'air'); continue
      q=r.random()
      if y==0: put(x,y,z,'sculk' if q<.3 else 'deepslate_tiles' if q<.8 else 'cracked_deepslate_tiles')
      elif y==H-1: put(x,y,z,'deepslate_tiles')
      else: put(x,y,z,'polished_deepslate' if y in(1,H-2) else 'cracked_deepslate_bricks' if q<.3 else 'deepslate_bricks')
for x in(4,8,12):
  for z in(0,L-1):
    for y in range(1,H-1): put(x,y,z,'reinforced_deepslate' if y in(1,H-2) else 'chiseled_deepslate')
# doorway
for x in(7,8,9):
  for y in(1,2,3): put(x,y,0,'air')
  put(x,4,0,'chiseled_deepslate')
# specimen tanks along the walls
for cx,cz,brk in((2,3,0),(2,7,1),(2,11,0),(14,3,0),(14,11,0)):
  for y in(1,2,3,4):
    for dx,dz in((-1,-1),(0,-1),(1,-1),(-1,0),(1,0),(-1,1),(0,1),(1,1)):
      n='polished_deepslate' if y in(1,4) else 'light_blue_stained_glass'
      inner= 1 if cx<8 else -1
      if brk and y in(2,3) and dx==inner: n='air'
      put(cx+dx,y,cz+dz,n)
  put(cx,1,cz,'sculk'); put(cx,4,cz,'sculk')
  if brk: put(cx+2,1,cz,'light_blue_carpet')
  else: put(cx,2,cz,'sculk'); put(cx,3,cz,'sculk_sensor',{"sculk_sensor_phase":"inactive","power":"0","waterlogged":"false"})
# operating dais
for x in range(6,11):
  for z in range(5,10): put(x,0,z,'polished_blackstone' if (x+z)%2 else 'sculk')
put(8,1,7,'mrsculk:implant_table')
for x,z in((6,5),(10,5),(6,9),(10,9)):
  put(x,1,z,'polished_deepslate_wall',{"up":"true","north":"none","south":"none","east":"none","west":"none","waterlogged":"false"}); put(x,2,z,'soul_lantern',{"hanging":"false","waterlogged":"false"})
for y in(5,6): put(8,y,7,'iron_chain',{"axis":"y","waterlogged":"false"})
put(8,4,7,'soul_lantern',{"hanging":"true","waterlogged":"false"})
# containment cell with the heart
for x in range(12,16):
  for y in range(1,5): put(x,y,5,'iron_bars',{"east":"true","west":"true","north":"false","south":"false","waterlogged":"false"}); put(x,y,9,'iron_bars',{"east":"true","west":"true","north":"false","south":"false","waterlogged":"false"})
for z in range(6,9):
  for y in range(1,5): put(12,y,z,'iron_bars' if not(z==7 and y<3) else 'air',{"north":"true","south":"true","east":"false","west":"false","waterlogged":"false"} if not(z==7 and y<3) else {})
for z in range(6,9):
  for x in(13,14,15): put(x,0,z,'sculk')
put(14,1,7,'mrsculk:infection_heart')
# study at the far wall
def chest(x,z,t): put(x,1,z,'chest',{"facing":"north","type":"single","waterlogged":"false"},{"id":"minecraft:chest","LootTable":t})
chest(6,13,'mrsculk:chests/lab_journals'); chest(10,13,'mrsculk:chests/lab_core')
for x in(7,8,9): put(x,1,13,'chiseled_bookshelf' if x!=8 else 'lectern',{"facing":"north","has_book":"false","powered":"false"} if x==8 else {"facing":"north",**{f"slot_{i}_occupied":"true" if (i+x)%2 else "false" for i in range(6)}})
for x in(5,11): put(x,1,13,'candle',{"candles":"3","lit":"true","waterlogged":"false"})
for x,z in((5,2),(11,3),(10,11),(5,10)):
  put(x,6,z,'cobweb')
class W_:
  def __init__(s): s.b=io.BytesIO()
def nstr(s): e=s.encode(); return struct.pack('>H',len(e))+e
def payload(v):
  if isinstance(v,int): return 3,struct.pack('>i',v)
  if isinstance(v,str): return 8,nstr(v)
  if isinstance(v,dict):
    o=b''
    for k,x in v.items(): t,p=payload(x); o+=bytes([t])+nstr(k)+p
    return 10,o+b'\0'
  if isinstance(v,list):
    if not v: return 9,b'\0'+struct.pack('>i',0)
    ps=[payload(x) for x in v]; return 9,bytes([ps[0][0]])+struct.pack('>i',len(v))+b''.join(p for _,p in ps)
pal_=[];idx={};blocks=[]
for (x,y,z),(n,p,nb) in sorted(B.items(),key=lambda k:(k[0][1],k[0][2],k[0][0])):
  n=n if ':' in n else 'minecraft:'+n; k=(n,tuple(sorted(p.items())))
  if k not in idx: idx[k]=len(pal_); pal_.append({"Name":n,**({"Properties":p} if p else {})})
  e={"state":idx[k],"pos":[x,y,z]}
  if nb: e["nbt"]=nb
  blocks.append(e)
t,p=payload({"DataVersion":4671,"size":[W,H,L],"palette":pal_,"blocks":blocks,"entities":[]})
os.makedirs(D+'structure',exist_ok=True)
with open(D+'structure/lab.nbt','wb') as f: f.write(gzip.compress(bytes([10])+nstr('')+p,mtime=0))
# preview sheet
items=['warden_core','soul_blade','soul_scythe','soul_maul']
sh=Image.new('RGBA',(960,520),(60,64,70,255))
for k,n in enumerate(items): q=Image.open(A+f'textures/item/{n}.png').resize((160,160),0); sh.paste(q,(10+k*170,10),q)
for k,n in enumerate(['infection_heart','implant_table_top','implant_table_side']): q=Image.open(A+f'textures/block/{n}.png').resize((160,160),0); sh.paste(q,(10+k*170,180),q)
for k,n in enumerate(['sculk_skin','growth']): q=Image.open(A+f'textures/entity/{n}.png').resize((256,256),0); sh.paste(q,(690,2+k*258),q)
q=Image.open(A+'textures/entity/boss.png').resize((256,256),0); sh.paste(q,(400,300),q)
sh.save('/tmp/sheet.png')
