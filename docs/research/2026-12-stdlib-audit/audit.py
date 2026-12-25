# Runs every line of a probe file as one Kotlin expression on JVM Kotlin and with a gokt, and lists the differences (rejected, Go that does not compile, other result).
# usage: GOKT=<gokt or gokt-jvm> audit.py <probes.txt> [work dir]     report on stdout, <work dir>/result.json; about 30 s for 950 probes
# Needs JAVA_HOME (JDK 25), Go, and an installed CLI in this repository (./gradlew :cli:installDist) for the embedded Kotlin compiler.
import re,subprocess,os,sys,glob,json,tempfile
R=os.path.abspath(os.path.join(os.path.dirname(__file__),'../../..')); H=os.path.expanduser('~')
W=os.path.abspath(sys.argv[2]) if len(sys.argv)>2 else tempfile.mkdtemp(prefix='gokt-audit-')
G=os.environ.get('GOKT') or R+'/cli/build/install/gokt/bin/gokt-jvm'
lib=glob.glob(R+'/cli/build/install/gokt/lib/*.jar')
STD=[p for p in glob.glob(H+'/.gradle/caches/modules-2/files-2.1/org.jetbrains.kotlin/kotlin-stdlib/2.4.21/*/kotlin-stdlib-2.4.21.jar')][0]
# the CLI of a tree (gokt-jvm) has no --yes / --plain, and its project takes the rt of the tree (a `replace` in go.mod); a released gokt takes its own
JVM=os.path.basename(G).startswith('gokt-jvm')
PLAIN=[] if JVM else ['--plain']
INIT=['init','--local-rt',R+'/rt','.'] if JVM else ['--yes','--plain','init','.']
src=sys.argv[1]
P=[l.rstrip('\n') for l in open(src) if l.strip() and not l.startswith('#')]
UNIT=re.compile(r'forEach|^repeat|^require\(|^check\(')
def body(e): return ('{ '+e+'; return 0 }') if UNIT.search(e) else ('{ return '+e+' }')
def write(path,ok):
    out=['import kotlin.math.*','']
    for i,e in enumerate(P): out.append(f'fun p{i}(): Any? '+body(e) if i in ok else '')
    out.append('fun r(i: Int, f: () -> Any?) { try { val v = f(); println("@$i=$v") } catch (e: Throwable) { println("@$i!$e") } }')
    ch=sorted(ok)
    for c in range(0,len(ch),100): out.append(f'fun g{c//100}() {{ '+'; '.join(f'r({i}, ::p{i})' for i in ch[c:c+100])+' }')
    out.append('fun main() { '+'; '.join(f'g{c}()' for c in range((len(ch)+99)//100))+' }')
    open(path,'w').write('\n'.join(out)+'\n')
def parse(t):
    d={}
    for m in re.finditer(r'([^\n@]*)@(\d+)([=!])(.*?)(?=\n[^\n@]*@\d+[=!]|\Z)',t,re.S): d[int(m[2])]=(m[1]+m[3]+m[4]).rstrip('\n')
    return d
def sh(c,cwd=W): return subprocess.run(c,cwd=cwd,capture_output=True,text=True,errors='backslashreplace')
def loop(kind):
    ok=set(range(len(P))); bad={}
    for rnd in range(14):
        if kind=='jvm':
            write(W+'/jvm/Main.kt',ok)
            r=sh(['java','-cp',':'.join(lib),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-nowarn','-cp',STD,'-d',W+'/jvm/out',W+'/jvm/Main.kt'])
            t=r.stdout+r.stderr
        else:
            write(W+'/proj/src/main/kotlin/Main.kt',ok); r=sh([G]+PLAIN+['build'],W+'/proj'); t=r.stdout+r.stderr
        hits={}
        for m in re.finditer(r'Main\.kt:(\d+):\d+:? error: (.*)',t): hits.setdefault(int(m[1])-3,m[2])
        for m in re.finditer(r'\n([^\n]*)\(Kotlin: [^\n]*Main\.kt:(\d+)\)',t): hits.setdefault(int(m[2])-3,'GO DOES NOT COMPILE: '+m[1])
        hits={k:v for k,v in hits.items() if k in ok}
        if r.returncode==0: break
        if not hits: print(kind,'stuck',t[-2500:]); break
        ok-=set(hits); bad.update(hits)
    if kind=='jvm': r=sh(['java','-cp',W+'/jvm/out:'+STD,'MainKt'])
    else: r=sh([G]+PLAIN+['run'],W+'/proj')
    res=parse(r.stdout)
    print(kind,'rounds',rnd+1,'ok',len(ok),'bad',len(bad),'printed',len(res),'exit',r.returncode,r.stderr[-300:] if r.returncode else '')
    return ok,bad,res
os.makedirs(W+'/jvm',exist_ok=True); os.makedirs(W+'/proj',exist_ok=True)
if not os.path.exists(W+'/proj/go.mod'):
    r=sh([G]+INIT,W+'/proj')
    if r.returncode: sys.exit('gokt init failed:\n'+r.stdout+r.stderr)
from concurrent.futures import ThreadPoolExecutor as T
with T(2) as ex: (jo,jb,jr),(go,gb,gr)=ex.map(loop,['jvm','go'])
norm=lambda s: re.sub(r'\b(java|kotlin)\.[a-z.]*([A-Z])',r'\2',s) if s else s
rep=[]
for i,e in enumerate(P):
    if i in jb: rep.append(('PROBE',e,jb[i])); continue
    if i in gb: rep.append(('GOBAD' if gb[i].startswith('GO ') else 'REJECT',e,gb[i][:230]))
    elif norm(jr.get(i))!=norm(gr.get(i)): rep.append(('DIFF',e,f'jvm {jr.get(i)!r}  gokt {gr.get(i)!r}'[:330]))
json.dump(rep,open(W+'/result.json','w'))
from collections import Counter; print(len(P),Counter(r[0] for r in rep))
for k in ('GOBAD','DIFF','PROBE','REJECT'):
    print('=====',k); [print(e,' => ',m) for kk,e,m in rep if kk==k]
