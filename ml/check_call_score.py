"""
Checks the CALL risk score exactly as the app computes it (ScamDetector.analyzeCall):
reads the red-flag rules from ScamDetector.kt and the model from assets/scam_model.json.

Prints: unseen everyday phrases, unseen scam lines, and demo / test calls played turn by turn.
Run from the ml folder:  python check_call_score.py
"""
import re, json, math
from pathlib import Path
ROOT = Path(__file__).resolve().parent.parent
def load(p):
    m=json.load(open(p,encoding='utf-8')); return m['vocab'], m['intercept']
def chunks(text):
    out=[]
    for w in text.lower().split():
        cps=' '+w+' '; L=len(cps)
        for n in range(2,5):
            off=0; out.append(cps[off:off+n])
            while off+n<L:
                off+=1; out.append(cps[off:off+n])
            if off==0: break
    return out
def predict(M,t):
    V,b=M; c={}
    for ch in chunks(t):
        if ch in V: c[ch]=c.get(ch,0)+1
    ss=dot=0
    for k,n in c.items():
        v=(1+math.log(n))*V[k][0]; ss+=v*v; dot+=v*V[k][1]
    return 1/(1+math.exp(-(b+(dot/math.sqrt(ss) if ss else 0))))
src=open(str(ROOT/'app/src/main/java/com/example/scamshield/ScamDetector.kt'),encoding='utf-8').read()
RULES=[]
for m in re.finditer(r'Rule\("([^"]+)",\s*(\d+),\s*p\((.*?)\)\),', src, re.S):
    lits=re.findall(r'"((?:[^"\\]|\\.)*)"', m.group(3))
    pats=[re.compile(l.replace('\\\\','\\'), re.I) for l in lits]
    RULES.append((m.group(1),int(m.group(2)),pats))
ASK={"Asks for OTP / PIN / password","Asks you to send or move money","Asks to install an app / share screen","Asks for a fee to withdraw / unlock profit"}
M=load(str(ROOT/'app/src/main/assets/scam_model.json'))
MIN_WORDS=12; FULL_WORDS=25
def flags(t):
    pts=0; names=[]
    for n,w,ps in RULES:
        if any(p.search(t) for p in ps): pts+=w; names.append(n)
    return pts,names
def level(s): return "HIGH" if s>=70 else "MEDIUM" if s>=40 else "LOW"
def score(t):
    words=len(t.split()); pts,names=flags(t)
    if not names and words<MIN_WORDS: return None,"WAIT",names
    raw=predict(M,t)*100
    ai=raw*min(1,words/FULL_WORDS)
    if not names:
        s=min(ai, 55 if (ai>=85 and words>=FULL_WORDS) else 35)
    else:
        s=0.5*raw+0.5*min(pts,100)
        if raw>=70: s=max(s,raw)
        if (ASK & set(names)) and raw>=30: s=max(s,40)
    s=min(99,max(0,round(s))); return s,level(s),names
import json, sys
def run(name, show=False):
    C=json.load(open(str(ROOT/'ml/data'/f'{name}.json'),encoding='utf-8'))
    res={0:[],1:[]}
    for c in C:
        t=""; peak=0; first_high=None; curve=[]
        for i,turn in enumerate(c['turns']):
            t=(t+" "+turn).strip(); s,l,n=score(t)
            if s is not None: peak=max(peak,s)
            curve.append(peak if s is not None else None)
            if peak>=70 and first_high is None: first_high=i+1
        res[c['label']].append((peak,first_high))
        if show: print('  ',c['label'],c.get('name'),curve)
    sc=res[1]; nm=res[0]; hit=[f for _,f in sc if f]
    print(f"{name}: scams HIGH {sum(p>=70 for p,_ in sc)}/{len(sc)}, MEDIUM+ {sum(p>=40 for p,_ in sc)}/{len(sc)}, avg turns to HIGH {sum(hit)/max(1,len(hit)):.2f} | normal: HIGH {sum(p>=70 for p,_ in nm)}/{len(nm)}, MEDIUM+ {sum(p>=40 for p,_ in nm)}/{len(nm)}")

if __name__ == "__main__":
    print(len(RULES), "red-flag rules loaded")
    for f in ["heldout_normal_phrases.txt", "heldout_scam_lines.txt"]:
        print("==", f)
        for t in [l.strip() for l in open(ROOT/"ml/data"/f, encoding="utf-8") if l.strip()]:
            s, l, n = score(t)
            print(f"{'wait' if s is None else s:>4} {l:6} {t[:60]}")
    run("demo_scripts", True); run("test_conversations")
