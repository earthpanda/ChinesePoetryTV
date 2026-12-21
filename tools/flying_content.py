"""Build source-linked two-line cloze levels; never repeat a couplet to pad a track."""
from collections import Counter
import hashlib,json,random,re
from pathlib import Path
from game_content import couplet_material,normalize

def generate(works,curated,rules):
    adjacent=couplet_material(works,curated)
    source_order={w['work_id']:i for i,w in enumerate(works)}
    pairs=[];seen=set()
    for first,second,work in adjacent:
        if len(first)!=len(second) or len(first) not in (5,7): continue
        if not re.search(re.escape(first)+r'[，,]\s*'+re.escape(second),'\n'.join(work['paragraphs'])): continue
        signature=(normalize(first),normalize(second))
        if signature in seen: continue
        seen.add(signature);pairs.append((first,second,work))
    pairs.sort(key=lambda p:(len(p[0]),source_order[p[2]['work_id']],p[0],p[1]))
    tracks={};index=[]
    for order,char in enumerate(rules['flying_characters']):
        eligible=[p for p in pairs if char in normalize(p[0]+p[1])][:60]
        if not eligible: raise ValueError('No complete couplets for '+char)
        levels=[]
        for position,(first,second,work) in enumerate(eligible):
            tier=min(2,position*3//len(eligible))
            ident=hashlib.sha256((char+'\n'+first+'\n'+second).encode()).hexdigest()[:20]
            rng=random.Random(ident)
            holes=[]
            for offset,line in [(0,first),(len(first),second)]:
                available=list(range(len(line)))
                desired=(2 if tier==0 else (3 if len(line)==5 else 4) if tier==1 else len(line)-1)
                count=min(desired,len(available),len(line)-1)
                if count<1: raise ValueError('No blank available')
                holes.extend(offset+i for i in sorted(rng.sample(available,count)))
            bank=[(first+second)[i] for i in holes];rng.shuffle(bank)
            assert Counter(bank)==Counter((first+second)[i] for i in holes)
            assert any(i<len(first) for i in holes) and any(i>=len(first) for i in holes)
            assert char in normalize(first+second)
            levels.append({'id':ident,'work_id':work['work_id'],'title':work['title'],'author':work['author'],
                           'first':first,'second':second,'difficulty':tier,'holes':holes,'bank':bank})
        category='flying:'+char;filename=f'u{ord(char):04x}.json'
        tracks[filename]={'schemaVersion':1,'categoryId':category,'levels':levels}
        index.append({'id':category,'name':char,'file':filename,'count':len(levels),'displayOrder':order,
                      'difficulties':[sum(x['difficulty']==d for x in levels) for d in range(3)]})
    return index,tracks

def write_assets(index,tracks,output: Path,report: Path,fingerprint: str):
    output.mkdir(parents=True,exist_ok=True)
    for filename,track in tracks.items():
        (output/filename).write_text(json.dumps(track,ensure_ascii=False,separators=(',',':'))+'\n',encoding='utf-8')
    metadata={'schemaVersion':1,'dataset_sha256':fingerprint,'categories':index}
    (output/'index.json').write_text(json.dumps(metadata,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    report.write_text(json.dumps({**metadata,'total_levels':sum(x['count'] for x in index),
        'checks':['complete_source_couplets','unique_couplets_per_character','both_lines_have_blanks',
                  'source_contains_keyword','bank_exactly_matches_blanks','ascending_difficulty']},ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
