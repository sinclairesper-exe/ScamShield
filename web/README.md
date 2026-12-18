# web/ — the public ScamShield page

A single-page website that anyone can open from a link. It explains the app and lets a visitor paste a
message and see the score, **in the browser**: no server, no upload, nothing stored.

| File | What it is |
|---|---|
| `index.html` | The page. All of the CSS is in it. |
| `site.js` | The checker's wiring: samples, meter, red-flag list, highlighting. |
| `detector.js` | A port of `ScamModel.kt` and `ScamDetector.kt` to JavaScript. The regular expressions are copied from `ScamDetector.kt` as they are. |
| `scam_model.json` | A copy of `app/src/main/assets/scam_model.json` (the trained model). |

## Run it

It uses ES modules and `fetch`, so open it over HTTP, not as a `file://` path:

```bash
cd web && python3 -m http.server 8077   # then open http://localhost:8077
```

## Keep it in step with the app

`detector.js` is a copy, so it can drift. After any change to `ScamDetector.kt`, `ScamModel.kt` or the
trained model:

1. `cp app/src/main/assets/scam_model.json web/scam_model.json`
2. Mirror the rule or logic change in `detector.js`.
3. Check the port against the app's own scored test set:

```bash
python3 -c "import csv,json;json.dump(list(csv.DictReader(open('app/src/test/resources/scoring_testset.csv'))),open('/tmp/testset.json','w'),ensure_ascii=False)"
node --input-type=module -e "
import fs from 'node:fs';
const {ScamModel,analyze}=await import('./web/detector.js');
const m=new ScamModel(JSON.parse(fs.readFileSync('web/scam_model.json','utf8')));
let bad=0;
for(const r of JSON.parse(fs.readFileSync('/tmp/testset.json','utf8'))){
  const flagged=analyze(r.text,m).level!=='LOW';
  if(flagged!==(r.label==='1')){bad++;console.log('DISAGREES:',r.text.slice(0,70));}
}
console.log(bad===0?'216/216 agree':bad+' disagree');"
```

At the time of writing all 216 messages agree: every scam is flagged, no normal message is.

## Where it is published

Published as a Claude artifact, so it has a claude.ai link and needs no hosting. Anyone with the link can
open it once the artifact is shared. Republish after a change with the artifact tools, or host the folder
anywhere static (GitHub Pages, Netlify) — it is four plain files.
